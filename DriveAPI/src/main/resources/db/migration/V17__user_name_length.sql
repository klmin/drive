-- tb_user.user_name 20자 → 50자 — 외국인 이름·"이름(부서)" 형식이 20자를 넘는다.
--   varchar 길이를 늘리는 것은 카탈로그만 바꿔 테이블·인덱스를 다시 쓰지 않는다(잠금은 순간).
--   주의: 구버전 인스턴스가 떠 있는 채로 적용하면 그 연결들이 사용자 이름 조회에서 한 번씩
--   "cached plan must not change result type" 로 실패할 수 있다 — 한산한 시간에 배포한다.
ALTER TABLE tb_user ALTER COLUMN user_name TYPE varchar(50);
