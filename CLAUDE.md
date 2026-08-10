# 바로타 (Barota) - 개발 원칙

Ray-Ban Meta(디스플레이 없음) + 서울 버스 실시간 도착정보를 음성으로 연결하는 핸즈프리 비서 앱.
국민대 창업 아이디어 해커톤(2026.8.14 IR) 제출용 MVP.

## 기술 스택
- Kotlin + Jetpack Compose
- 단일 `:app` 모듈, 기능별 패키지 분리 (Gradle 멀티모듈 아님 — 6일 일정에 빌드 오버헤드를 줄이기 위한 의도적 선택)
- minSdk 31 (Bluetooth SCO 라우팅 요구사항)

## 패키지 구조
```
com.barota.app
  core.model       // 데이터 클래스 (BusStop, Arrival, Intent 등)
  feature.wearables // WearablesGateway 인터페이스 + Real/Fake 구현
  feature.voice     // SpeechRecognizerGateway, SpeechOutput 인터페이스 + 구현
  feature.bus       // BusRepository 인터페이스 + 구현, 서울 API 클라이언트
  feature.assistant // IntentParser, AssistantOrchestrator (상태 머신)
  ui                // Compose 화면 (디버그 화면 포함)
```

## 규칙
1. **API 키를 저장소에 커밋하지 않는다.** `local.properties` 또는 환경변수로만 주입하고 `BuildConfig`로 노출.
2. **DAT 기능과 일반 Android 기능을 분리한다.** 표준 Bluetooth 오디오(SCO)로 되는 것과 DAT SDK 전용 기능(카메라, 안경 탭 제스처)을 섞지 않는다 — 상세는 `docs/DAT_LIMITATIONS.md` 참고.
3. **모든 외부 의존 인터페이스는 Fake 구현을 함께 둔다.** 실기기·API키·안경 없이도 앱이 빌드·실행되어야 한다.
4. **각 작업 완료 후 반드시 build, test, lint를 실행하고 결과를 보고한다.**
5. **한 번에 한 단계만 구현한다.** `docs/DEVELOPMENT_PLAN.md`의 단계 순서를 따르고, 완료 조건을 충족한 뒤 사용자 승인을 받고 다음 단계로 넘어간다. 임의로 다음 단계를 먼저 진행하지 않는다.
6. **기존 파일을 먼저 조사한 뒤 구현한다.** 이미 있는 인터페이스/클래스를 중복 생성하지 않는다.

## 문서
- `docs/ARCHITECTURE.md` — 전체 아키텍처와 핵심 인터페이스
- `docs/DEVELOPMENT_PLAN.md` — 10단계 개발 계획과 각 단계 완료 조건
- `docs/DAT_LIMITATIONS.md` — DAT SDK vs 표준 Android Bluetooth 기능 경계
- `docs/DEMO_SCENARIO.md` — 8/14 IR 라이브 데모 시나리오
