package com.stowbase.drive.resource.insight;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 문서 종류 — 하나만 고른다. 이름은 DB·API 에 그대로 나가고 화면 이름은 메시지(documentLabel.type.*)다.
 * 값을 더하거나 뜻을 바꾸면 {@code ChatModelClassifier.VERSION} 을 올린다.
 */
@Getter
@RequiredArgsConstructor
public enum DocumentType {
    CONTRACT("contract, agreement, NDA, terms (계약서)"),
    QUOTATION("price quotation or estimate (견적서)"),
    INVOICE("invoice, bill, tax invoice, receipt (청구서, 세금계산서, 영수증)"),
    PROPOSAL("proposal or pitch to win approval or business (제안서)"),
    REPORT("report of results, analysis or status (보고서)"),
    PLAN("plan, roadmap, schedule, budget plan (기획서, 계획서)"),
    MEETING_NOTES("meeting minutes or notes (회의록)"),
    MANUAL("manual, guide, how-to, training material (매뉴얼, 가이드)"),
    SPECIFICATION("technical specification, design document, requirements (명세서, 설계서)"),
    POLICY("company rules, policy, procedure (규정, 정책)"),
    FORM("application form, template, certificate (신청서, 양식, 증명서)"),
    LETTER("official letter or notice (공문, 안내문)"),
    RESUME("resume, CV, cover letter (이력서, 자기소개서)"),
    OTHER("none of the above");

    /** 모델에게 주는 설명 */
    private final String hint;
}
