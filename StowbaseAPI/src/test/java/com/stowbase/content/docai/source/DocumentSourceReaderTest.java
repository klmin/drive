package com.stowbase.content.docai.source;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DocumentSourceReaderTest {

    @Test
    void 경로_seq_문자열을_목록으로() {
        assertThat(DocumentSourceReader.parsePath("3/7/12/")).containsExactly(3L, 7L, 12L);
        assertThat(DocumentSourceReader.parsePath("")).isEmpty();
        assertThat(DocumentSourceReader.parsePath(null)).isEmpty();
    }
}
