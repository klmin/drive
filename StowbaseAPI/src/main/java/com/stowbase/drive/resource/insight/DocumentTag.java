package com.stowbase.drive.resource.insight;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 주제 태그 — 0~{@link DocumentLabels#MAX_TAGS}개. 값을 바꾸는 규칙은 {@link DocumentType} 과 같다(메시지 documentLabel.tag.*) */
@Getter
@RequiredArgsConstructor
public enum DocumentTag {
    FINANCE("accounting, tax, budget, investment (재무, 회계)"),
    SALES("sales, customers, deals (영업)"),
    MARKETING("marketing, advertising, brand, PR (마케팅, 홍보)"),
    HR("people, payroll, attendance, evaluation (인사)"),
    RECRUITING("hiring, candidates (채용)"),
    LEGAL("law, compliance, disputes, intellectual property (법무)"),
    PROCUREMENT("purchasing, vendors, supply (구매, 조달)"),
    PRODUCT("product planning, features, launches (제품, 서비스)"),
    DEVELOPMENT("software development, engineering (개발)"),
    IT_OPERATIONS("infrastructure, servers, IT support (IT 운영)"),
    SECURITY("information security, privacy (보안, 개인정보)"),
    DESIGN("visual, UX or industrial design (디자인)"),
    RESEARCH("research, experiments, market or academic studies (연구, 조사)"),
    STRATEGY("business strategy, management goals (경영, 전략)"),
    CUSTOMER_SUPPORT("customer inquiries, service, complaints (고객 지원)"),
    EDUCATION("training, courses, onboarding (교육)"),
    MANUFACTURING("production, quality, logistics (생산, 품질, 물류)"),
    GENERAL_AFFAIRS("office, facilities, events, travel (총무, 시설, 행사, 출장)");

    /** 모델에게 주는 설명 */
    private final String hint;
}
