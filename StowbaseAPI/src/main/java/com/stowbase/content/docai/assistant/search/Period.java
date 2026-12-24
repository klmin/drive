package com.stowbase.content.docai.assistant.search;

/**
 * 말로 한 기간 — LLM 은 이 값만 고르고, 날짜는 서버가 계산한다({@link CriteriaResolver}). 같은 말이면 같은 날짜.
 */
public enum Period {
    TODAY,
    YESTERDAY,
    /** 이번 주 월요일부터 */
    THIS_WEEK,
    LAST_WEEK,
    THIS_MONTH,
    LAST_MONTH,
    THIS_YEAR,
    LAST_YEAR,
    /** 오늘 포함 최근 N일 */
    LAST_N_DAYS,
    /** 날짜를 그대로 받는다("3월", "작년 10월") */
    RANGE
}
