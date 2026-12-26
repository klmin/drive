package com.stowbase.content.docai.compare;

import com.stowbase.content.docai.compare.Workbook.Row;
import com.stowbase.content.docai.compare.Workbook.Sheet;
import com.stowbase.content.docai.extract.BoundedParser;
import com.stowbase.content.docai.extract.ExtractionException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hssf.eventusermodel.FormatTrackingHSSFListener;
import org.apache.poi.hssf.eventusermodel.HSSFEventFactory;
import org.apache.poi.hssf.eventusermodel.HSSFListener;
import org.apache.poi.hssf.eventusermodel.HSSFRequest;
import org.apache.poi.hssf.record.BOFRecord;
import org.apache.poi.hssf.record.BoolErrRecord;
import org.apache.poi.hssf.record.BoundSheetRecord;
import org.apache.poi.hssf.record.CellValueRecordInterface;
import org.apache.poi.hssf.record.EOFRecord;
import org.apache.poi.hssf.record.FormulaRecord;
import org.apache.poi.hssf.record.LabelRecord;
import org.apache.poi.hssf.record.LabelSSTRecord;
import org.apache.poi.hssf.record.NumberRecord;
import org.apache.poi.hssf.record.Record;
import org.apache.poi.hssf.record.SSTRecord;
import org.apache.poi.hssf.record.StringRecord;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.openxml4j.opc.PackageRelationshipTypes;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.poifs.crypt.Decryptor;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler.SheetContentsHandler;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.xml.sax.Attributes;
import org.xml.sax.ContentHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * 엑셀(xlsx·xls)을 칸으로 읽는다. 통째로 메모리에 올리지 않고 흘려 읽으며 화면에 보이는 값만 남긴다(수식은 저장된 결과).
 * 본문 추출에 쓰는 Tika 는 빈 행이 있으면 행 번호가 틀어지고 xls 의 TRUE·오류 값을 빠뜨려 쓰지 않는다.
 */
@RequiredArgsConstructor
public class WorkbookReader {

    /** 칸 수 상한 — 한 글자짜리 칸이 많으면 글자 수보다 칸이 메모리를 많이 쓴다 */
    static final int MAX_CELLS = 500_000;

    static final int MAX_SHEETS = 1_000;

    /** 엑셀은 31자까지지만 파일에는 더 길게 적을 수 있다 — 칸 주소마다 붙으므로 자른다 */
    static final int MAX_SHEET_NAME = 100;

    private static final String WORKBOOK = "Workbook";

    static {
        // POI 기본값 1,000 은 그림이 많은 엑셀에 모자란다. JVM 에 하나뿐인 값이라 Tika 의 OOXMLParser 가 정하는 값과 맞춘다
        // (맞추지 않으면 Tika 가 먼저 쓰였는지에 따라 같은 파일이 읽히기도 하고 실패하기도 한다)
        ZipSecureFile.setMaxFileCount(10_000);
    }

    private final BoundedParser parser;
    /** 읽는 글자 수 상한 */
    private final int writeLimit;

    /** @return 내용이 엑셀이 아니거나 칸으로 읽지 못하는 옛 형식·드문 형식이면 비어 있다 */
    Optional<Workbook> read(Path file) throws ExtractionException {
        return parser.parse(() -> {
            var cells = new Cells();
            try {
                boolean read = switch (FileMagic.valueOf(file.toFile())) {
                    case OOXML -> readXlsx(file.toFile(), cells);
                    case OLE2 -> readXls(file.toFile(), cells);
                    default -> false;
                };
                return read ? Optional.of(cells.workbook(false)) : Optional.empty();
            } catch (LimitReached e) {
                return Optional.of(cells.workbook(true));
            }
        });
    }

    private boolean readXlsx(File file, Cells cells)
            throws IOException, OpenXML4JException, SAXException, javax.xml.parsers.ParserConfigurationException {
        try (OPCPackage pkg = OPCPackage.open(file, PackageAccess.READ)) {
            if (!isWorkbook(pkg)) {
                return false;
            }
            var strings = new SharedStrings(pkg, writeLimit);
            var reader = new XSSFReader(pkg);
            var styles = reader.getStylesTable();
            var sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            while (sheets.hasNext()) {
                try (InputStream sheet = sheets.next()) {
                    cells.startSheet(sheets.getSheetName());
                    var xml = XMLHelper.newXMLReader();
                    var sheetCells = new XlsxCells(cells);
                    var handler =
                            new XSSFSheetXMLHandler(styles, strings, sheetCells, new DataFormatter(Locale.US), false);
                    xml.setContentHandler(new SheetXml(handler, sheetCells, writeLimit));
                    xml.parse(new InputSource(sheet));
                }
            }
            return true;
        }
    }

