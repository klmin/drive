package com.stowbase.content.docai.compare;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.exception.VersionCompareErrorCode;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.extract.ExtractionException;
import com.stowbase.content.docai.extract.TextExtractor;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.render.WorkDirectory;
import com.stowbase.drive.delivery.DeliveryGuard;
import com.stowbase.drive.resource.exception.ResourceErrorCode;
import com.stowbase.drive.resource.version.enums.ResourceVersionStatus;
import com.stowbase.drive.resource.version.query.ResourceVersionFindQuery;
import com.stowbase.drive.resource.version.service.ResourceVersionFindService;
import com.stowbase.drive.storage.service.StorageService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;

/**
 * 파일의 두 버전 글자 비교 — 두 버전 모두 원본에서 같은 추출기로 새로 뽑는다. 저장된 본문은 현재 버전 것뿐이고, 추출기가 바뀌면 옛 결과와 어긋난다.
 * 외부로 본문을 보내지 않으므로 테넌트의 문서 AI 설정과 무관하다. 권한은 컨트롤러가 이미 확인했다.
 */
@Slf4j
public class VersionCompareService {

    private static final Set<String> SPREADSHEETS = Set.of("xlsx", "xls");

    private final DocumentSourceReader sourceReader;
    private final ResourceVersionFindService versionFindService;
    private final DeliveryGuard deliveryGuard;
    private final StorageService storageService;
    private final TextExtractor extractor;
    private final WorkbookReader workbookReader;
    private final TextComparer comparer;
    private final SheetComparer sheetComparer;
    private final DocumentAiProperty.Extract limits;
    /** 요청 스레드에서 원본을 풀므로 동시에 하는 수를 묶는다 */
    private final CompareSlots slots;

    public VersionCompareService(
            DocumentSourceReader sourceReader,
            ResourceVersionFindService versionFindService,
            DeliveryGuard deliveryGuard,
            StorageService storageService,
            TextExtractor extractor,
            WorkbookReader workbookReader,
            DocumentAiProperty.Extract limits,
            DocumentAiProperty.Compare property) {
        this.sourceReader = sourceReader;
        this.versionFindService = versionFindService;
        this.deliveryGuard = deliveryGuard;
        this.storageService = storageService;
        this.extractor = extractor;
        this.workbookReader = workbookReader;
        this.limits = limits;
        this.comparer = new TextComparer(property.maxChanges(), property.maxChars());
        this.sheetComparer = new SheetComparer(property.maxChanges(), property.maxChars());
        this.slots = new CompareSlots(property.concurrency(), property.queueTimeout());
    }

    private record Content(int version, String storageKey, long sizeByte) {}

    /**
     * @param userSeq 파일이 있는 드라이브 소유자
     * @param fromSeq 앞 버전(이력)
     * @param toSeq   뒤 버전. null 이면 현재 버전
     */
    public VersionComparison compare(int userSeq, long resourceSeq, long fromSeq, Long toSeq, int requestUserSeq) {
        DocumentSource file = sourceReader
                .find(userSeq, resourceSeq)
                .filter(source -> source.isLiveFile() && source.storageKey() != null)
                .orElseThrow(() -> ApiRuntimeException.type(ResourceErrorCode.NOT_FOUND));
        Content from = contentOf(file, fromSeq);
        Content to = contentOf(file, toSeq);
        deliveryGuard.checkDeliverable(
                userSeq,
                List.of(
                        new DeliveryGuard.Content(from.storageKey(), file.name()),
                        new DeliveryGuard.Content(to.storageKey(), file.name())));
        if (!limits.supports(file.ext())) {
            return unavailable(CompareStatus.UNSUPPORTED, from, to);
        }
        if (Math.max(from.sizeByte(), to.sizeByte()) > limits.maxFileSize().toBytes()) {
            return unavailable(CompareStatus.TOO_LARGE, from, to);
        }
        if (!slots.acquire(requestUserSeq)) {
            throw ApiRuntimeException.type(VersionCompareErrorCode.BUSY);
        }
        try {
            return compare(from, to, file.ext().toLowerCase(Locale.ROOT));
        } catch (ExtractionException e) {
            log.info(
                    "[VersionCompare] failed userSeq={} resourceSeq={} ext={} reason={}",
                    userSeq,
                    resourceSeq,
                    file.ext(),
                    e.failReason());
            return unavailable(CompareStatus.EXTRACTION_FAILED, from, to);
        } finally {
            slots.release(requestUserSeq);
        }
    }

    private static VersionComparison unavailable(CompareStatus status, Content from, Content to) {
        return VersionComparison.unavailable(status, from.version(), to.version());
    }

    private Content contentOf(DocumentSource file, Long versionSeq) {
        if (versionSeq == null) {
            return new Content(file.versionNumber(), file.storageKey(), file.sizeByte());
        }
        var version = versionFindService.findResourceVersion(ResourceVersionFindQuery.builder()
                .userSeq(file.userSeq())
                .resourceSeq(file.resourceSeq())
                .resourceVersionSeq(versionSeq)
                .status(ResourceVersionStatus.SUCCESS)
                .build());
        return new Content(version.getVersionNumber(), version.getResourceSaveName(), version.getSizeByte());
    }

    private VersionComparison compare(Content from, Content to, String ext) throws ExtractionException {
        if (SPREADSHEETS.contains(ext)) {
            var comparison = compareSheets(from, to);
            if (comparison.isPresent()) {
                return comparison.get();
            }
        }
        return compareText(from, to, ext);
    }

    /** @return 한 버전이라도 칸으로 읽지 못하면 비어 있다 — 글자만 비교한다 */
    private Optional<VersionComparison> compareSheets(Content from, Content to) throws ExtractionException {
        var before = read(from, workbookReader::read);
        if (before.isEmpty()) {
            return Optional.empty();
        }
        if (before.get().truncated()) {
            return Optional.of(unavailable(CompareStatus.TOO_LARGE, from, to));
        }
        var after = read(to, workbookReader::read);
        if (after.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                after.get().truncated()
                        ? unavailable(CompareStatus.TOO_LARGE, from, to)
                        : VersionComparison.of(
                                sheetComparer.compare(before.get(), after.get()), from.version(), to.version()));
    }

    private VersionComparison compareText(Content from, Content to, String ext) throws ExtractionException {
        ExtractedText before = read(from, file -> extractor.extract(file, ext));
        if (before.truncated()) {
            return unavailable(CompareStatus.TOO_LARGE, from, to);
        }
        ExtractedText after = read(to, file -> extractor.extract(file, ext));
        if (after.truncated()) {
            return unavailable(CompareStatus.TOO_LARGE, from, to);
        }
        boolean pdf = ext.equals("pdf");
        // 다른 형식은 빈 문서에서 시작해 채워 가는 일이 흔하다
        if (pdf && (before.isBlank() || after.isBlank())) {
            return unavailable(CompareStatus.NO_TEXT, from, to);
        }
        var texts = pdf ? RunningLines.hoist(before, after) : new RunningLines.Pair(before.text(), after.text());
        return VersionComparison.of(comparer.compare(texts.before(), texts.after()), from.version(), to.version());
    }

    private interface FileParser<T> {
        T parse(Path file) throws ExtractionException;
    }

    private <T> T read(Content content, FileParser<T> parser) throws ExtractionException {
        try (var work = WorkDirectory.create("compare-")) {
            var file = work.path().resolve("source");
            try (InputStream in =
                    storageService.getFileData(content.storageKey()).content()) {
                Files.copy(in, file);
            }
            return parser.parse(file);
        } catch (IOException e) {
            throw new UncheckedIOException("version content not readable", e);
        }
    }
}
