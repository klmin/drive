# 모듈 경계 — 남은 일

모듈 구조와 규칙은 `AGENTS.md` "백엔드 패키지 구조". 역방향 참조는 모두 없앴고 `ModularityTest` 가 새로 생기지 않게 막는다.

- [x] platform → identity·drive·content: 설정 화면을 규칙을 수행하는 모듈로 나눈다(일반·오피스·MFA·접근 제한 → identity, 스토리지·파일 크기 제한·공유 여부 → drive, 로그인 뒤 화면 설정 → content). 라이선스 좌석 수는 platform 에 인터페이스를 두고 identity 가 구현한다 (#276, #277)
- [x] identity → drive: 사용자 등록·수정 때의 용량 확인, 프로필 이미지 저장, 테넌트 생성 때의 공유 기본값. identity 에 인터페이스를 두고 drive 가 구현한다 (#272, #273)
- [x] drive → content: 악성코드·민감정보 차단은 drive 에 인터페이스를 두고 content 가 구현한다. 요약·유사 문서·분류 표시는 화면 응답을 content 로 옮기거나 조회 인터페이스로 받는다 (#274, #275)
- [x] notification → drive: 알림 응답·메일의 `ResourceType`, 공유 대상 변경 이벤트 (#271)
- [x] 다른 모듈의 테이블을 직접 읽는 jOOQ 조회. import 검사로는 잡히지 않아 테이블마다 소유 모듈을 정하고 `TableOwnershipTest` 로 거꾸로 읽기와 남의 테이블 쓰기를 막는다 (#278)
- [ ] 다른 모듈의 Repository·Entity 직접 참조를 공개 서비스로 바꾼 뒤 모듈을 `CLOSED` 로 전환
- [ ] `@ApplicationModuleTest` 로 모듈 하나만 띄우는 테스트
- [x] Kafka 이벤트 형식 계약 테스트. 보내는 쪽과 받는 쪽이 같은 계약 파일(`src/test/resources/contracts/outbox`)을 지키는지 `OutboxContractTest` 가 검사한다 (#279)