    /** 이름만 xlsx 인 다른 문서, 바이너리(xlsb)·Strict 형식은 POI 가 칸을 돌려주지 않는다 */
    private static boolean isWorkbook(OPCPackage pkg) {
        for (var relation : pkg.getRelationshipsByType(PackageRelationshipTypes.CORE_DOCUMENT)) {
            PackagePart part = pkg.getPart(relation);
            String type = part == null ? "" : part.getContentType().toLowerCase(Locale.ROOT);
            if (type.contains("sheet") && type.endsWith("main+xml")) {
                return true;
            }
        }
        return false;
    }

    private static boolean readXls(File file, Cells cells) throws IOException {
        try (var fs = new POIFSFileSystem(file, true)) {
            var root = fs.getRoot();
            if (root.hasEntryCaseInsensitive(Decryptor.DEFAULT_POIFS_ENTRY)) { // 암호를 건 xlsx
                throw new EncryptedDocumentException("encrypted package");
            }
            if (!root.hasEntryCaseInsensitive(WORKBOOK)) { // Excel 95 이하는 Book 이다
                return false;
            }
            var listener = new XlsCells(cells);
            var request = new HSSFRequest();
            request.addListenerForAllRecords(listener.formats);
            new HSSFEventFactory().processWorkbookEvents(request, root);
            return true;
        }
    }

    /** 읽은 칸을 모은다 */
    private final class Cells {

        private final List<Sheet> sheets = new ArrayList<>();
        private SortedMap<Integer, SortedMap<Integer, String>> rows = new TreeMap<>();
        private String name;
        private int chars;
        private int count;

        void startSheet(String sheetName) {
            checkInterrupted();
            endSheet();
            if (sheets.size() >= MAX_SHEETS) {
                throw new LimitReached();
            }
            name = TextComparer.cut(sheetName, MAX_SHEET_NAME);
        }

        void add(int row, int column, String value) {
            if (value == null || value.isBlank()) {
                return;
            }
            chars += value.length();
            if (chars > writeLimit || ++count > MAX_CELLS) {
                throw new LimitReached();
            }
            rows.computeIfAbsent(row, r -> new TreeMap<>()).put(column, value);
        }

        Workbook workbook(boolean truncated) {
            endSheet();
            return new Workbook(List.copyOf(sheets), truncated);
        }

        private void endSheet() {
            if (name != null) {
                sheets.add(new Sheet(
                        name,
                        rows.entrySet().stream()
                                .map(row -> new Row(row.getKey() + 1, row.getValue()))
                                .toList()));
            }
            name = null;
            rows = new TreeMap<>();
        }
    }

    @RequiredArgsConstructor
    private static final class XlsxCells implements SheetContentsHandler {

        private static final String ERROR = "ERROR:";

        private final Cells cells;
        private int row;
        private int column;
        /** 읽는 칸이 오류 칸인지 — POI 는 값 앞에 ERROR: 를 붙이는데 글자 칸에도 같은 글이 있을 수 있다 */
        private boolean error;

        @Override
        public void startRow(int rowNum) {
            row = rowNum;
            column = -1;
        }

        @Override
        public void endRow(int rowNum) {}

        @Override
        public void cell(String reference, String value, XSSFComment comment) {
            column = reference == null ? column + 1 : new CellReference(reference).getCol(); // 주소는 생략할 수 있다
            cells.add(row, column, error && value.startsWith(ERROR) ? value.substring(ERROR.length()) : value);
        }
    }

    /** xls 의 레코드 흐름. 시트 안에 끼운 차트도 자기 숫자 칸을 가지므로 바깥 시트의 것만 읽는다 */
    private static final class XlsCells implements HSSFListener {

        private final Cells cells;
        private final FormatTrackingHSSFListener formats = new FormatTrackingHSSFListener(this, Locale.US);
        private final List<BoundSheetRecord> bounds = new ArrayList<>();
        private List<BoundSheetRecord> ordered;
        private SSTRecord strings;
        private int depth;
        private int sheet = -1;
        /** 결과가 글자인 수식 — 글자는 다음 레코드에 온다 */
        private CellValueRecordInterface textFormula;

        XlsCells(Cells cells) {
            this.cells = cells;
        }

