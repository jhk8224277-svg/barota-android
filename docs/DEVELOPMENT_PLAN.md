# 개발 계획 (10단계)

원칙: 한 번에 한 단계만 구현하고, 완료 조건을 충족한 뒤 승인받고 다음 단계로 진행한다.
단일 `:app` 모듈 + 패키지 분리 구조를 사용한다 (`docs/ARCHITECTURE.md` 참고).

## 0. 개발 준비·승인 신청 (개발과 동시 진행)
- [ ] 서울 버스 API 키 신청 (사용자가 직접, 브라우저로 안내)
- [ ] Meta Wearables Developer Center 조직·앱 생성 (사용자가 직접, 필요 시점에)
- [ ] GitHub PAT(read:packages) 준비 (DAT SDK 실제로 쓸 때만)
- [ ] Android 실기기, Ray-Ban Meta, Meta AI 앱 페어링 확인
- [ ] Android Studio/JDK/SDK 설치 확인
완료 조건: Android 실기기에서 빈 앱 실행, Meta AI 앱에서 안경 페어링 완료

## 1. Claude Code 작업 환경 구성 — 완료
CLAUDE.md, docs/ARCHITECTURE.md, docs/DAT_LIMITATIONS.md, docs/DEMO_SCENARIO.md, docs/DEVELOPMENT_PLAN.md

## 2. 기본 앱 골격 제작
`core.model`, `feature.wearables`, `feature.voice`, `feature.bus`, `feature.assistant`, `ui` 패키지 생성.
핵심 인터페이스 + Fake 구현: WearablesGateway, SpeechRecognizerGateway, BusRepository, IntentParser, SpeechOutput, AssistantOrchestrator.
완료 조건: API 키 없이 빌드 성공 / Fake 데이터로 앱 실행 / 테스트 통과 / 화면에서 연결·대화 상태 확인 가능

## 3. 표준 Bluetooth 오디오 스파이크 (DAT_LIMITATIONS.md 기준으로 DAT보다 먼저 시도)
검증 항목: 안경 검색·연결, 오디오 세션 시작/종료, 연결 상태 표시, 마이크 녹음 가능 여부,
TTS 안경 스피커 출력 가능 여부, 백그라운드 동작 범위, 연결 해제·재연결 처리.
표준 BT로 막히면 DAT SDK 등록 경로로 전환.
완료 조건: "테스트 문장을 말하면 앱이 오디오를 받고, 고정된 답변을 안경에서 재생한다."

## 4. 서울 버스 API 모듈 개발
정류소 검색 -> 후보 정규화 -> 노선 매칭 -> 방향 판별 -> 도착정보 조회 -> 문장 생성.
예외: 동명 정류소 다수, 노선 미경유, 방향 불명, 도착정보 없음, API 오류/타임아웃, 일일 한도 초과.
완료 조건: "성북구청 정류장, 142번, 강남 방향" -> "142번 버스가 약 4분 후 도착합니다." (안경 없이 단위 테스트로 검증)

## 5. 음성 입력과 의도 분석
1차 지원 문장 3개로 제한, LLM 출력은 JSON Schema로 제한, 누락 정보는 재질문.
완료 조건: 대표 문장 테스트 통과 / 잘못된 JSON·누락 슬롯 처리 / 방향 모호 시 재질문 생성

## 6. 휴대폰 기반 수직 통합
폰 마이크 -> STT -> 의도분석 -> 버스API -> 응답생성 -> 폰 TTS. 상태머신: IDLE -> LISTENING -> TRANSCRIBING -> UNDERSTANDING -> FETCHING -> SPEAKING -> IDLE.
완료 조건: 휴대폰만으로 대표 시나리오 완주 / 단계별 오류 메시지 / 중복 요청 방지

## 7. 안경 기반 수직 통합
6단계 파이프라인의 입출력만 안경으로 교체 (로직은 계속 폰에서 실행).
완료 조건: 안경 연결 상태 확인 / 대표 질문 1개 완주 / 연결 끊기면 폰 입출력 전환 / 세션 중복·오디오 충돌 없음

## 8. UX와 예외 처리
트리거 우선순위: 폰 "듣기" 버튼 > 알림 빠른 실행 > 안경 이벤트(지원 확인 시) > 핫워드(후순위).
필수 음성 피드백 5종, 디버그 화면 유지.

## 9. 테스트·안정화
단위/API/통합/실기기/현장/장시간 테스트. 앱 재실행, 화면 잠금, BT 재연결, Meta AI 앱과 오디오 충돌,
전화 수신 중 동작, 네트워크 단절, 안경 배터리 부족 확인.

## 10. 데모 준비
`docs/DEMO_SCENARIO.md` 참고.
