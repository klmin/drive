package com.thinkfree.drive.auditlog.store;

import com.thinkfree.drive.auditlog.payload.AuditLogPayload;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** tb_audit_log 에 쓰기 — 진행 중인 트랜잭션에 참여한다 */
@Component
@RequiredArgsConstructor
public class AuditLogStore {

    private final AuditLogRepository repository;
    private final AuditLogRecordMapper recordMapper;

    public void save(List<AuditLogPayload> payloads) {
        repository.insertAll(payloads.stream().map(recordMapper::toRecord).toList());
    }

    /** 접속 기록(로그인·로그아웃·비밀번호 변경)만 — 감사 로그를 Governance 로 보내는 설치에서도 접속 기록 화면은 우리 DB 를 읽는다 */
    public void saveAccountLogs(List<AuditLogPayload> payloads) {
        repository.insertAll(payloads.stream()
                .filter(payload -> Objects.nonNull(AuditLogRecordMapper.accountOf(payload)))
                .map(recordMapper::toRecord)
                .toList());
    }
}
