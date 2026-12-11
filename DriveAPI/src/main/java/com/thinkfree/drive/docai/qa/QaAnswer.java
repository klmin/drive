package com.thinkfree.drive.docai.qa;

import java.util.List;

public record QaAnswer(QaStatus status, String answer, String model, List<QaSource> sources) {

    public static QaAnswer noSources() {
        return new QaAnswer(QaStatus.NO_SOURCES, null, null, List.of());
    }
}
