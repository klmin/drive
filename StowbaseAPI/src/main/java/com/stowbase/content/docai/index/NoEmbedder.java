package com.stowbase.content.docai.index;

import java.util.Collections;
import java.util.List;

/**
 * 임베딩 제공자가 없는 서버(provider=none) — 벡터 없이 색인해 키워드 검색만 된다.
 * 모델 이름이 색인 상태에 남으므로, 나중에 제공자를 넣고 백필하면 Tika 를 다시 돌리지 않고 벡터까지 다시 색인된다.
 */
public class NoEmbedder implements Embedder {

    public static final String MODEL = "none";

    /** @return 입력과 같은 크기의 null 목록 */
    @Override
    public List<float[]> embed(List<String> texts) {
        return Collections.nCopies(texts.size(), null);
    }

    @Override
    public String modelName() {
        return MODEL;
    }

    @Override
    public int dimensions() {
        return 0;
    }
}
