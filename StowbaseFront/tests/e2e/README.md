# E2E 테스트

실제 백엔드(jar)·PostgreSQL·RustFS·Redis·Kafka 앞에 설치본 nginx 설정(`StowbaseInstaller/compose/stowbase/template/nginx`)을 두고, 화면 빌드 결과를 Playwright 로 확인한다.
화면 폴더만 바꿔 같은 테스트를 돌릴 수 있어 빌드 도구를 바꿀 때 전후 비교에 쓴다.

```bash
(cd ../StowbaseAPI && ./gradlew bootJar)
npm run build
bash tests/e2e/stack.sh up        # E2E 전용 DB(stowbase_e2e)를 새로 만들고 http://localhost:18080 에 띄운다
bash tests/e2e/stack.sh sso       # 선택: 키클록을 띄운다 — 꺼져 있으면 keycloak.spec.ts 만 건너뛴다
bash tests/e2e/stack.sh mail      # 선택: 메일 서버(Mailpit) — 꺼져 있으면 mail.spec.ts 만 건너뛴다
bash tests/e2e/stack.sh office    # 선택: 웹오피스 — 꺼져 있으면 office.spec.ts 만 건너뛴다(이미지 6.5GB, 메모리 약 4GB)
npm run e2e                       # 하나만: npm run e2e -- share.spec.ts
bash tests/e2e/stack.sh web dist  # 화면만 다른 폴더로 바꿔 다시 띄운다
bash tests/e2e/stack.sh down
```

테넌트는 기본값대로 호스트로 가린다(`http://acme.localhost:18080` — `*.localhost` 는 브라우저가 스스로 루프백으로 푼다). 경로로 가리는 모드(`tenant.resolution-mode=PATH`)는 백엔드 설정이 달라 따로 띄운다. 테스트는 같고 테넌트 주소만 `tenantBase` 가 바꾼다.

```bash
export E2E_TENANT_MODE=PATH
bash tests/e2e/stack.sh up
npm run e2e -- auth.spec.ts drive.spec.ts pages.spec.ts settings.spec.ts share.spec.ts
```

- CI 의 `e2e` job 이 웹오피스를 뺀 모든 테스트를 돌린다. 실패하면 `e2e-results` 에 화면 캡처와 백엔드 로그가 남는다
- PATH 의 `java` 가 25 가 아니면 `E2E_JAVA` 로 지정한다. 브라우저가 없으면 `npx playwright install chromium`
- 계정·비밀번호는 `support/accounts.ts`(로컬 E2E DB 전용). `setup.ts` 가 테넌트 `acme`(`acme.localhost`, PATH 모드는 `/t/acme`)와 사용자를 만들고 화면으로 로그인해 쿠키를 저장한다
- 운영 빌드는 `console.*` 를 지운다(`vite.config.mts` 의 `dropConsole`) — 콘솔 오류까지 보려면 그 설정을 잠시 끄고 빌드한다
- 모든 테스트가 끝날 때 처리되지 않은 예외·콘솔 오류·404·5xx 가 없었는지도 본다(`support/app.ts` 의 `problems`)
- `keycloak.spec.ts` 는 로컬 compose 의 키클록(sso 프로필, 8180)에 realm 을 새로 만들어 쓰고 지운다 — 개발용 realm 은 건드리지 않는다. 내리기: `docker compose -f ../StowbaseAPI/docker-compose.local.yml --profile sso stop keycloak`
- `mail.spec.ts` 가 보낸 메일은 http://localhost:18025 에서 볼 수 있다. 실제로 밖으로 나가지 않는다
- `office.spec.ts` 는 씽크프리 오피스 시험판(`thinkfree/office-single-node-trial`)으로 문서를 편집한다. 편집기에 저장 버튼이 없고 탭을 닫으면 몇 초 안에 드라이브에 저장한다(브라우저를 강제로 끝내면 3~4분 뒤). 저장된 내용을 보려면 `unzip` 이 필요하다. 편집기에 "라이선스 제한 초과"가 뜨면 시험판의 동시 접속 한도에 걸린 것이다(닫은 연결도 잠시 남아 짧은 시간에 여러 번 돌리면 걸린다) — 잠시 뒤 다시 돌리거나 `stack.sh office` 로 새로 띄운다. `stack.sh up` 은 DB 를 새로 만들면서 웹오피스를 내리므로 그 뒤에 다시 띄운다
- Docker Hub 요청 제한에 걸리면 이미지를 바꾼다: `E2E_OFFICE_IMAGE=mirror.gcr.io/thinkfree/office-single-node-trial:latest`(메일은 `E2E_MAIL_IMAGE`, Kafka 는 `E2E_KAFKA_IMAGE`)
- 업로드한 파일은 `openWorkspace` 로 만든 폴더에 둔다 — 목록이 가상 스크롤이라 파일이 많으면 행이 그려지지 않는다

확인하지 않는 것: 고객사 IdP·JWT 포털 고유의 동작(취소·오류 같은 흐름은 `support/idp.ts` 의 가짜 IdP, 실제 IdP 는 키클록으로 확인), 웹오피스 동시 편집·미리보기·PDF, 인텔릭트 편집, 메일 서버의 TLS·OAuth 와 CSV 일괄 등록 메일, 라이선스 등록과 라이선스 검사를 켰을 때의 제한(스택에서 끔), AI·악성코드·감사 로그 연동, 요청 수 제한(스택에서 끔).
