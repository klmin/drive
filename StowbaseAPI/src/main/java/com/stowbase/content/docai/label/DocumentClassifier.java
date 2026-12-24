package com.stowbase.content.docai.label;

import com.stowbase.drive.resource.insight.DocumentLabels;

/** 본문 → 분류 포트. 결과는 {@link DocumentLabels} 라 목록 밖 값이 나올 수 없다 */
public interface DocumentClassifier {

    /** 외부 호출이 없는 제공자(hash — 개발·측정용)는 분류하지 않는다 */
    DocumentClassifier NONE = new DocumentClassifier() {
        @Override
        public DocumentLabels classify(String fileName, String text) {
            return DocumentLabels.EMPTY;
        }

        @Override
        public String version() {
            return "none";
        }
    };

    /**
     * @param fileName 파일 이름 — 문맥 힌트
     * @param text     본문 앞부분
     */
    DocumentLabels classify(String fileName, String text);

    /** 분류와 함께 저장하는 판 — 다른 판으로 분류한 파일은 백필이 다시 분류한다 */
    String version();
}