        @Override
        public void processRecord(Record item) {
            checkInterrupted();
            switch (item) {
                case BoundSheetRecord bound -> bounds.add(bound);
                case SSTRecord sst -> strings = sst;
                case BOFRecord bof -> start(bof);
                case EOFRecord eof -> depth--;
                case CellValueRecordInterface cell when inSheet() -> cell(cell);
                case StringRecord text
                when inSheet() && textFormula != null -> {
                    add(textFormula, text.getString());
                    textFormula = null;
                }
                default -> {}
            }
        }

        private void start(BOFRecord bof) {
            if (depth++ > 0 || bof.getType() == BOFRecord.TYPE_WORKBOOK) {
                return;
            }
            if (ordered == null) {
                ordered = List.of(BoundSheetRecord.orderByBofPosition(bounds));
            }
            sheet++;
            cells.startSheet(sheet < ordered.size() ? ordered.get(sheet).getSheetname() : "#" + (sheet + 1));
        }

        private boolean inSheet() {
            return depth == 1 && sheet >= 0;
        }

        private void cell(CellValueRecordInterface cell) {
            textFormula = null;
            switch (cell) {
                case LabelSSTRecord label ->
                    add(cell, strings.getString(label.getSSTIndex()).getString());
                case LabelRecord label -> add(cell, label.getValue()); // 글자를 칸에 바로 적는 도구가 있다
                case NumberRecord number -> add(cell, formats.formatNumberDateCell(number));
                case BoolErrRecord value ->
                    add(cell, value.isBoolean() ? bool(value.getBooleanValue()) : error(value.getErrorValue()));
                case FormulaRecord formula -> formula(formula);
                default -> {}
            }
        }

        private void formula(FormulaRecord formula) {
            switch (formula.getCachedResultTypeEnum()) {
                case STRING -> textFormula = formula;
                case BOOLEAN -> add(formula, bool(formula.getCachedBooleanValue()));
                case ERROR -> add(formula, error(formula.getCachedErrorValue()));
                default -> add(formula, formats.formatNumberDateCell(formula));
            }
        }

        private void add(CellValueRecordInterface cell, String value) {
            cells.add(cell.getRow(), cell.getColumn(), value);
        }

        private static String bool(boolean value) {
            return value ? "TRUE" : "FALSE";
        }

        private static String error(int code) {
            return FormulaError.isValidCode(code) ? FormulaError.forInt(code).getString() : "#ERROR";
        }
    }

    /** 시트 XML 을 넘기며 취소, 칸의 종류, 칸 하나의 길이를 본다 — 뒤의 핸들러는 칸이 끝날 때까지 글자를 모으기만 한다 */
    private static final class SheetXml extends DefaultHandler {

        private final ContentHandler handler;
        private final XlsxCells cells;
        private final int limit;
        private int chars;

        SheetXml(ContentHandler handler, XlsxCells cells, int limit) {
            this.handler = handler;
            this.cells = cells;
            this.limit = limit;
        }

        @Override
        public void startElement(String uri, String localName, String name, Attributes attributes) throws SAXException {
            checkInterrupted();
            if ("c".equals(localName)) {
                chars = 0;
                cells.error = "e".equals(attributes.getValue("t"));
            }
            handler.startElement(uri, localName, name, attributes);
        }

        @Override
        public void endElement(String uri, String localName, String name) throws SAXException {
            handler.endElement(uri, localName, name);
        }

        @Override
        public void characters(char[] ch, int start, int length) throws SAXException {
            chars += length;
            if (chars > limit) {
                throw new LimitReached();
            }
            handler.characters(ch, start, length);
        }
    }

    /** xlsx 가 칸의 글자를 따로 모아 둔 표. 시트보다 먼저 통째로 올라오므로 푸는 동안 상한을 본다 */
    private static final class SharedStrings extends ReadOnlySharedStringsTable {

        private final int limit;
        private int chars;
        private int count;

        SharedStrings(OPCPackage pkg, int limit) throws IOException, SAXException {
            this.limit = limit; // 표는 상위 생성자가 읽는다
            super(pkg, false);
        }

        @Override
        public void startElement(String uri, String localName, String name, Attributes attributes) throws SAXException {
            checkInterrupted();
            if ("si".equals(localName) && ++count > MAX_CELLS) {
                throw new LimitReached();
            }
            super.startElement(uri, localName, name, attributes);
        }

        @Override
        public void characters(char[] ch, int start, int length) throws SAXException {
            chars += length;
            if (chars > limit) {
                throw new LimitReached();
            }
            super.characters(ch, start, length);
        }
    }

    private static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) {
            throw new IllegalStateException("interrupted");
        }
    }

    private static final class LimitReached extends RuntimeException {
        LimitReached() {
            super(null, null, false, false);
        }
    }
}
