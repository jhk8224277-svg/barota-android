# 아키텍처

## 전체 흐름
```
안경 마이크 --(Bluetooth SCO)--> 폰 앱
  --STT--> IntentParser --> BusRepository(서울 버스 API)
  --> 응답 문장 생성 --TTS--> 폰 앱 --(Bluetooth SCO/A2DP)--> 안경 스피커
```

폰이 모든 로직(STT/파싱/API호출/TTS)을 처리하고, 안경은 입출력 주변기기 역할만 한다.

## 핵심 인터페이스 (모두 `feature.*` 패키지, Real/Fake 구현 쌍으로 존재)

| 인터페이스 | 역할 | Fake 구현 필요 이유 |
|---|---|---|
| `WearablesGateway` | 안경 연결/세션/오디오 라우팅 상태 관리 | 실기기 없이 UI·상태머신 개발 |
| `SpeechRecognizerGateway` | 오디오 스트림 -> 텍스트(STT) | STT API 키 없이 파이프라인 검증 |
| `BusRepository` | 정류소 검색, 노선 매칭, 도착정보 조회 | 서울 API 키 발급 전 개발 진행 |
| `IntentParser` | 발화 텍스트 -> 구조화된 Intent(JSON) | LLM API 키 없이/장애 시 개발·테스트 |
| `SpeechOutput` | 텍스트 -> TTS 음성 출력 | 안경 스피커 없이도(폰 스피커로) 테스트 |
| `AssistantOrchestrator` | 위 인터페이스들을 조합하는 상태 머신 | 전체 플로우를 Fake 조합으로 먼저 검증 |

## 상태 머신 (AssistantOrchestrator)
```
IDLE -> LISTENING -> TRANSCRIBING -> UNDERSTANDING -> FETCHING -> SPEAKING -> IDLE
```
각 상태 전이마다 실패 처리(오류 메시지 + IDLE 복귀)를 명시적으로 둔다.

## 개발 순서와의 관계
`docs/DEVELOPMENT_PLAN.md`의 3단계(DAT 스파이크)는 `WearablesGateway`의 Real 구현을,
4단계는 `BusRepository`의 Real 구현을, 5단계는 `IntentParser`를, 6~7단계는
`AssistantOrchestrator`가 이들을 조합하는 것을 각각 검증한다.
