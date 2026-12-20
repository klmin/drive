#!/usr/bin/env bash
# PostToolUse(Edit|Write): API 컨트롤러·요청·응답 DTO 를 고치면 OpenAPI 재내보내기와 프론트 API 타입 재생성을 AI 에게 알린다.
# 막지 않는다(파일은 이미 써졌다). exit 2 의 stderr 가 AI 에게 전달된다.
# 매번 알린다 — 이미 알렸는지로 판단하면 두 번째 변경을 놓친다(remind-jooq.sh 와 같은 이유).
# 한계: OpenAPI 는 패키지가 아니라 URL 경로(/api/v1, 공개 v1)로 문서를 고르므로 정확히 가려낼 수 없다.
#       controller·request·response·dto 폴더 아래와 *Controller.java(폴더 밖 컨트롤러·안에 중첩된 record) 면 모두 알린다
#       — 문서에 안 들어가는 파일도 알릴 수 있다(한 줄이라 무시하면 된다).
#       DTO 가 참조하는 enum 등 그 밖의 파일이 스키마를 바꿔도 알리지 않는다.
#       최종 방어는 OpenApiExportTest(test·CI)다.
set -u
. "$(dirname "$0")/lib.sh"

file=$(tool_input file_path) || exit 0

case "$file" in
  */DriveAPI/src/main/java/com/thinkfree/drive/*Controller.java) ;;
  */DriveAPI/src/main/java/com/thinkfree/drive/*/controller/*.java) ;;
  */DriveAPI/src/main/java/com/thinkfree/drive/*/request/*.java) ;;
  */DriveAPI/src/main/java/com/thinkfree/drive/*/response/*.java) ;;
  */DriveAPI/src/main/java/com/thinkfree/drive/*/dto/*.java) ;;
  *) exit 0 ;;
esac

echo "API 파일(${file##*/})을 고쳤습니다. 요청·응답 형태가 바뀌었다면 'cd DriveAPI && ./gradlew openapiExport' 로 docs/openapi 를 다시 내보내고, 이어서 'cd DriveFront && npm run api:types' 로 프론트 생성 타입도 다시 만들어 같은 커밋에 넣으세요(안 하면 OpenApiExportTest·프론트 drift 검사 실패)." >&2
exit 2
