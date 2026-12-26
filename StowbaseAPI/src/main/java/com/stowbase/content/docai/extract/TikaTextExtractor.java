package com.stowbase.content.docai.extract;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.drive.application.file.PlainTextDecoder;
import com.stowbase.drive.application.file.properties.FileContentProperty;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.PDF;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.parser.ocr.TesseractOCRConfig;
import org.apache.tika.parser.pdf.PDFParserConfig;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * in-process Tika 추출 — 제한값(설계 §5): 글자 수 상한(writeLimit, 넘으면 거기까지 + truncated), 파일당 시간 상한(timeout).
 * <ul>
 *   <li>평문 계열(txt·md·csv·tsv·log)은 파서 없이 디코딩(MCP stowbase_read_file 과 같은 다국어 3단 디코더)</li>
 *   <li>나머지는 AutoDetectParser 의 XHTML 이벤트를 받아 블록 경계에 줄바꿈을 넣고, page·slide 경계 글자 위치를 남긴다(청크의 page_no)</li>
 *   <li>시간 초과는 파싱 스레드를 interrupt 하고 실패로 돌려준다. 파서가 interrupt 를 무시하면 스레드가 끝날 때까지 CPU 를 쓴다 —
 *       이게 잦으면 구현을 Tika Server(HTTP, 프로세스 격리)로 바꾼다(설계 §5 ④)</li>
 * </ul>
 * AutoDetectParser 는 스레드 안전하다(호출마다 ParseContext·핸들러를 새로 만든다).
 */
public class TikaTextExtractor implements TextExtractor, AutoCloseable {

