---
name: add-message
description: 화면 문구, 오류 메시지, 메일 문구 등 다국어(ko·en·es) 메시지를 추가하거나 바꿀 때 사용.
---

# 다국어 메시지 추가

지원 언어는 **ko, en, es 세 개**다. 한 언어만 넣지 않는다.

- 백엔드: `StowbaseAPI/src/main/resources/messages/messages_{ko,en,es}.properties`
  - 메일: `email_{ko,en,es}.properties`, 템플릿은 `StowbaseAPI/src/main/resources/email-templates/*_{ko,en,es}.html`
  - **기존 파일은 한글을 `\uXXXX` 로 이스케이프해 두었다.** 같은 방식으로 맞춘다(파일 안에 날 한글과 이스케이프를 섞지 않는다).
- 프론트: `StowbaseFront/messages/{ko,en,es}.json` — 세 파일의 키 구조를 같게 유지한다.
- 키 이름은 기존 규칙(`도메인.기능.항목`)을 따른다.
- 번역이 확실하지 않으면 PR 설명에 "번역 확인 필요" 를 적는다.
