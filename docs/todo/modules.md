# 모듈 경계 — 남은 일

모듈 구조와 규칙은 `AGENTS.md` "백엔드 패키지 구조". 지금 끊지 못한 참조는 `StowbaseAPI/src/test/resources/modulith/known-violations.txt` 에 있고 `ModularityTest` 가 늘어나지 않게 막는다.

- [ ] platform → identity·drive·content: `platform.adapter.in.web` 의 설정 화면(`AdminSystemConfigUseCase`·`ConfigUseCase`)이 여러 모듈의 설정을 한 번에 다룬다. 설정 키를 규칙을 수행하는 모듈로 나눈 뒤(MFA·접근 제한 → identity, 용량·공유·업로드·오피스 → drive, AI·개인정보·악성코드 → content) 화면도 나눈다
- [x] identity → drive: 사용자 등록·수정 때의 용량 확인, 프로필 이미지 저장, 테넌트 생성 때의 공유 기본값. identity 에 인터페이스를 두고 drive 가 구현한다 (#272, #273)
- [x] drive → content: 악성코드·민감정보 차단은 drive 에 인터페이스를 두고 content 가 구현한다. 요약·유사 문서·분류 표시는 화면 응답을 content 로 옮기거나 조회 인터페이스로 받는다 (#274, #275)
- [x] notification → drive: 알림 응답·메일의 `ResourceType`, 공유 대상 변경 이벤트 (#271)
- [ ] 다른 모듈의 테이블을 직접 읽는 jOOQ 조회. import 검사로는 잡히지 않는다(테이블마다 소유 모듈을 정하고 검사 추가)
- [ ] 다른 모듈의 Repository·Entity 직접 참조를 공개 서비스로 바꾼 뒤 모듈을 `CLOSED` 로 전환
- [ ] `@ApplicationModuleTest` 로 모듈 하나만 띄우는 테스트, Kafka 이벤트 형식 계약 테스트
