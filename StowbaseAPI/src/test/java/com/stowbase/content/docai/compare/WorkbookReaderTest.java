package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.content.docai.extract.BoundedParser;
import com.stowbase.content.docai.extract.ExtractionException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.poi.hssf.record.crypto.Biff8EncryptionKey;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.crypt.EncryptionMode;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.xddf.usermodel.chart.AxisPosition;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorkbookReaderTest {

    @TempDir
    Path dir;

    private final BoundedParser parser = BoundedParser.fixedThreads("test-", 1, Duration.ofSeconds(30));
    private final WorkbookReader reader = new WorkbookReader(parser, 1_000);

    @AfterEach
    void close() {
        parser.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 빈_행과_빈_칸이_있어도_화면의_주소와_값_그대로_읽는다(boolean xlsx) throws Exception {
        try (var book = xlsx ? new XSSFWorkbook() : new HSSFWorkbook()) {
            var sheet = book.createSheet("매출");
            var first = sheet.createRow(1);
            first.createCell(1).setCellValue("이름");
            first.createCell(3).setCellValue(1234.5);
            var row = sheet.createRow(9);
            row.createCell(0).setCellValue(true);
            row.createCell(1).setCellErrorValue(FormulaError.DIV0.getCode());
            row.createCell(2).setCellFormula("D2*2");
            row.createCell(3).setCellFormula("B2&\"님\"");
            row.createCell(4).setCellValue(45_000);
            row.createCell(27).setCellValue("AB");
            var date = book.createCellStyle();
            date.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            row.getCell(4).setCellStyle(date);
            book.getCreationHelper().createFormulaEvaluator().evaluateAll();
            book.createSheet("빈 시트");
            book.createSheet("둘째").createRow(0).createCell(0).setCellValue("끝");

            var workbook = reader.read(write(book)).orElseThrow();

            assertThat(workbook.truncated()).isFalse();
            assertThat(cells(workbook))
                    .containsExactly(
                            Map.entry(
                                    "매출",
                                    List.of(
                                            "2{1=이름, 3=1234.5}",
                                            "10{0=TRUE, 1=#DIV/0!, 2=2469, 3=이름님, 4=2023-03-15, 27=AB}")),
                            Map.entry("빈 시트", List.of()),
                            Map.entry("둘째", List.of("1{0=끝}")));
        }
    }

    @Test
    void 글자_칸에_적힌_ERROR_는_그대로_둔다() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var row = book.createSheet("s").createRow(0);
            row.createCell(0).setCellValue("ERROR:#N/A");
            row.createCell(1).setCellErrorValue(FormulaError.NA.getCode());

            assertThat(cells(reader.read(write(book)).orElseThrow()))
                    .containsExactly(Map.entry("s", List.of("1{0=ERROR:#N/A, 1=#N/A}")));
        }
    }

    @Test
    void 시트에_끼운_차트의_값은_칸으로_읽지_않는다() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("차트");
            sheet.createRow(0).createCell(0).setCellValue(7);
            var drawing = sheet.createDrawingPatriarch();
            var chart = drawing.createChart(drawing.createAnchor(0, 0, 0, 0, 3, 3, 9, 9));
            var data = chart.createData(
                    ChartTypes.LINE,
                    chart.createCategoryAxis(AxisPosition.BOTTOM),
                    chart.createValueAxis(AxisPosition.LEFT));
            data.addSeries(
                    XDDFDataSourcesFactory.fromArray(new String[] {"가"}),
                    XDDFDataSourcesFactory.fromArray(new Double[] {99.0}));
            chart.plot(data);

            assertThat(cells(reader.read(write(book)).orElseThrow()))
                    .containsExactly(Map.entry("차트", List.of("1{0=7}")));
        }
    }

    @Test
    void 글자_수_상한을_넘으면_알린다() throws Exception {
        for (var book : List.of(new XSSFWorkbook(), new HSSFWorkbook())) {
            var sheet = book.createSheet("s");
            sheet.createRow(0).createCell(0).setCellValue("가");
            sheet.createRow(1).createCell(0).setCellValue("나".repeat(1_000));

            var workbook = reader.read(write(book)).orElseThrow();
            assertThat(workbook.truncated()).isTrue();
        }
    }

    @Test
    void 시트에서_쓰지_않아도_공유_문자열이_상한을_넘으면_읽지_않는다() throws Exception {
        try (var book = new XSSFWorkbook()) {
            book.createSheet("s").createRow(0).createCell(0).setCellValue(1);
            book.getSharedStringSource().addSharedStringItem(new XSSFRichTextString("가".repeat(1_001)));

            assertThat(reader.read(write(book)).orElseThrow().truncated()).isTrue();
        }
    }

    @Test
    void 칸이_너무_많으면_거기까지_읽고_알린다() throws Exception {
        try (var book = new SXSSFWorkbook(10)) {
            var sheet = book.createSheet("s");
            for (int r = 0; r <= WorkbookReader.MAX_CELLS / 1_000; r++) {
                var row = sheet.createRow(r);
                for (int c = 0; c < 1_000; c++) {
                    row.createCell(c).setCellValue(1);
                }
            }

            var workbook =
                    new WorkbookReader(parser, 10_000_000).read(write(book)).orElseThrow();
            assertThat(workbook.truncated()).isTrue();
            assertThat(workbook.sheets().getFirst().rows()).hasSize(WorkbookReader.MAX_CELLS / 1_000);
        }
    }

    @Test
    void 칸_하나가_상한보다_길면_다_모으지_않고_멈춘다() throws Exception {
        try (var book = new SXSSFWorkbook(10)) { // 글자를 시트 안에 적는다
            book.createSheet("s").createRow(0).createCell(0).setCellValue("가".repeat(1_001));

            assertThat(reader.read(write(book)).orElseThrow().truncated()).isTrue();
        }
    }

    @Test
    void 시트가_너무_많으면_알리고_긴_시트_이름은_자른다() throws Exception {
        try (var book = new XSSFWorkbook()) {
            book.createSheet("s");
            book.getCTWorkbook().getSheets().getSheetArray(0).setName("가".repeat(5_000));
            assertThat(reader.read(write(book))
                            .orElseThrow()
                            .sheets()
                            .getFirst()
                            .name())
                    .hasSize(WorkbookReader.MAX_SHEET_NAME);

            for (int i = 0; i < WorkbookReader.MAX_SHEETS; i++) {
                book.createSheet("s" + i);
            }
            assertThat(reader.read(write(book)).orElseThrow().truncated()).isTrue();
        }
    }

    /** 엑셀이 아닌 도구가 만든 xls — 길이가 같은 한 글자짜리 LABEL 로 LABELSST 를 바꿔 적는다 */
    @Test
    void 글자를_칸에_바로_적은_xls_도_읽는다() throws Exception {
        byte[] bytes;
        try (var book = new HSSFWorkbook()) {
            book.createSheet("s").createRow(0).createCell(0).setCellValue("x");
            bytes = Files.readAllBytes(write(book));
        }
        var hex = HexFormat.of();
        var labelSst = "fd000a0000000000"; // sid, 길이 10, 0행 0열
        var content = hex.formatHex(bytes);
        int at = content.indexOf(labelSst);
        assertThat(at).isPositive().isEven();
        var label = "04020a00000000000f0001000059"; // sid, 길이 10, 0행 0열, 서식, 글자 수 1, 1바이트 글자, Y
        var patched = hex.parseHex(content.substring(0, at) + label + content.substring(at + label.length()));

        var workbook = reader.read(Files.write(dir.resolve("label"), patched)).orElseThrow();

        assertThat(cells(workbook)).containsExactly(Map.entry("s", List.of("1{0=Y}")));
    }

    @Test
    void 옛_엑셀은_칸으로_읽지_않는다() throws Exception {
        try (var fs = new POIFSFileSystem();
                var out = Files.newOutputStream(dir.resolve("old"))) {
            fs.createDocument(new java.io.ByteArrayInputStream(new byte[] {9, 8, 8, 0, 0, 5, 5, 0}), "Book");
            fs.writeFilesystem(out);
        }

        assertThat(reader.read(dir.resolve("old"))).isEmpty();
    }

    @Test
    void 엑셀이_아닌_내용은_비어_있고_손상된_파일은_실패다() throws Exception {
        assertThat(reader.read(Files.writeString(dir.resolve("text"), "<table>")))
                .isEmpty();
        try (var document = new org.apache.poi.xwpf.usermodel.XWPFDocument();
                var out = Files.newOutputStream(dir.resolve("word"))) {
            document.write(out);
        }
        assertThat(reader.read(dir.resolve("word"))).isEmpty();

        assertThatThrownBy(() -> reader.read(Files.write(dir.resolve("zip"), new byte[] {'P', 'K', 3, 4, 0, 0, 0, 0})))
                .isInstanceOf(ExtractionException.class);
    }

    @Test
    void 암호가_걸린_파일은_실패다() throws Exception {
        var xlsx = dir.resolve("locked.xlsx");
        try (var fs = new POIFSFileSystem();
                var book = new XSSFWorkbook()) {
            book.createSheet("s");
            var encryptor = new EncryptionInfo(EncryptionMode.agile).getEncryptor();
            encryptor.confirmPassword("secret");
            try (var data = encryptor.getDataStream(fs)) {
                book.write(data);
            }
            try (var out = Files.newOutputStream(xlsx)) {
                fs.writeFilesystem(out);
            }
        }
        Path xls;
        try (var book = new HSSFWorkbook()) {
            book.createSheet("s").createRow(0).createCell(0).setCellValue("비밀");
            Biff8EncryptionKey.setCurrentUserPassword("secret");
            xls = write(book);
        } finally {
            Biff8EncryptionKey.setCurrentUserPassword(null);
        }

        for (Path file : List.of(xlsx, xls)) {
            assertThatThrownBy(() -> reader.read(file))
                    .isInstanceOfSatisfying(
                            ExtractionException.class,
                            e -> assertThat(e.getReason()).isEqualTo(ExtractionException.Reason.ENCRYPTED));
        }
    }

    private Path write(org.apache.poi.ss.usermodel.Workbook book) throws IOException {
        var file = Files.createTempFile(dir, "book", "");
        try (var out = Files.newOutputStream(file)) {
            book.write(out);
        }
        return file;
    }

    private static List<Map.Entry<String, List<String>>> cells(Workbook workbook) {
        return workbook.sheets().stream()
                .map(sheet -> Map.entry(
                        sheet.name(),
                        sheet.rows().stream()
                                .map(row -> row.number() + row.cells().toString())
                                .collect(Collectors.toList())))
                .toList();
    }
}
