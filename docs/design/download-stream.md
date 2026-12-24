# 단일 파일 다운로드 스트림 구조

단일 파일 다운로드(파일·토큰·열기·미리보기, 버전, 프로필 이미지)는 S3 GetObject 를 **본문을 보내는 스레드에서만** 연다.
요청 스레드는 판단(권한·악성코드·감사)만 하고, 바이트 이동과 그에 딸린 자원은 다운로드 스트림 풀 스레드가 처음부터 끝까지 맡는다.

> 다른 세션의 작업 지시서(다운로드 스트림 구조 변경 · 관측 정리)를 코드·실측으로 검토해 고친 결과다. 지시서와 달라진 곳은 §5 에 모았다.

## 0. 결정 사항

| 항목 | 결정 | 이유 |
|---|---|---|
| S3 를 여는 곳 | 다운로드 스트림 풀 스레드(`StreamingDownloads`) | 풀이 차서 거절된 요청은 S3 를 열기 전이라 정리할 것이 없다. 동시 GetObject 수 ≤ 풀 최대 스레드 수 |
| 동시 수 제한 | 풀 크기 하나로 한다(`stowbase.download.stream.max-threads`, 대기열 0). 세마포어(`DownloadStreamSlots`)·미리 연 스트림 기록(`PendingDownloadStreams`)은 없앤다 | 자리를 얻고 돌려주는 곳이 요청 스레드와 풀 스레드로 흩어져 있어 누수 구간이 생겼다(§1 A) |
| Content-Type·Content-Length | 풀 스레드가 연 GetObject 응답 헤더로, 첫 바이트를 쓰기 전에 정한다 | S3 호출 1번. 실제로 보낼 그 객체의 값이다. HEAD 를 따로 부르지 않고, DB 값(nullable, 쓰는 경로 여러 곳)에 기대지 않는다 |
| 첫 바이트 전 실패(객체 없음·악성코드 안전망 등) | 다운로드 헤더를 지우고 예외 → 예외 처리기가 평소처럼 오류 JSON | 응답은 첫 바이트를 쓰기 전까지 커밋되지 않는다 |
| 전송 중 실패(클라이언트 끊김 등) | **abort 한 뒤 close** | Apache 클라이언트의 close 는 연결을 재사용하려고 남은 본문을 끝까지 읽는다(§1 B, 실측) |
| 저장된 Content-Type 이 깨진 경우 | `application/octet-stream` 으로 보낸다 | 전에는 500 + 슬롯·연결 누수였다 |
| 감사 로그 | 요청 스레드, "다운로드 허가" 의미 그대로 | 완료 후 기록은 중간 끊김·서버 다운 때 사라진다 |
| 업로드 필터 세마포어(`UploadConcurrencyLimitFilter`) | 그대로 | `doFilter` 끝 = 본문 읽기 끝이라 try/finally 가 정확하다 |

## 1. 바꾸기 전 문제

| # | 문제 | 확인 |
|---|---|---|
| A | 요청 스레드에서 자리(`DownloadStreamSlots`)를 잡고 GetObject 를 연 뒤 풀에 넘기기 전에 `TaskRejectedException` 이 아닌 예외가 나면 자리와 S3 연결을 아무도 돌려주지 않는다. 예: 저장된 Content-Type 이 깨져 컨버터의 `MediaType.parseMediaType` 이 실패 | 코드 확인. 정리 코드는 503 처리기에만 있었다. 사용자가 타입을 직접 정할 수 없어(서버가 파일 이름으로 정함) 흔한 경로는 아니다 |
| B | 전송 중 끊기면 `close()` 만 불러 남은 본문을 S3 에서 끝까지 읽는다 | **실측**(`S3ResponseStreamDrainTest`, 운영과 같은 Apache 클라이언트 설정): 64MB 중 1MB 만 읽고 close → 서버가 64MB 를 다 보냄. abort 후 close → 바로 끊김. close 후 abort(try-with-resources 의 catch 에서 abort) → 64MB 다 보냄 |
| C | 자원 소유권이 요청 스레드 → 풀 스레드로 넘어가며 얻고 돌려주는 곳이 흩어졌다 | 구조 문제. A 의 근본 원인 |

