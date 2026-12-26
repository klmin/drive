package com.stowbase.content.docai.extract;

import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.OperatorName;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

/**
 * 글자가 거의 없는 PDF 쪽 중 글자가 그림(스캔)이나 도형(글꼴을 풀어 저장)으로 있을 만한 쪽을 찾는다.
 * 그리기 명령만 세고 그림은 풀지 않는다 — 푸는 것은 격리된 프로세스가 한다(PageRenderer).
 * 기준의 근거는 docs/design/ocr.md "글자가 그림이나 도형으로만 있는 쪽"
 */
@Slf4j
@RequiredArgsConstructor
class DrawnPageFinder {

    /** 그림이 쪽 넓이의 이만큼을 덮으면 스캔한 쪽으로 본다. 스캐너가 한 쪽을 잘게 잘라 넣기도 해 합쳐서 센다 */
    private static final double MIN_IMAGE_AREA = 0.25;

    /** 채운 곡선이 이만큼이면 글자를 도형으로 바꾼 쪽으로 본다. 한글 한 글자가 수십 개다 */
    private static final int MIN_FILLED_CURVES = 1000;

    private static final Set<String> CURVES = Set.of(
            OperatorName.CURVE_TO,
            OperatorName.CURVE_TO_REPLICATE_INITIAL_POINT,
            OperatorName.CURVE_TO_REPLICATE_FINAL_POINT);
    private static final Set<String> FILLS = Set.of(
            OperatorName.FILL_NON_ZERO,
            OperatorName.LEGACY_FILL_NON_ZERO,
            OperatorName.FILL_EVEN_ODD,
            OperatorName.FILL_NON_ZERO_AND_STROKE,
            OperatorName.FILL_EVEN_ODD_AND_STROKE,
            OperatorName.CLOSE_FILL_NON_ZERO_AND_STROKE,
            OperatorName.CLOSE_FILL_EVEN_ODD_AND_STROKE);
    private static final Set<String> UNFILLED =
            Set.of(OperatorName.ENDPATH, OperatorName.STROKE_PATH, OperatorName.CLOSE_AND_STROKE);

    /** 이 시각(nanoTime)이 지나면 더 보지 않는다 — 본문은 이미 읽었으므로 이것 때문에 시간 초과로 버리지 않게 */
    private final long deadline;

    /**
     * @param sparse 글자가 거의 없는 쪽(1부터)
     * @return 그중 OCR 로 읽을 쪽. 시간이 모자라 보지 못한 쪽도 넣는다 — 빼면 읽지 않은 쪽이 있다는 사실까지 사라진다
     */
    List<Integer> find(Path pdf, List<Integer> sparse) {
        List<Integer> found = new ArrayList<>();
        if (sparse.isEmpty()) {
            return found;
        }
        if (expired()) { // 큰 파일은 여는 데도 오래 걸린다
            return sparse;
        }
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            for (int i = 0; i < sparse.size(); i++) {
                int page = sparse.get(i);
                if (expired()) {
                    log.info("[DocumentExtraction] out of time looking for drawn pages, stopped at page {}", page);
                    found.addAll(sparse.subList(i, sparse.size()));
                    break;
                }
                // 첨부된 PDF 의 쪽도 본문에 이어지므로 번호가 더 클 수 있다
                if (page <= document.getNumberOfPages() && isDrawn(document.getPage(page - 1))) {
                    found.add(page);
                }
            }
        } catch (IOException | RuntimeException e) {
            log.info("[DocumentExtraction] drawn pages not checked: {}", e.toString());
        }
        return found;
    }

    private boolean isDrawn(PDPage page) {
        var counter = new DrawingCounter(page);
        try {
            counter.processPage(page);
        } catch (Enough e) { // 기준을 넘었거나, 보다가 시간이 끝나 판단하지 못했다
            return true;
        } catch (IOException | RuntimeException e) { // 이 쪽만 깨졌다 — 거기까지 센 것으로 판단한다
            log.debug("[DocumentExtraction] page content broken", e);
        }
        return counter.drawn();
    }

    boolean expired() {
        return System.nanoTime() - deadline > 0 || Thread.currentThread().isInterrupted();
    }

    private final class DrawingCounter extends PDFStreamEngine {

        private final Rectangle2D visible;
        private double imageArea;
        private int pathCurves;
        private int filledCurves;

        DrawingCounter(PDPage page) {
            var box = page.getCropBox();
            visible = new Rectangle2D.Double(box.getLowerLeftX(), box.getLowerLeftY(), box.getWidth(), box.getHeight());
            addOperator(new Save(this));
            addOperator(new Restore(this));
            addOperator(new Concatenate(this));
            addOperator(new DrawObject(this) {
                @Override
                public void process(Operator operator, List<COSBase> operands) throws IOException {
                    if (operands.isEmpty() || !(operands.getFirst() instanceof COSName name)) {
                        return;
                    }
                    if (getResources().isImageXObject(name)) {
                        addImage();
                    } else if (isForm(name)) { // 종류를 속인 그림을 여기서 풀지 않게
                        super.process(operator, operands);
                    }
                }
            });
        }

        boolean drawn() {
            return imageArea > 0 && imageArea >= MIN_IMAGE_AREA * visible.getWidth() * visible.getHeight()
                    || filledCurves >= MIN_FILLED_CURVES;
        }

        @Override
        protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
            String name = operator.getName();
            if (CURVES.contains(name)) {
                pathCurves++;
            } else if (FILLS.contains(name)) {
                filledCurves += pathCurves;
                pathCurves = 0;
            } else if (UNFILLED.contains(name)) {
                pathCurves = 0;
            } else if (OperatorName.BEGIN_INLINE_IMAGE.equals(name)) {
                addImage();
            } else {
                super.processOperator(operator, operands);
            }
            if (drawn() || expired()) {
                throw new Enough();
            }
        }

        private boolean isForm(COSName name) {
            var objects = getResources().getCOSObject().getCOSDictionary(COSName.XOBJECT);
            return objects != null
                    && objects.getDictionaryObject(name) instanceof COSStream stream
                    && COSName.FORM.equals(stream.getCOSName(COSName.SUBTYPE));
        }

        /** 그림은 지금 좌표계의 단위 사각형에 그려진다 */
        private void addImage() {
            var area = getGraphicsState()
                    .getCurrentTransformationMatrix()
                    .createAffineTransform()
                    .createTransformedShape(new Rectangle2D.Double(0, 0, 1, 1))
                    .getBounds2D()
                    .createIntersection(visible);
            if (area.getWidth() > 0 && area.getHeight() > 0) {
                imageArea += area.getWidth() * area.getHeight();
            }
        }
    }

    /** 더 볼 필요가 없다는 신호(스택 없음) */
    private static final class Enough extends RuntimeException {
        Enough() {
            super(null, null, false, false);
        }
    }
}
