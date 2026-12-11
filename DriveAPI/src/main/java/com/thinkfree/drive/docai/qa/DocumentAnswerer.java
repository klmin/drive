package com.thinkfree.drive.docai.qa;

import java.util.List;

/** 답변 생성 포트 — 근거만으로 답하고 [n] 으로 인용한다 */
public interface DocumentAnswerer {

    AnswerResult answer(String question, List<Evidence> evidences);
}
