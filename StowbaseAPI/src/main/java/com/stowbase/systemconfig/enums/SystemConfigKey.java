package com.thinkfree.drive.systemconfig.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Getter
public enum SystemConfigKey {
    OFFICE_HTTP_STORAGE_ADAPTER_NAME("office_http_storage_adapter_name"),
    OFFICE_SERVICE_MANAGED("office_service_managed"),
    OFFICE_DOMAIN("office_domain"),
    OFFICE_CONNECTION_TYPE("office_connection_type"),
    OFFICE_AUTH_MODE("office_auth_mode"),
    // Historical DB key only; Forward adapter configuration is no longer used.
    OFFICE_ADAPTER_NAME("office_adapter_name"),
    OFFICE_TICKET_SERVICE_TOKEN("office_ticket_service_token"),
    OFFICE_HTTP_STORAGE_REQUEST_JWT_SECRET("office_http_storage_request_jwt_secret"),
    INTELLECT_STATUS("intellect_status"),
    MAX_FILE_UPLOAD_SIZE("max_file_upload_size"),
    MFA_STATUS("mfa_status"),
    ACCESS_RESTRICTION_STATUS("access_restriction_status"),
    SHARE_STATUS("share_status"),
    LICENSE_DEVICE_ID("license_device_id"),
    TENANT_TOTAL_QUOTA_BYTE("tenant_total_quota_byte"),
    // 문서 AI(요약·Q&A·본문 검색) 테넌트 opt-in — 본문이 외부 API 로 나가므로 행이 없으면 꺼짐
    DOCUMENT_AI_STATUS("document_ai_status"),
    // 악성코드 검사 — 행이 없으면 켜짐(보안 기능 기본 on, 관리자가 끌 수 있다)
    MALWARE_SCAN_STATUS("malware_scan_status"),
    // 검사가 끝나지 않은 파일(검사 전·건너뜀·실패)도 내려받기를 막는다 — 행이 없으면 꺼짐
    MALWARE_BLOCK_UNSCANNED("malware_block_unscanned"),
    // 민감정보 탐지 — 켜면 모든 파일을 추출(Tika)하는 비용이 생겨 행이 없으면 꺼짐. 임베딩(외부 API)과는 무관
    PII_SCAN_STATUS("pii_scan_status"),
    // 고위험 민감정보 파일을 회사 밖으로 공유할 때 — OFF / WARN(기본, 행이 없을 때) / BLOCK
    PII_SHARE_POLICY("pii_share_policy")
    ;

    public final String dbKey;

    private static final Map<String, SystemConfigKey> DB_KEY_MAP = Arrays.stream(values()).collect(Collectors.toMap(SystemConfigKey::getDbKey, Function.identity()));

    public static SystemConfigKey fromDbKey(String dbKey) {
        return StringUtils.hasText(dbKey) ? DB_KEY_MAP.get(dbKey) : null;
    }

    public boolean isUserVisible() {
        return switch (this) {
            case INTELLECT_STATUS, SHARE_STATUS -> true;
            default -> false;
        };
    }

    public static List<SystemConfigKey> getUserVisibleKeys() {
        return Arrays.stream(values())
                     .filter(SystemConfigKey::isUserVisible)
                     .toList();
    }
}
