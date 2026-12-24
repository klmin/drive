package com.stowbase.content.docai.index;

import java.util.List;

/** 임베딩 포트 — 입력 순서대로 벡터를 돌려준다 */
public interface Embedder {

    List<float[]> embed(List<String> texts);

    /** 색인 상태에 남길 모델 이름(바뀌면 재임베딩 대상) */
    String modelName();

    int dimensions();
}