배경: 처음에는 요청 스레드에서 GetObject 를 열고 풀에 넘겼다. SDK 는 응답 헤더를 받으면 돌아오고 본문은 소켓에 남은 채 **연결을 잡고 있어서**, 풀이 차서 거절될 요청도 S3 연결을 하나씩 잡았다(2026-12-10 동시 200명: S3 사용 중 연결 최대 199). 그래서 자리를 먼저 잡는 세마포어를 넣었고(#138), 그 세마포어가 A 의 누수 구간을 만들었다.

## 2. 구조

```
요청 스레드 (판단)                                   다운로드 스트림 풀 스레드 (바이트 이동)
FileDownloadUseCase / VersionDownloadUseCase /
DefaultUserService.downloadProfileImage
  findDetail(권한·존재) → MalwareGuard → 감사 기록
  return FileStreamInfo(fileName, opener)           ← opener 는 저장 key 만 캡처
컨버터·컨트롤러
  StreamingDownloads.of(fileName, opener, response)
  = 200 + Content-Disposition 만                     
                     ── submit ──▶ (차면 TaskRejectedException → 503, S3 안 엶)
                                                    Spring: 헤더를 응답에 씀(커밋 아님)
                                                    opener.open()  = S3 GetObject(+ 악성코드 안전망 AOP)
                                                      실패 → 다운로드 헤더 지우고 예외 → 오류 JSON
                                                    setContentType / setContentLengthLong (GetObject 응답값)
                                                    transferTo(out)
                                                      실패 → abort → close (drain 없음)
                                                    close
```

- 공통 코드: `common/file/download/StreamingDownloads`(응답 조립·전송·헤더 정리), `common/file/model/FileOpener`(아직 열지 않은 본문).
- **전제**: 풀 대기열 0 유지, 단일 파일 다운로드의 GetObject 는 `StreamingDownloads` 를 거쳐 풀 스레드에서만 연다. 요청 스레드에서 S3 를 새로 열면 상한이 깨진다.
- 폴더·여러 파일 zip(`ResourceUtil.createZipStream`)은 원래 본문 스레드 안에서 파일을 하나씩 연다 — 바꾸지 않았다.
- 비즈니스 판단은 람다 안으로 넣지 않는다 — 풀 스레드에는 SecurityContext·Locale 같은 ThreadLocal 이 없고, 대역폭 기준으로 잡은 풀 자리를 DB 작업이 차지한다. 예외는 악성코드 안전망(`MalwareStorageGuard`, `getFileData` AOP)뿐인데 저장 key 하나로 조회하는 짧은 쿼리라 zip 과 같은 조건이다.
- Spring 7.1 `StreamingResponseBodyReturnValueHandler` 는 ResponseEntity 헤더를 서블릿 응답에 쓰는 일(`getBody()`)도 풀 작업 안에서 `writeTo` 직전에 한다. 그래서 람다에서 정한 헤더가 덮이지 않고, 첫 바이트 전에는 응답을 비우고 오류 JSON 을 쓸 수 있다.

## 3. 남는 트레이드오프 (수용)

| 항목 | 대응 |
|---|---|
| 전송 중 S3 오류·클라이언트 끊김 | abort 해 연결을 끊고 풀 스레드를 반납한다. 응답 버퍼(Tomcat 기본 8KB)가 아직 안 나갔으면(작은 파일, 첫 read 실패) 파일 헤더와 부분 본문을 비우고 오류 JSON 을 쓴다. 이미 커밋됐으면 연결만 끊긴다. 로그 `[StreamingDownloads] transfer failed` |
| 객체 없음·안전망 AOP 차단이 감사에 `SUCCESS` 로 남는다 | 전에는 `@AuditLog` 유스케이스 안에서 S3 를 열어 이런 실패가 `FAILURE` 로 남았다. 이제 감사는 "허가" 시점이고 S3 는 그 뒤 풀 스레드에서 연다. 감사 컨텍스트가 ThreadLocal 이라 풀 스레드에서는 보정할 수 없다. 실패는 오류 로그로 남는다. 요건이 "실제 전달 성공"이면 따로 이벤트를 둬야 한다 |
| 첫 바이트 전 실패 때 응답 reset 이 요청 스레드 필터의 헤더 쓰기와 겹칠 수 있다 | 비동기 시작 뒤 요청 스레드가 필터 체인을 되감으며 보안 헤더를 쓰는 중에 풀 스레드가 reset 하면, 오류 응답에서 그 헤더가 빠질 수 있다. 오류 응답에만 해당하고, 성공 경로의 헤더 쓰기는 Spring 7.1 에서 원래 풀 스레드에서 한다. 실제 Tomcat 확인은 Docker 가 있는 환경에서 한다 |
| 풀 거절이어도 DB 조회·악성코드 확인·감사 기록은 이미 했다 | 가벼운 비용. 503 도 "허가"로 남는 것은 전과 같다 |
| 첫 바이트 전 실패도 풀 스레드를 잠깐 쓴다 | 객체 없음 등은 드물고 S3 왕복 한 번이다 |

## 4. 검증

| | 내용 | 결과 |
|---|---|---|
| R1 | Content-Type 이 깨진 파일 → 누수 | 구조상 사라짐: 열기 전에 실패할 단계가 없고, 깨진 타입은 octet-stream(`StreamingDownloadsTest#invalidStoredContentTypeFallsBackToOctetStream`) |
| R2 | 풀이 차면 S3 를 먼저 여는지 | 응답을 만들 때 열지 않음(`StreamingDownloadsTest#buildingResponseDoesNotOpen`), 유스케이스가 스토리지를 부르지 않음(`FileDownloadUseCaseAuditTest#download_opensStorageOnlyThroughOpener`, `DefaultUserServiceProfileImageTest#download_opensStorageOnlyThroughOpener`) |
| R3 | 끊김 시 drain | 실측 재현·수정 확인(§1 B, `StreamingDownloadsTest#transferFailureAbortsBeforeClose`) |
| G1 | 헤더 — 타입·길이·Content-Disposition(한글 파일명) | `StreamingDownloadsTest#sendsWithOpenedHeaders`, 기존 컨트롤러 테스트 |
| G3 | 503 — 다운로드 헤더 제거·본문 형식 | `ApiGlobalExceptionHandlerTaskRejectedTest` |
| N1 | 객체 없음 → 404 JSON, Content-Disposition 없음 | `StreamingDownloadsTest#openFailureWritesErrorJson` |
| 부하 | 동시 200명(`observability/k6/PERF-TEST-RUNBOOK.md`): S3 사용 중 연결 ≤ 100, 끝난 뒤 0. 거절 수·처리량이 #138 측정(k6 README "자리 먼저 잡기 전후")과 비슷한지 | **사람이 실행** |

## 5. 지시서와 달라진 곳

| 지시서 | 바꾼 것 | 이유 |
|---|---|---|
| 요청 스레드에서 HEAD 로 크기·타입을 받고 풀 스레드에서 GET (S3 2번) | HEAD 없음. GET 응답 헤더로 풀 스레드에서 정한다(S3 1번) | 헤더는 첫 바이트 전까지 바꿀 수 있다. HEAD 와 GET 사이 객체가 바뀔 여지도 없다. HEAD 404 를 tail 샘플링이 오류로 남기는지 볼 필요도 없어진다 |
| `try (in) { transferTo } catch { abort }` | `try { transferTo } catch { abort; throw } finally { close }` | try-with-resources 는 catch 보다 close 가 먼저라 abort 할 때는 이미 다 읽은 뒤다(실측 `abortAfterCloseIsTooLate`) |
| 헤더 전송 후라 오류 JSON 불가 | 첫 바이트 전 실패는 다운로드 헤더를 지우고 오류 JSON | 커밋은 첫 바이트를 쓸 때다. 지우지 않으면 오류가 파일 이름으로 저장되거나 Content-Length 가 어긋난다 |
| 감사 로그를 HEAD 뒤로 옮길지 검토 | 요청 스레드, 지금 위치 유지 | HEAD 가 없다. 요건(파일 없음도 접근 시도로 남길지)이 정해지기 전까지 그대로 |
| (PR 2) `ContextPropagatingTaskDecorator` 삭제 | **유지**, 주석만 고친다 | 지우는 이득이 없고, 나중에 Micrometer Tracing 브리지나 ThreadLocalAccessor 를 붙이면 그대로 안전망이 된다 |

## 6. 다음 (PR 2 — 관측 정리, 동작 변화 없음)

- `S3ObservationInterceptor`·`S3ClientConfig`·`RestClientFactory`·`OfficeTicketClient` 주석을 실제 역할(트레이스·traceparent 는 OTel agent, Micrometer 는 메트릭)에 맞춘다. 설정 키 `stowbase.observability.s3-tracing.enabled` 는 이름 유지.
- `ContextPropagatingTaskDecorator` 4곳은 유지하고 "trace·MDC 를 넘긴다" 주석만 지금 사실(trace·로그 traceId 는 agent 가 넘기고, 데코레이터는 Micrometer 현재 관측만 넘긴다 — 브리지가 없어 메트릭 부모로만 쓰인다)로 고친다.
- `AuditLogQueryUseCase#exportSlots`: 옮기지 않는다. 내보내기는 요청 스레드에서 동기로 쓰므로 acquire 와 `writeTo` 사이에 새는 구간이 거의 없다. 람다 안으로 옮기면 응답 헤더(Content-Disposition·text/csv)를 단 뒤에 429 를 던지게 되어 더 나쁘다.
- 사람 확인: 배포 뒤 Tempo 에서 풀 스레드의 S3 GET 이 요청 trace 에 붙는지, 운영 매니페스트에 `OTEL_METRICS_EXPORTER=none`·`OTEL_LOGS_EXPORTER=none`·trace id 로그 키 설정이 있는지.