    private static final Set<String> PLAIN_TEXT = Set.of("txt", "md", "csv", "tsv", "log");
    private static final Set<String> BLOCKS =
            Set.of("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "br", "pre", "blockquote", "title");
    private static final Set<String> CELLS = Set.of("td", "th");
    private static final Set<String> PAGE_CLASSES = Set.of("page", "slide-content");

    /**
     * 유니코드로 바꾸지 못한 글자가 이보다 많은 PDF 는 읽지 못한 것으로 본다. 공개 PDF 64개에서 깨진 문서는 89%,
     * 머리글만 깨진 정상 문서는 15%, 나머지는 0% 였다(docs/design/ocr.md "글꼴이 깨진 PDF")
     */
    private static final double MAX_UNMAPPED_RATIO = 0.5;

    /** 글자가 이보다 적은 쪽은 쪽 번호·머리글만 읽힌 것일 수 있다(docs/design/ocr.md "글자가 그림이나 도형으로만 있는 쪽") */
    private static final int MIN_PAGE_LETTERS = 50;

    private final Parser parser = new AutoDetectParser();
    private final BoundedParser bounded;
    private final DocumentAiProperty.Extract limits;
    private final int charsetConfidenceThreshold;
    private final boolean forCompare;

    public TikaTextExtractor(DocumentAiProperty.Extract limits, FileContentProperty fileContentProperty) {
        this(limits, fileContentProperty, BoundedParser.unlimitedThreads("docai-tika-", limits.timeout()), false);
    }

    /**
     * 버전 비교용. PDF 는 줄바꿈을 살리고(쪽마다 되풀이되는 줄을 가려낸다) 책갈피를 뺀다(본문의 제목이 문서 끝에 한 번 더 붙어 같은 변경이 두 번 나온다).
     */
    public static TikaTextExtractor forCompare(
            DocumentAiProperty.Extract limits, FileContentProperty fileContentProperty, BoundedParser bounded) {
        return new TikaTextExtractor(limits, fileContentProperty, bounded, true);
    }

    private TikaTextExtractor(
            DocumentAiProperty.Extract limits,
            FileContentProperty fileContentProperty,
            BoundedParser bounded,
            boolean forCompare) {
        this.bounded = bounded;
        this.forCompare = forCompare;
        this.limits = limits;
        this.charsetConfidenceThreshold = fileContentProperty.charsetConfidenceThreshold();
    }

    @Override
    public ExtractedText extract(Path file, String ext) throws ExtractionException {
        return bounded.parse(() -> PLAIN_TEXT.contains(ext) ? decode(file) : parse(file, ext));
    }

    private ExtractedText decode(Path file) throws IOException {
        // 한 글자 최대 4바이트(UTF-8) — 상한 글자 수를 넘길 만큼만 읽는다
        long maxBytes = limits.writeLimit() * 4L;
        byte[] bytes;
        boolean moreBytes;
        try (InputStream content = Files.newInputStream(file)) {
            bytes = content.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, maxBytes));
            moreBytes = content.read() != -1;
        }
        String text = PlainTextDecoder.decode(bytes, charsetConfidenceThreshold);
        if (text.length() > limits.writeLimit()) {
            return ExtractedText.plain(text.substring(0, limits.writeLimit()), true);
        }
        return ExtractedText.plain(text, moreBytes);
    }

    private ExtractedText parse(Path file, String ext) throws Exception {
        long started = System.nanoTime();
        var handler = new PageTrackingHandler(limits.writeLimit(), forCompare);
        var metadata = new Metadata();
        try (InputStream content = TikaInputStream.get(file)) {
            parser.parse(content, handler, metadata, parseContext());
        } catch (Exception e) {
            // 상한 도달 신호는 파서에 따라 TikaException·IOException 으로 감싸여 나온다 — 상한에 걸린 뒤의 예외는 정상 종료로 본다
            if (!handler.truncated()) {
                throw e;
            }
        }
        // 상한에 걸릴 만큼 글자가 나온 문서는 읽을 수 있는 것으로 본다. 비교는 읽힌 글자끼리만 한다
        if (forCompare || handler.truncated() || !"pdf".equals(ext)) {
            return handler.result(false, List.of());
        }
        if (mostlyUnmapped(metadata)) {
            return handler.result(true, List.of());
        }
        var sparse = handler.sparsePages();
        var drawn = new DrawnPageFinder(started + limits.timeout().toNanos() / 2).find(file, sparse);
        return handler.result(!drawn.isEmpty() && sparse.size() == handler.pageCount(), drawn);
    }

    private static boolean mostlyUnmapped(Metadata metadata) {
        String ratio = metadata.get(PDF.OVERALL_PERCENTAGE_UNMAPPED_UNICODE_CHARS);
        return ratio != null && Double.parseDouble(ratio) > MAX_UNMAPPED_RATIO;
    }

    /** Tika 는 서버에 tesseract 가 있으면 스스로 OCR 한다 — 그림은 대기열을 거쳐 격리 프로세스에서만 읽는다(OcrTextExtractor) */
    private ParseContext parseContext() {
        var ocr = new TesseractOCRConfig();
        ocr.setSkipOcr(true);
        var pdf = new PDFParserConfig();
        pdf.setOcrStrategy(PDFParserConfig.OCR_STRATEGY.NO_OCR);
        pdf.setExtractBookmarksText(!forCompare);
        var context = new ParseContext();
        context.set(TesseractOCRConfig.class, ocr);
        context.set(PDFParserConfig.class, pdf);
        return context;
    }

    @Override
    public void close() {
        bounded.close();
    }

    /** XHTML 이벤트 → 평문. 블록 끝 줄바꿈, 셀 끝 탭, page·slide 시작 위치 기록, 상한에서 중단 */
    static final class PageTrackingHandler extends DefaultHandler {

        private final StringBuilder text = new StringBuilder();
        private final List<Integer> pageStarts = new ArrayList<>();
        private final int writeLimit;
        private final boolean keepLines;
        /** 쪽마다 공백을 뺀 글자 수. 링크 주소·책갈피는 화면에 없는 글자라 세지 않는다 */
        private final List<Integer> pageLetters = new ArrayList<>();

        private boolean inParagraph;
        private boolean lineEnded;
        /** 넣은 줄 끝 표시 수 — 상한에 세지 않는다. 세면 그만큼 문서 끝이 민감정보 검사에서 빠진다 */
        private int lineEnds;

        private final LimitReached limitReached = new LimitReached();
        private boolean truncated;

        PageTrackingHandler(int writeLimit, boolean keepLines) {
            this.writeLimit = writeLimit;
            this.keepLines = keepLines;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) {
            if ("div".equals(localName) && PAGE_CLASSES.contains(attributes.getValue("class"))) {
                pageStarts.add(text.length());
                pageLetters.add(0);
            }
            if ("p".equals(localName)) {
                inParagraph = true;
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws SAXException {
            if ("p".equals(localName)) {
                inParagraph = false;
                lineEnded = false;
            }
            if (BLOCKS.contains(localName)) {
                newline();
            } else if (CELLS.contains(localName)) {
                append("\t");
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) throws SAXException {
            if (length == 0) {
                return;
            }
            if (lineEnded) {
                lineEnded = false;
                if (separates(Character.codePointAt(ch, start, start + length))) {
                    text.append(ExtractedText.LINE_END);
                    lineEnds++;
                }
            }
            if (inParagraph && !pageLetters.isEmpty()) {
                pageLetters.set(pageLetters.size() - 1, pageLetters.getLast() + countLetters(ch, start, length));
            }
            append(new String(ch, start, length));
        }

        private static int countLetters(char[] ch, int start, int length) {
            int letters = 0;
            for (int i = start; i < start + length; i++) {
                if (!Character.isWhitespace(ch[i])) {
                    letters++;
                }
            }
            return letters;
        }

        /**
         * Tika 가 블록 뒤에 넣는 서식용 줄바꿈 — 줄바꿈은 endElement 에서 직접 넣으므로 버린다.
         * 문단 안의 것은 PDF 의 줄 끝이다. 비교할 때는 살리고, 본문 저장·색인에서는 다음 글자를 보고 띄운다
         */
        @Override
        public void ignorableWhitespace(char[] ch, int start, int length) throws SAXException {
            if (!inParagraph) {
                return;
            }
            if (keepLines) {
                newline();
            } else {
                lineEnded = true;
            }
        }

        /**
         * PDF 의 줄 끝과 다음 줄 사이를 띄울지. 한글·한자·가나는 낱말 중간에서도 줄이 바뀌어 붙여 두고,
         * 줄이 바뀌며 끊긴 번호·주소("010-1234-", "name@")도 잇는다
         */
        private boolean separates(int next) {
            if (text.isEmpty()) {
                return false;
            }
            int previous = text.codePointBefore(text.length());
            return !Character.isWhitespace(previous)
                    && !Character.isWhitespace(next)
                    && "-@/_".indexOf(previous) < 0
                    && !(breaksInsideWord(previous) && breaksInsideWord(next));
        }

        private static boolean breaksInsideWord(int letter) {
            if (letter == 'ー' || letter == 'ｰ') { // 가나의 장음 부호는 어느 문자에도 속하지 않는다
                return true;
            }
            return switch (Character.UnicodeScript.of(letter)) {
                case HANGUL, HAN, HIRAGANA, KATAKANA -> true;
                default -> false;
            };
        }

        private void newline() throws SAXException {
            if (!text.isEmpty() && text.charAt(text.length() - 1) != '\n') {
                append("\n");
            }
        }

        private void append(String value) throws SAXException {
            int room = writeLimit - (text.length() - lineEnds);
            if (value.length() > room) {
                text.append(value, 0, Math.max(room, 0));
                truncated = true;
                throw limitReached;
            }
            text.append(value);
        }

        boolean truncated() {
            return truncated;
        }

        int pageCount() {
            return pageLetters.size();
        }

        /** 글자가 거의 없는 쪽(1부터) */
        List<Integer> sparsePages() {
            return IntStream.range(0, pageLetters.size())
                    .filter(i -> pageLetters.get(i) < MIN_PAGE_LETTERS)
                    .mapToObj(i -> i + 1)
                    .toList();
        }

        ExtractedText result(boolean unreadable, List<Integer> unreadablePages) {
            return new ExtractedText(text.toString(), pageStarts, truncated, unreadable, unreadablePages);
        }
    }

    /** 상한 도달 신호(스택 없음) */
    static final class LimitReached extends SAXException {
        LimitReached() {
            super("write limit reached");
        }

        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }
    }
}
