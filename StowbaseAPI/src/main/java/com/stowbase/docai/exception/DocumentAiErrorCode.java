package com.thinkfree.drive.docai.exception;

import com.thinkfree.drive.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum DocumentAiErrorCode implements ErrorCode {
    DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "DOCUMENT_AI_001", "서버에 AI 서비스가 설정되어 있지 않습니다."),
    TENANT_DISABLED(HttpStatus.FORBIDDEN, "DOCUMENT_AI_002", "이 테넌트는 문서 AI 기능을 사용하지 않습니다."),
    NOT_FILE(HttpStatus.BAD_REQUEST, "DOCUMENT_AI_003", "파일만 요약할 수 있습니다."),
    SUMMARY_FAILED(HttpStatus.BAD_GATEWAY, "DOCUMENT_AI_004", "요약을 만들지 못했습니다. 잠시 후 다시 시도해 주세요."),
    QUESTION_INVALID(HttpStatus.BAD_REQUEST, "DOCUMENT_AI_005", "질문을 1자 이상, 허용 길이 이내로 입력해 주세요."),
    ANSWER_FAILED(HttpStatus.BAD_GATEWAY, "DOCUMENT_AI_006", "답변을 만들지 못했습니다. 잠시 후 다시 시도해 주세요."),
    SCOPE_FORBIDDEN(HttpStatus.FORBIDDEN, "DOCUMENT_AI_007", "질문 범위에 볼 수 없는 파일이나 폴더가 있습니다."),
    SCOPE_TOO_LARGE(HttpStatus.BAD_REQUEST, "DOCUMENT_AI_008", "질문 범위로 고를 수 있는 파일·폴더 수를 넘었습니다."),
    CONVERSATION_NOT_FOUND(HttpStatus.NOT_FOUND, "DOCUMENT_AI_009", "대화를 찾을 수 없습니다."),
    CONVERSATION_FULL(HttpStatus.CONFLICT, "DOCUMENT_AI_010", "대화가 너무 길어졌습니다. 새 대화에서 이어서 물어봐 주세요."),
    ;

    private final HttpStatus status;
    private final String errorCode;
    private final String message;
}
