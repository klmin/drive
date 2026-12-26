package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.file.model.FileData;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.exception.VersionCompareErrorCode;
import com.stowbase.content.docai.extract.BoundedParser;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.extract.ExtractionException;
import com.stowbase.content.docai.extract.TextExtractor;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.malware.exception.MalwareBlockedException;
import com.stowbase.drive.delivery.DeliveryGuard;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.version.data.ResourceVersionKeyData;
import com.stowbase.drive.resource.version.service.ResourceVersionFindService;
import com.stowbase.drive.storage.service.StorageService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class VersionCompareServiceTest {

    private static final int OWNER = 3;
    private static final int VIEWER = 4;
    private static final long FILE = 10;
    private static final long OLD = 100;
    private static final int WRITE_LIMIT = 50;

    private final DocumentSourceReader sourceReader = mock(DocumentSourceReader.class);
    private final ResourceVersionFindService versions = mock(ResourceVersionFindService.class);
    private final DeliveryGuard deliveryGuard = mock(DeliveryGuard.class);
    private final StorageService storage = mock(StorageService.class);
    private final List<Path> extracted = new ArrayList<>();

    private final BoundedParser parser = BoundedParser.fixedThreads("test-", 1, Duration.ofSeconds(5));

    private int slots = 1;
    private TextExtractor extractor = (file, ext) -> {
        extracted.add(file);
        String text = read(file);
        return ExtractedText.plain(
                text.substring(0, Math.min(WRITE_LIMIT, text.length())), text.length() > WRITE_LIMIT);
    };

    @Test
    void 이전_버전과_현재_버전을_원본에서_뽑아_비교한다() {
        current("txt", "금액 200", 20);
        version("금액 100", 20);

        var result = compare();

        assertThat(result.status()).isEqualTo(CompareStatus.COMPARED);
        assertThat(result.changes()).hasSize(1);
        assertThat(result.fromVersion()).isEqualTo(1);
        assertThat(result.toVersion()).isEqualTo(2);
        assertThat(extracted).hasSize(2).noneMatch(Files::exists);
    }

    @Test
    void 파일이_크면_내려받지_않고_알린다() {
        current("txt", "a", 20);
        version("b", DataSize.ofMegabytes(1).toBytes() + 1);

        assertThat(compare().status()).isEqualTo(CompareStatus.TOO_LARGE);
        verify(storage, never()).getFileData(any());
    }

    @Test
    void 글자가_상한을_넘는_버전이_있으면_앞부분만_비교하지_않는다() {
        current("txt", "가".repeat(WRITE_LIMIT + 1), 20);
        version("가", 20);

        assertThat(compare()).isEqualTo(VersionComparison.unavailable(CompareStatus.TOO_LARGE, 1, 2));
    }

    @Test
    void 글자가_없는_PDF_는_비교하지_않고_다른_형식은_빈_문서로_본다() {
        version("", 20);

        current("pdf", "본문", 20);
        assertThat(compare().status()).isEqualTo(CompareStatus.NO_TEXT);

        current("docx", "본문", 20);
        assertThat(compare().status()).isEqualTo(CompareStatus.COMPARED);
        assertThat(compare().changes()).hasSize(1);
    }

    @Test
    void PDF_는_쪽_번호가_밀린_것을_변경으로_보지_않는다() {
        extractor = (file, ext) -> {
            String text = read(file);
            var starts = new ArrayList<>(List.of(0));
            for (int at = text.indexOf('|'); at >= 0; at = text.indexOf('|', at + 1)) {
                starts.add(at + 1);
            }
            return new ExtractedText(text.replace('|', '\n'), starts, false);
        };
        version("가\n나\n1|다\n2", 20);
        current("pdf", "가\n1|나\n다\n2", 20);

        var result = compare();

        assertThat(result.status()).isEqualTo(CompareStatus.COMPARED);
        assertThat(result.changes()).isEmpty();
    }

    @AfterEach
    void closeParser() {
        parser.close();
    }

    @Test
    void 엑셀은_칸으로_비교하고_글자가_상한을_넘으면_비교하지_않는다() throws Exception {
        current("xlsx", "", 20);
        version("", 20);
        stored("old", workbook("100"));
        stored("current", workbook("200"));

        var result = compare();
        assertThat(result.changes()).isEmpty();
        assertThat(result.sheets()).hasSize(1);
        assertThat(result.toText().toString()).contains("매출!A1: ");
        assertThat(extracted).isEmpty();

        stored("current", workbook("가".repeat(WRITE_LIMIT + 1)));
        assertThat(compare().status()).isEqualTo(CompareStatus.TOO_LARGE);
    }

    @Test
    void 이름만_엑셀인_파일은_글자로_비교한다() {
        current("xlsx", "금액 200", 20);
        version("금액 100", 20);

        var result = compare();

        assertThat(result.sheets()).isEmpty();
        assertThat(result.changes()).hasSize(1);
    }

    private static byte[] workbook(String value) throws java.io.IOException {
        try (var book = new XSSFWorkbook();
                var out = new ByteArrayOutputStream()) {
            book.createSheet("매출").createRow(0).createCell(0).setCellValue(value);
            book.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void 본문이_없는_형식이면_내려받지_않는다() {
        current("png", "a", 20);
        version("b", 20);

        assertThat(compare().status()).isEqualTo(CompareStatus.UNSUPPORTED);
        verify(storage, never()).getFileData(any());
    }

    @Test
    void 읽지_못한_파일은_상태로_알리고_자리를_돌려준다() {
        current("txt", "a", 20);
        version("b", 20);
        extractor = (file, ext) -> {
            throw new ExtractionException(ExtractionException.Reason.ENCRYPTED, null, null);
        };
        var service = service();

        for (int i = 0; i < 2; i++) {
            assertThat(service.compare(OWNER, FILE, OLD, null, VIEWER).status())
                    .isEqualTo(CompareStatus.EXTRACTION_FAILED);
        }
    }

    @Test
    void 막힌_내용은_읽기_전에_거절한다() {
        current("txt", "a", 20);
        version("b", 20);
        var blocked = MalwareBlockedException.detected(List.of("old"));
        willThrow(blocked)
                .given(deliveryGuard)
                .checkDeliverable(eq(OWNER), argThat((java.util.Collection<DeliveryGuard.Content> c) -> c.size() == 2));

        assertThatThrownBy(this::compare).isSameAs(blocked);
        verify(storage, never()).getFileData(any());
    }

    @Test
    void 휴지통의_파일은_찾지_못한다() {
        given(sourceReader.find(OWNER, FILE)).willReturn(Optional.of(source("txt", 20, true)));

        assertThatThrownBy(this::compare).isInstanceOf(ApiRuntimeException.class);
        verify(deliveryGuard, never()).checkDeliverable(eq(OWNER), anyCollection());
    }

    @Test
    void 자리가_없으면_기다리다_거절한다() throws Exception {
        assertBusy(1, VIEWER + 1);
    }

    @Test
    void 자리가_남아도_한_사람은_하나만_쓴다() throws Exception {
        assertBusy(2, VIEWER);
    }

    /** VIEWER 가 비교하는 동안 other 의 요청은 거절된다 */
    private void assertBusy(int slots, int other) throws Exception {
        this.slots = slots;
        current("txt", "a", 20);
        version("b", 20);
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        TextExtractor plain = extractor;
        extractor = (file, ext) -> {
            started.countDown();
            try {
                finish.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return plain.extract(file, ext);
        };
        var service = service();
        var running = CompletableFuture.supplyAsync(() -> service.compare(OWNER, FILE, OLD, null, VIEWER));
        started.await();

        assertThatThrownBy(() -> service.compare(OWNER, FILE, OLD, null, other))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(VersionCompareErrorCode.BUSY));

        finish.countDown();
        assertThat(running.get().status()).isEqualTo(CompareStatus.COMPARED);
        assertThat(service.compare(OWNER, FILE, OLD, null, other).status()).isEqualTo(CompareStatus.COMPARED);
    }

    private VersionComparison compare() {
        return service().compare(OWNER, FILE, OLD, null, VIEWER);
    }

    private VersionCompareService service() {
        return new VersionCompareService(
                sourceReader,
                versions,
                deliveryGuard,
                storage,
                extractor,
                new WorkbookReader(parser, WRITE_LIMIT),
                new DocumentAiProperty.Extract(
                        DataSize.ofMegabytes(1),
                        WRITE_LIMIT,
                        Duration.ofSeconds(5),
                        Set.of("txt", "pdf", "docx", "xlsx")),
                new DocumentAiProperty.Compare(slots, Duration.ofMillis(50), 500, 200_000));
    }

    private void current(String ext, String text, long size) {
        given(sourceReader.find(OWNER, FILE)).willReturn(Optional.of(source(ext, size, false)));
        stored("current", text);
    }

    private void version(String text, long size) {
        given(versions.findResourceVersion(argThat(q -> q != null && q.getResourceVersionSeq() == OLD)))
                .willReturn(new ResourceVersionKeyData(OLD, FILE, OWNER, 1, size, "old"));
        stored("old", text);
    }

    private void stored(String key, String text) {
        stored(key, text.getBytes(StandardCharsets.UTF_8));
    }

    private void stored(String key, byte[] bytes) {
        given(storage.getFileData(key))
                .willAnswer(
                        i -> new FileData("application/octet-stream", new ByteArrayInputStream(bytes), bytes.length));
    }

    private static DocumentSource source(String ext, long size, boolean deleted) {
        return new DocumentSource(
                OWNER,
                FILE,
                1,
                ResourceType.FILE,
                "a." + ext,
                ext,
                null,
                size,
                "current",
                2,
                deleted,
                List.of(),
                Instant.now());
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
