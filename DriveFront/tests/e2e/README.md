# E2E 테스트

실제 백엔드(jar)·PostgreSQL·RustFS·Redis 앞에 설치본 nginx 설정(`DriveInstaller/thinkfree/TFD/template/nginx`)을 두고, 화면 빌드 결과를 Playwright 로 확인한다.
화면 폴더만 바꿔 같은 테스트를 돌릴 수 있어 빌드 도구를 바꿀 때 전후 비교에 쓴다.

```bash
(cd ../DriveAPI && ./gradlew bootJar -Pfrontend.skip=true)
npm run build
bash tests/e2e/stack.sh up        # E2E 전용 DB(drive_e2e)를 새로 만들고 http://localhost:18080 에 띄운다
bash tests/e2e/stack.sh sso       # 선택: 키클록을 띄운다 — 꺼져 있으면 keycloak.spec.ts 만 건너뛴다
npm run e2e                       # 하나만: npm run e2e -- share.spec.ts
bash tests/e2e/stack.sh web dist  # 화면만 다른 폴더로 바꿔 다시 띄운다
bash tests/e2e/stack.sh down
```

- PATH 의 `java` 가 25 가 아니면 `E2E_JAVA` 로 지정한다. 브라우저가 없으면 `npx playwright install chromium`
- 계정·비밀번호는 `support/accounts.ts`(로컬 E2E DB 전용). `setup.ts` 가 테넌트 `acme`(PATH `/t/acme`)와 사용자를 만들고 화면으로 로그인해 쿠키를 저장한다
- 운영 빌드는 `console.*` 를 지운다(`vite.config.mts` 의 `dropConsole`) — 콘솔 오류까지 보려면 그 설정을 잠시 끄고 빌드한다
- 모든 테스트가 끝날 때 처리되지 않은 예외·콘솔 오류·404·5xx 가 없었는지도 본다(`support/app.ts` 의 `problems`)
- `keycloak.spec.ts` 는 로컬 compose 의 키클록(sso 프로필, 8180)에 realm 을 새로 만들어 쓰고 지운다 — 개발용 realm 은 건드리지 않는다. 내리기: `docker compose -f ../DriveAPI/docker-compose.local.yml --profile sso stop keycloak`
- 업로드한 파일은 `openWorkspace` 로 만든 폴더에 둔다 — 목록이 가상 스크롤이라 파일이 많으면 행이 그려지지 않는다

확인하지 않는 것: 고객사 IdP·JWT 포털 고유의 동작(취소·오류 같은 흐름은 `support/idp.ts` 의 가짜 IdP, 실제 IdP 는 키클록으로 확인), 웹오피스·인텔릭트 편집, developers iframe(API Key), 메일(SMTP), 라이선스 등록, AI·악성코드·감사 로그 연동, SUBDOMAIN 테넌트 모드, 요청 수 제한(스택에서 끔).
