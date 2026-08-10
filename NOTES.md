# 바로타 (Barota) - 개발 노트

## 아키텍처
Ray-Ban Meta(디스플레이 없음)는 마이크/스피커만 있는 블루투스 주변기기.
모든 로직은 이 Android 앱(폰)에서 처리한다.

```
안경 마이크 --(BT SCO)--> 폰 앱 --STT--> LLM 파싱(정류소/노선/방향/목적지)
                                    --> 서울 버스 Open API 조회
                                    --> 응답 텍스트 생성 --TTS--> 폰 앱 --(BT SCO/A2DP)--> 안경 스피커
```

## 진행 상황 (DEVELOPMENT_PLAN.md 기준)
- [x] 1단계: CLAUDE.md, docs/ 문서
- [x] 2단계: 인터페이스+Fake 골격 (WearablesGateway, SpeechRecognizerGateway, BusRepository, IntentParser, SpeechOutput, AssistantOrchestrator) — 단위 테스트 전체 통과
- [x] 4단계: SeoulBusApi 확장(정류소/노선/방향/도착정보 교차조회) + RealBusRepository 예외처리 — **단, 실제 키는 발급 직후 전파 지연으로 아직 미검증 (아래 참고)**
- [x] 5단계: RuleBasedIntentParser (지원 문장 3개, LLM 없이 규칙 기반)
- [~] 6단계: 휴대폰 수직 통합 — 텍스트 입력으로 STT 대체한 상태로 MainActivity에서 전체 파이프라인 확인 가능. 실제 Android SpeechRecognizer/TextToSpeech 연동은 미착수
- [ ] 3단계: Bluetooth SCO 오디오 라우팅 스파이크 - **실물 안드로이드 기기 필요, 미착수**
- [ ] 7단계: 안경 기반 수직 통합
- [x] 8단계: 필수 음성 피드백("듣고 있어요." 등), 중복요청 방지(isBusy 가드), 디버그 화면(연결상태/인식문장/파싱결과/로그)
- [ ] 9~10단계: 테스트·안정화, 데모 준비

## 목적지 기반 검색 (추가 완료)
- `LocationProvider`/`FakeLocationProvider` 추가, `SeoulBusApi.searchStationsNearby`(좌표기반 근접정류소) 추가
- `RealBusRepository.findArrivalByDestination`: 현재 위치 근처 정류장 → 그 정류장 경유 노선 중 목적지명이 기점/종점에 포함되는 노선 탐색 → 도착정보. "정류장 이름 자체가 목적지인 경우"(예: "강남역")를 1차로 커버하는 수준 — 진짜 좌표 기반 목적지 라우팅(카카오맵 수준)은 아님
- `getStationByPos`의 tmX/tmY는 api.bus.go.kr 공식 예제상 실제로는 WGS84 경도/위도 값을 그대로 받는 것으로 보임(좌표변환 불필요) — 키 활성화 후 실통신으로 검증 필요

## STT/TTS 실제 연동 (코드만 작성, 실기기 검증 전)
- `AndroidSpeechRecognizerGateway` — 기본 `SpeechRecognizer` 래핑, `ko-KR` 고정
- `AndroidTextToSpeechOutput` — 기본 `TextToSpeech` 래핑, 발화 완료까지 suspend로 대기
- 둘 다 "현재 활성 입출력 장치"를 쓸 뿐 안경으로 라우팅하는 건 3단계(Bluetooth SCO) 몫 — 폰 마이크/스피커로는 지금 바로 테스트 가능
- MainActivity에는 아직 연결 안 함 (텍스트 입력 디버그 화면 유지 중) — 폰 확보되면 Fake 대신 이걸로 교체

## GPS 실연동 (추가 완료)
- `AndroidLocationProvider` — FusedLocationProviderClient 기반, `getCurrentLocation()` 우선 사용
- Play Services Location(21.3.0), DataStore Preferences(1.1.1) 의존성 추가
- 아직 MainActivity에는 안 붙임(Fake 유지) — 런타임 권한 플로우 완성 후 교체 예정

## 혼잡도 반영 (추가 완료)
- `ArrivalInfo` 필드 수정: 기존 `traTime1`은 실제 getArrInfoByRouteAll 스키마에 없는 필드였음(추정 오류) → `exps1`(지수평활 도착예정시간)로 정정
- `full1`(만차), `brdrde_Num1`+`brerde_Div1`(혼잡도 코드) 파싱 추가, `congestionDescription()`으로 "여유/보통/혼잡/만차" 텍스트화
- 도착 응답 문구에 "지금 혼잡해요." 같은 문구 자동 추가

## 런타임 권한 + 즐겨찾기 (추가 완료)
- 앱 시작 시 RECORD_AUDIO/ACCESS_FINE_LOCATION/(API31+)BLUETOOTH_CONNECT 한 번에 요청, 거부된 권한은 화면에 표시
- `FavoritesStore`(DataStore) — 정류장+노선+방향 즐겨찾기 저장/조회, 화면에 칩으로 표시해 탭하면 발화 텍스트 자동 채움
- `FavoriteQuery` 인코딩/디코딩·문장 생성 로직은 순수 함수라 단위테스트로 커버 (5개 테스트 추가, 총 17개)

## LLM 기반 의도분석 (추가 완료)
- `IntentParser.parse`를 suspend로 변경 (LLM 호출이 비동기라 불가피) — `MainActivity`의 호출부도 코루틴 안으로 이동
- `LlmClient`/`ClaudeApiClient`(OkHttp로 Anthropic Messages API 직접 호출)/`FakeLlmClient` 추가
- `LlmIntentParser`: 네트워크 오류·형식 깨진 응답·빈 키 등 모든 실패 케이스에서 예외 없이 `RuleBasedIntentParser`로 자동 폴백 (LLM 장애에도 기본 기능 유지 원칙)
- `local.properties`에 `claude_api_key` 추가 필요 (`BuildConfig.CLAUDE_API_KEY`) — 비어 있으면 자동으로 규칙기반만 동작
- 테스트 4개 추가(성공/코드펜스 응답/네트워크 실패 폴백/형식 오류 폴백), 총 21개

## 브랜드 테마 + 문자열 리소스화 (추가 완료)
- `ui/theme/Color.kt`, `Theme.kt` — IR 덱과 동일한 네이비(#0B2E4F)/앰버(#FFB100) 팔레트로 Material3 컬러스킴 구성, 라이트/다크 둘 다 정의
- 런처 아이콘도 같은 팔레트로 교체
- `MainActivity`의 UI 문구(버튼/라벨/로그 등)를 `strings.xml`로 이동
- **의도적으로 옮기지 않은 것**: `AssistantOrchestrator`/`RealBusRepository`/`RuleBasedIntentParser`의 음성 응답 문구는 Kotlin 문자열로 유지 — 이 클래스들은 Android Context 없이 순수 JVM에서 단위테스트되도록 설계했는데(Fake+인터페이스 패턴), strings.xml을 쓰려면 Context/Resources 의존을 주입해야 해서 테스트 용이성과 상충함. UI 크롬 텍스트만 리소스화하는 게 맞는 절충.

## 네트워크 안정성 (추가 완료)
- `SeoulBusApi`: 연결/읽기/쓰기 타임아웃 8초로 명시, 일시적 `IOException`은 1회 재시도(HTTP 4xx/5xx는 재시도 안 함)
- `ClaudeApiClient`는 이미 타임아웃 있었고, 실패 시 재시도 대신 `RuleBasedIntentParser` 폴백이 곧 복원 전략이라 별도 재시도 불필요

## Gemini API로 전환 (완료, 할당량 반영 대기)
- Claude API(유료, 크레딧 부족) 대신 `GeminiApiClient`(무료 티어) 구현, `MainActivity`에서 교체 완료
- 키는 Google AI Studio에서 발급받은 정상 키(`AQ.` 접두사도 정상 형식 — `AIzaSy` 접두사만 유효하다고 착각했던 건 내 실수, 정정함)
- 문제: `gemini-2.5-flash`/`gemini-2.5-flash-lite`는 "신규 사용자에게 더 이상 제공 안 함"(404, 영구적) → 기본 모델을 `gemini-2.0-flash`로 변경. 이쪽은 무료 할당량 자체가 "limit: 0"으로 나옴 — 오늘 막 만든 프로젝트라 서울 버스 API와 유사하게 활성화 반영 지연으로 추정. 할당량 풀리면 바로 재검증할 것.

## WearablesGateway 실제 구현 (코드만 작성, 실기기 검증 전)
- `AndroidBluetoothWearablesGateway` — `AudioManager.communicationDevice` API(31+)로 Bluetooth SCO 기기를 찾아 연결/해제, `AudioDeviceCallback`으로 연결 끊김 자동 감지
- MainActivity에는 아직 안 붙임(Fake 유지) — 3단계 스파이크에서 실기기로 검증 후 교체

## 에뮬레이터 실기기급 검증 (완료) — 폰 없이도 안드로이드 런타임에서 실제 확인
- AVD(`barota_test`, Android 15 google_apis x86_64) 생성, 앱 설치·실행 성공
- 권한 요청 플로우(위치/마이크/블루투스) 실제 다이얼로그로 확인, 전부 정상 동작
- `AndroidBluetoothWearablesGateway` 실행 확인 — 페어링된 기기 없을 때 크래시 없이 "블루투스 오디오 기기를 찾지 못했어요" 에러로 우아하게 처리됨 (설계대로)
- 전체 파이프라인(발화 입력 → 의도분석 → 실제 서울버스 API 호출 → 상태머신 → 응답 → 로그 표시) end-to-end로 실제 Android 런타임에서 동작 확인. 버스 API 키가 아직 비활성이라 "정류장을 찾지 못했어요" 응답이 왔는데, 이것도 예외처리가 정확히 동작한다는 증거
- 즐겨찾기 추가 → DataStore 저장 → Flow로 화면에 실시간 반영까지 확인
- 한글 텍스트는 `adb shell input text`로 자동입력이 안 됨(도구 자체 한계, NullPointerException) — 목적지 기반 질의 등 나머지 시나리오는 이미 JVM 단위테스트로 커버됨
- 실물 안경 Bluetooth 페어링/오디오 라우팅만 실물 기기+안경 필요 (3단계 마지막 관문)

## 지하철 실시간 도착정보 (완료) — 실제 에뮬레이터에서 라이브 데이터로 검증됨
- `SeoulSubwayApi`/`SubwayRepository`(Real/Fake)/`AssistantIntent.SubwayArrival` — 버스와 동일한 인터페이스+Fake 패턴
- 엔드포인트: `swopenapi.seoul.go.kr/api/subway/{키}/json/realtimeStationArrival/0/5/{역명}` — 공식 테스트키 `sample`이 승인 대기 없이 즉시 실데이터를 반환함(2026-08-06 확인). `sample`은 한 번에 최대 5건 제한 — 실사용 시 별도 키 발급 시 늘릴 것
- `RuleBasedIntentParser`: "열차"/"지하철" 키워드로 버스와 구분, "OO역" 패턴+방향 파싱, 출구 번호 등 잡음은 무시
- 응답 문구는 "직전 정류장은 OO입니다"가 아니라 **"지금 OO역을 막 출발했어요"처럼 열차의 실시간 위치**로 표현(arvlCd 상태코드 기반) — 사용자가 원한 게 노선상의 고정 사실이 아니라 실시간 위치였음
- 에뮬레이터에서 "보문역 6번출구로 가는 중인데 창신 방향으로 가는 열차 언제 와?" 실제 발화로 end-to-end 검증 완료, 실데이터로 응답 확인(시간 지날수록 값이 실시간으로 바뀌는 것도 확인)

## 중요 버그 수정: Android cleartext HTTP 차단
- API 28+는 기본적으로 http://(비TLS) 요청을 차단하는데, 서울 버스/지하철 API가 둘 다 http만 제공 — 지금까지 앱에서 실행한 네트워크 호출이 **조용히 전부 차단되고 있었을 가능성**이 있었음(버스 키 미등록 에러랑 증상이 똑같아서 몰랐음)
- `res/xml/network_security_config.xml` 추가 + AndroidManifest에 연결, `ws.bus.go.kr`/`swopenapi.seoul.go.kr` 두 도메인만 cleartext 허용(전역 허용 아님)
- 수정 후 지하철은 실데이터로 확인됨. 버스는 여전히 "정류장을 찾지 못했어요"가 나오는데, 이제는 **키 미등록이 유일한 원인**이라는 게 명확해짐(네트워크 차단 문제는 해결됨)

## 지하철 즐겨찾기 (완료) — 에뮬레이터에서 실제 확인
- `FavoriteQuery`를 sealed interface(Bus/Subway)로 확장, 인코딩에 타입 태그(BUS|.../SUBWAY|...) 추가
- MainActivity의 "즐겨찾기 추가"가 이제 `AssistantIntent.SubwayArrival`도 처리
- 지하철 즐겨찾기는 "OO역 · OO 방향 (지하철)"로 버스와 시각적으로 구분되게 표시
- 주의: 개발 중 Kotlin 문자열 템플릿 버그 발견 — `$stationName역`처럼 중괄호 없이 한글이 바로 붙으면
  한글이 식별자 문자로 인식돼 "역"까지 변수명으로 오인됨(`Unresolved reference`). 항상 `${stationName}역`처럼
  중괄호로 감쌀 것 — 이후 모든 문자열 템플릿에 이 패턴 재확인 필요.

## 원래 목적 재확인 (모두의창업 지원서 검토)
- 사용자가 3개월 전 다른 창업 프로그램에 제출했던 지원서를 확인함 — 원래 아이디어는 "신호등 잔여시간 타이머"(사용자가 직접 측정→등록, 실시간 카운트다운, 파란불 전 알림)였고, 신호 주기 공공 API가 없어서(카카오/네이버만 유료로 접근 가능) 막혀서 지금의 버스/지하철 어시스턴트로 방향 전환한 것.
- 결론: 목적(환승센터에서 타이밍 몰라서 날리는 시간 제거)은 동일하게 달성 중 — 신호 예측 대신 실시간 교통수단 위치/도착정보로 같은 문제를 더 직접적으로 해결. 신호등 타이밍 자체는 감응식 신호가 많아 계산 불가능하고 공식 데이터도 없어 방향 전환이 옳았음을 재확인.
- 원래 아이디어의 "파란불 30초 전 알림"에 해당하는 선제적(push) 알림 기능("역산 알림")은 아직 미구현 — 사용자가 다른 디테일 먼저 처리하기로 결정, 추후 진행 예정.

## 실물 폰 연동 준비 (완료)
- `MainActivity`에 **"🎤 마이크로 말하기"** 버튼 추가 — `AndroidSpeechRecognizerGateway`+`AndroidTextToSpeechOutput` 실제 경로. 기존 텍스트 입력 버튼(Fake I/O, 로직 검증용)은 그대로 유지 — 둘 다 같은 `isProcessing` 상태로 중복 실행 방지
- 에뮬레이터는 음성인식 서비스가 없어 이 버튼 실기기 검증은 못 함 — 폰 생기면 처음 시험할 지점
- 폰 연결 방법을 `docs/PHONE_SETUP.md`에 정리 — USB 디버깅 켜기부터 설치·검증 순서·문제 해결까지

## 🎉 3단계 스파이크 성공 — 실물 안경 Bluetooth 연결 확인 (2026-08-06)
- 실기기: 갤럭시 A50(SM-A505N), Android 11 — minSdk 31로는 설치 자체가 안 됐던 기종
- minSdk를 26으로 낮추고, `AndroidBluetoothWearablesGateway`에 API 31 미만용 레거시 경로(`startBluetoothSco()`+`ACTION_SCO_AUDIO_STATE_UPDATED` 브로드캐스트) 추가
- Ray-Ban Meta를 Meta AI 앱으로 페어링한 뒤 바로타 앱에서 **"안경 연결: 연결됨 (블루투스 기기)"** 확인 — DAT SDK 없이 표준 Bluetooth로 된다는 애초 판단이 맞았음이 실기기로 검증됨
- 다음: "🎤 마이크로 말하기"로 안경 마이크 입력 + 안경 스피커 출력까지 실제 확인 중

## 🎉🎉🎉 목표 완성 — 안경 핸즈프리 음성 왕복 실증 완료 (2026-08-06)
로그로 확인: SCO 연결(state=1) 유지된 채로 "성북구청에서 강남 방향 142번 언제 와?" → 정확히 인식 →
의도분석 → 버스API 호출 → "정류장을 찾지 못했어요"(키 미등록이라 예상된 응답) → TTS로 안경 스피커 재생까지
3회 연속 성공. **안경 마이크 입력 → 처리 → 안경 스피커 출력**, 8/6 세션 최초 목표였던 핸즈프리 안경
음성 비서의 전체 파이프라인이 실기기+실물 안경으로 검증됨. 남은 건 버스 API 키 활성화(응답 정확도)뿐,
시스템 자체는 완성.

## 🎉🎉 완전한 음성 파이프라인 실기기 검증 성공 (2026-08-06)
- 실제로 막혔던 원인: **Android 11(API 30)+ 패키지 가시성(package visibility) 제한** — `SpeechRecognizer`가
  음성인식 서비스를 찾으려면 `AndroidManifest.xml`에 `<queries><intent><action android:name="android.speech.RecognitionService" /></intent></queries>`를
  선언해야 하는데 이게 없어서 `startListening()` 이후 `onReadyForSpeech`조차 안 오고 조용히 멈춰있었음.
  로그를 안 찍어놔서 처음엔 원인 파악이 안 됐고, `AndroidSpeechRecognizerGateway`/`AndroidTextToSpeechOutput`에
  `Log.d` 임시로 추가해서 정확한 멈춤 지점을 찾아냄(순수 로직 클래스엔 로그를 안 넣음 — JVM 테스트 깨짐).
- 수정 후 실제 마이크 → STT → 의도분석 → 버스API → TTS 전체 파이프라인이 실기기(SM-A505N)에서 한 번에 정상 동작
  ("성북구청에서 강남 방향 142번 언제 와" 정확히 인식 → "정류장을 찾지 못했어요" 응답, 버스 키만 빼고 전부 검증됨)
- 임시 디버그 로그(`Log.d("Barota", ...)`)는 남겨둠 — 문제 생기면 `adb logcat -s Barota:D`로 바로 추적 가능, 필요없어지면 정리할 것

## 알려진 이슈
- **서울 버스 API 키 미활성화**: data.go.kr에서 승인은 됐지만(2026-08-06) `ws.bus.go.kr`가 아직 "SERVICE KEY IS NOT REGISTERED"를 반환함. 엔드포인트 자체는 data.go.kr 공식 문서로 재검증 완료(`getStationByName`, `getRouteByStation`, `getBusRouteList`, `getRouteInfoItem`, `getArrInfoByRouteAll`). 정부 API 특성상 발급 후 전파에 시간이 걸리는 경우가 흔하니 몇 시간 뒤 curl로 재확인할 것.
- `getRouteInfoItem`, `getBusRouteList`의 정확한 응답 필드명은 아직 실통신으로 검증하지 못함 — 키 활성화 후 1회 실제 호출로 `stStationNm`/`edStationNm` 등 필드가 맞는지 확인 필요.

## 지하철 경로탐색(출발역→도착역) 기능 추가 중 (2026-08-06)
- 사용자 요청: "보문역에서 신림역 갈거야"처럼 방향을 몰라도 출발/도착역만 말하면 최단 경로(환승 횟수·소요시간)를
  안내하고, 첫 구간은 우리 기존 실시간 도착정보 API와 결합해서 "지금 오는 열차 몇 분 후" 예측까지 붙임.
- 자체 지하철 노선 그래프를 만드는 대신 **ODsay Lab API**(lab.odsay.com, 대중교통 길찾기 전문 API) 사용 결정
  (사용자 승인 — TOPIS/data.go.kr와 달리 무료 Basic 서비스는 앱 등록 즉시 사용 가능하다고 안내돼 있어 승인 지연 없을 것으로 기대).
- 추가된 코드: `feature/route/RouteRepository.kt`(인터페이스), `FakeRouteRepository.kt`, `OdsayRouteRepository.kt`,
  `network/OdsayRouteApi.kt`, `core/model/SubwayRouteResult.kt`. `AssistantIntent.SubwayRoute` 추가,
  `RuleBasedIntentParser`/`LlmIntentParser` 양쪽에 패턴/프롬프트 추가. `AssistantOrchestrator.fetchSubwayRouteMessage()`가
  경로결과 + `subwayRepository.findArrival(origin, firstLegDirection)` 실시간 도착을 조합.
- **실키로 검증 완료(2026-08-06/07)**: ODsay Basic 앱 등록 즉시 활성화 확인(승인 대기 없음, TOPIS와 다름).
  실키로 `보문 -> 신림` 실제 경로탐색까지 성공(환승 2회, 47분, 첫 구간 "수도권 6호선"/"약수" 방면).
  이 과정에서 진짜 버그 2개 발견 및 수정: (1) `OdsayStation.stationId`를 `String`으로 선언했는데 실제
  응답의 `stationID`는 따옴표 없는 숫자(JSON number) — `Int`로 수정. (2) `OdsayPathInfo.totalDistance`를
  `Int`로 선언했는데 실제 값이 `21566.0`처럼 소수(Double) — 안 쓰는 필드라 아예 제거. `lane`은 실제로
  지하철 구간에서도 **배열**로 온다(`[{"name":"수도권 6호선","subwayCode":6,...}]`) — 방어적으로 짜둔
  `laneName()`이 이미 배열/객체 둘 다 처리해서 코드 수정 없이 통과.
- **알려진 한계**: `subPath.way`(경로탐색이 알려주는 "방향")는 그 구간의 도착지/환승역 이름이라, 서울시
  실시간 도착정보 API의 `trainLineNm`(예: "봉화산행 - 신내방면")과 항상 문자열이 일치하진 않는다.
  그래서 `AssistantOrchestrator.fetchSubwayRouteMessage()`의 보너스 문구("지금 타는 역엔 N분 후 열차가 와요")가
  못 붙는 경우가 있을 수 있음 — 실패해도 경로 안내 자체는 정상 응답하니 크래시나 사용자 체감 오류는 아니지만,
  데모 전에 실제 발화로 몇 번 테스트해서 이 보너스 문구가 얼마나 자주 붙는지 확인할 것.
- 실기기 설치 완료, 빌드/유닛테스트 통과(2026-08-07).
- **빠른 환승 칸번호 추가(2026-08-07)**: `searchPubTransPathT`의 subPath에 `door`(예: `"8-4"`, 형식은
  "차량번호-출입문번호") 필드가 실제로 존재함을 실키로 확인 — 값이 없거나 문자열 `"null"`로 오는 경우도
  있어 `OdsaySubPath.doorLabel()`에서 둘 다 걸러낸다. `SubwayRouteResult.Found.firstLegBoardingCarHint`에
  담아 "환승하려면 8-4번 칸에서 타세요."로 안내 문구에 자동으로 붙는다. 실키로 재검증 완료.
- **규칙기반 파서 강화(2026-08-07)**: "역A에서 역B 갈거야" 같은 고정 문구만 매칭하던 정규식이 "~까지 어떻게 가"
  등 표현이 조금만 달라도 못 잡아서, "어느 방향인지 말해달라"고 잘못 되묻는 버그가 있었음 — "OO역"이 문장에
  서로 다르게 2번 이상 나오면 뒤 문구와 무관하게 경로탐색으로 인식하도록 수정(`RuleBasedIntentParser`).

## GPS 목적지 경로안내 기능 (2026-08-07)
- 사용자 요청: 실시간 GPS 위치에서 목적지를 말하면(역/방향 없이) 버스든 지하철이든 가장 빠른 걸로
  안내. "익숙한 길"/"초행길" 버튼 2개 — 초행길은 정류장까지 상세 도보 안내(거리+방향+도로명) 추가.
  랜드마크 기반 안내("메가커피에서 우회전")는 무료 공개 API로는 불가능하다고 판단해 범위에서 제외
  (사용자 동의) — 대신 T map 보행자 경로 API의 `description`(예: "소공로를 따라 소공로 방면으로
  310m 이동") 문장을 그대로 이어 붙이는 수준으로 확정.
- 추가된 코드: `core/model/DestinationRouteResult.kt`, `feature/walking/`(WalkingGuideRepository
  인터페이스+Fake+TmapWalkingGuideRepository), `network/TmapPedestrianApi.kt`,
  `RouteRepository.findRouteFromLocation()`(OdsayRouteRepository 구현 — SearchPathType=0으로
  버스+지하철 전체 검색 후 `info.totalTime` 최소인 경로의 첫 승차 구간을 고른다). `OdsaySubPath`에
  `distance`(도보 구간 정류장까지 거리), `startX/startY`(승차 정류장 좌표), `busNo()`(버스 lane엔
  `name` 대신 `busNo` 필드) 추가. `AssistantIntent.DestinationRoute` 신설,
  `AssistantOrchestrator.handleQuery(detailedGuide: Boolean)`로 버튼별 분기, 첫 구간 실시간 도착정보
  (버스/지하철 둘 다) 보너스 문구 결합.
- **실키로 검증**: ODsay 좌표기반 전체모드 검색은 보문(GPS 시뮬레이션)->청량리 실제 호출로 확인함
  (버스 17분 vs 지하철 9분 중 지하철이 자동으로 선택됨 — `minByOrNull{totalTime}` 정상 동작).
  버스 leg 파싱(`busNo()`)은 커뮤니티 예제가 아니라 우리가 직접 받은 실제 JSON(`lane:[{"busNo":"272",...}]`,
  `startName:"보문역2번출구"`, `arsID` 등)으로 필드명을 확인했지만, 이 특정 실행에서 버스가 최종
  선택되진 않아서 `toDestinationResult()`의 버스 분기 자체는 라이브로 끝까지 통과시켜보진 못했다 —
  같은 파싱 헬퍼(`firstLaneField`)를 `laneName()`(지하철, 검증됨)과 그대로 공유하므로 위험은 낮다고
  판단했지만, 실제 버스가 이기는 경로로 한 번 더 확인해볼 가치는 있음.
- **미검증(대기 중)**: T map appKey가 아직 없어서(`local.properties`의 `tmap_app_key` 비어있음)
  "초행길" 모드의 상세 도보 안내(`TmapPedestrianApi`)는 실통신 검증 전. openapi.sk.com 회원가입 시
  카드 등록이 필요한지도 미확인 — 사용자가 가입 진행 예정.
- 빌드/유닛테스트 통과, 실기기 설치 완료(2026-08-07). 규칙기반 파서 회귀 버그 1개 발견/수정
  (destinationMovementRegex가 "가는 중" 부가설명까지 오탐하던 것 — "가는 중" 트리거 제거).

## 웨이크워드 백그라운드화 + 알림음/민감도 개선(2026-08-07)
- 사용자 요청: 앱을 열지 않아도 안경만 쓰고 "바로타" + 목적을 말하면 바로 응답받고 싶음.
  Compose LaunchedEffect 기반 루프는 앱이 열려있을 때만 동작해서 이 요구를 못 채움.
- `feature/wakeword/WakeWordService.kt`(포그라운드 서비스, foregroundServiceType=microphone) 신설 —
  자체 Repository/Orchestrator 인스턴스를 갖고 STT 반복 루프+"바로타" 감지+remainder 즉시전달을
  전담. MainActivity 쪽 자체 루프는 제거하고 서비스 시작/중지만 하도록 변경(마이크 세션 중복 방지).
  AndroidManifest에 FOREGROUND_SERVICE/FOREGROUND_SERVICE_MICROPHONE/POST_NOTIFICATIONS 추가.
- **"띠링띠링" 반복 알림음** — 웨이크워드 루프가 SpeechRecognizer 세션을 계속 새로 여니까 매번
  시스템 알림음이 울렸음. 공식으로 끄는 옵션이 없어서, 듣는 동안 STREAM_SYSTEM/STREAM_NOTIFICATION을
  음소거했다가 끝나면 원래 상태로 복원하는 방식으로 없앰(`AndroidSpeechRecognizerGateway`).
- **작은 목소리 인식** — SpeechRecognizer엔 공식 민감도 파라미터가 없어서, 듣는 동안
  `audioManager.mode = MODE_IN_COMMUNICATION`으로 바꿔 기기의 마이크 자동이득/노이즈억제를 더
  적극적으로 걸리게 하는 정도로 개선 시도(원래 모드로 복원). 완벽한 해결책은 아님 — 여전히
  하드웨어 마이크 감도 한계는 있음.
- 빌드/테스트 통과, 폰 설치 완료. 백그라운드(앱 안 열림) 상태에서 실제로 "바로타"가 인식되는지,
  알림음/민감도 개선이 체감되는지는 아직 실사용 검증 전.

## 웨이크워드("바로타") 트리거 추가(2026-08-07)
- Picovoice Porcupine(전용 웨이크워드 엔진)으로 가려 했으나 **가입 자체가 막힘**(gmail/국민대
  이메일 둘 다 "유효한 회사 이메일 주소를 입력해 주세요"로 거부됨 — 개인/학교 이메일 미지원 추정).
  새 SDK/계정 없이 되는 방법으로 pivot.
- 대신 이미 있는 `AndroidSpeechRecognizerGateway.listenOnce()`를 0.3초 간격으로 반복 실행해서,
  인식된 문장에 "바로타"가 포함되면 기존 `startVoiceQuery()`를 트리거하는 방식으로 구현
  (MainActivity의 `wakeWordActive` 토글 버튼으로 켜고 끔).
- 한계: 진짜 웨이크워드 엔진(Porcupine 등)보다 배터리 소모 크고 인식 정확도도 다소 떨어짐 —
  포그라운드에서 앱이 떠 있을 때만 동작(백그라운드/화면꺼짐 상태에선 별도 포그라운드 서비스가
  필요한데 이번엔 구현 안 함, 필요하면 나중에 확장 지점).
- 빌드/테스트 통과, 폰 설치 완료. 실사용(실제로 "바로타" 외쳐서 트리거되는지) 테스트는 아직.

## 일반 장소 목적지 지원 - 카카오 로컬 검색 폴백(2026-08-07)
- 사업화 논의 중 나온 "역 이름만 인식하는 건 부족하다"는 방향에 따라, ODsay의 searchStation
  (지하철/버스역 전용)으로 목적지를 못 찾으면 카카오 로컬(키워드 장소검색) API로 한 번 더 찾도록
  `OdsayRouteRepository`에 `PlaceSearchRepository`(선택 의존성) 추가.
- `network/KakaoLocalApi.kt`, `feature/place/`(PlaceSearchRepository+Fake+KakaoPlaceSearchRepository) 신규.
- 카카오 디벨로퍼스 앱에서 "카카오맵" 제품을 활성화해야 로컬 검색이 동작함(기본은 꺼져있어서 처음엔
  `NotAuthorizedError` 남) — 활성화 후 실키로 확인.
- 실키로 "메가커피"(지하철역 아닌 일반 상호명) 검색 → 카카오 폴백 경유로 정상 경로탐색 성공까지 검증함.
- 이제 목적지가 역/정류장이든 카페 등 일반 장소든 모두 GPS 목적지 안내에서 인식된다.

## LLM 제공자 Gemini -> Groq 전환(2026-08-07)
- **원인**: Gemini는 계정 quota가 `limit: 0`으로 완전히 막혀있음(여러 모델로 확인, 며칠째 안 풀림).
  Claude API는 키는 유효하나 크레딧 잔액 부족(Pro/Max 구독은 API 크레딧 미포함, console.anthropic.com에서
  별도 충전 필요 — 사용자가 비용 없는 쪽을 선호해 보류).
- **해결**: 카드 등록 없이 즉시 무료인 Groq(console.groq.com, Llama 3.3 70B 호스팅, OpenAI 호환 Chat
  Completions API)로 전환. `GroqApiClient.kt` 신규 작성, `MainActivity`에서 `GeminiApiClient` 대신 사용.
  `local.properties`에 `groq_api_key` 추가, `BuildConfig.GROQ_API_KEY`로 노출.
- **검증**: 실키로 "나 지금 보문에서 신림 가려고 하는데 어떻게 가야돼?"처럼 "역" 접미사도 없는 자연스러운
  문장을 `LlmIntentParser`(GroqApiClient 경유) 전체 파이프라인으로 통과시켜 `SubwayRoute`로 정확히
  파싱됨을 확인(2026-08-07). 규칙기반 폴백보다 훨씬 자연스러운 표현을 알아듣는다.

## 사용자가 직접 해야 하는 것 (외부 계정/키)
1. **서울 열린데이터광장 API 키** — https://data.seoul.go.kr 가입 후 버스도착정보/버스위치/정류소정보 API 인증키 신청 (또는 api.bus.go.kr 에서 직접 신청). 발급되면 `local.properties`에 `seoul_bus_api_key=...` 로 추가하고 `BuildConfig`로 노출시킬 것.
2. **ODsay Lab API 키** — https://lab.odsay.com 회원가입 → 애플리케이션 등록(Basic/무료) → 발급된 키를 `local.properties`의 `odsay_api_key=...`에 채워넣기. 지하철 경로탐색 기능에 필요.
3. **(선택, 카메라/디스플레이 기능 확장 시에만 필요)** GitHub Personal Access Token (read:packages) — Meta DAT SDK Maven 패키지 접근용. 지금 단계(음성만 사용)에서는 표준 Android Bluetooth API로 충분해 당장은 불필요.
4. **(선택)** Meta Wearables Developer Center 등록 — https://wearables.developer.meta.com — DAT SDK를 실제로 붙일 때(카메라 등) 필요. 현재 계획은 표준 Bluetooth 오디오로 먼저 검증하고, 필요해지면 등록.
5. **LLM API 키** (Gemini API) — 발화 파싱용.

## 왜 DAT SDK를 당장 안 쓰는가
Meta 공식 문서 확인 결과, 마이크/스피커는 DAT의 전용 패키지가 아니라 표준 Android `AudioManager` + Bluetooth SCO 라우팅으로 처리한다 (API 31+ 필요). 즉 승인 대기가 필요한 DAT preview/GitHub PAT 없이도 음성 입출력 개발을 바로 시작할 수 있다. 카메라 스트리밍처럼 DAT 전용 기능이 필요해지면 그때 `dat-sdk-reference/` 참고해서 추가한다.

## 메인 화면 디자인 리뉴얼 (2026-08-08)
- 팀원이 GPT로 만든 목업(라이트 모드)에 맞춰 `MainActivity.kt`의 `BarotaScreen`을 전면 재구성.
  상태 카드(마이크 아이콘+웨이크워드 상태+안경연결/웨이크워드 상태칩), 즐겨찾기 카드 리스트(빈 상태
  문구 포함), 목적지 입력창+마이크 아이콘, 질문하기/즐겨찾기추가/익숙한길/초행길 버튼, 접이식 디버그
  로그로 교체. 기존 기능(즐겨찾기 탭→즉시질의, 웨이크워드 토글, GPS 경로버튼, 로그)은 전부 그대로 연결.
- `material-icons-extended` 의존성 추가.

## 웨이크워드 삐릭거림/인식 실패 원인 및 수정 (2026-08-08)
- **원인 1**: `listenOnce()`를 짧은 간격으로 반복 호출하는데 기본 침묵판정 시간이 짧아 "바로타야 [요청]"이
  한 문장으로 안 잡히고 두 세션으로 쪼개짐(웨이크워드만 인식되고 뒤 요청은 "바로타" 없는 별도 세션이라
  버려짐). `RecognizerIntent`에 `SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS` 등 연장해서 완화.
- **원인 2**: 인식 시작/종료 알림음이 STREAM_SYSTEM/NOTIFICATION 음소거로 안 없어짐 — 안경 SCO 연결 시
  STREAM_MUSIC으로 나가는 경우가 있어 추가로 음소거.

## 블루투스 SCO 연결 불안정 수정 (2026-08-08)
- `AndroidBluetoothWearablesGateway`를 프로세스 전체 싱글턴으로 전환(`getInstance`) — MainActivity와
  WakeWordService가 각자 인스턴스를 만들어 리시버 2개가 같은 SCO 세션을 동시에 잡았다 놨다 하던 게
  "연결 오락가락"의 원인 중 하나였음. `acquire()`/`releaseReceivers()` 참조 카운트로 둘 다 놓을 때만 해제.
- SCO 상태 브로드캐스트의 `SCO_AUDIO_STATE_CONNECTING(2)`를 else 브랜치에서 "연결 실패"로 오인하던
  버그 수정(정상 시퀀스인데 화면이 잠깐 에러로 깜빡였음).
- 실기기 확인 결과 OS 블루투스(LE)는 붙어도 HFP(핸즈프리 오디오) 프로필 자체가 안 붙어있으면 SCO가
  즉시 실패하는 경우가 있음 — 앱에서 몇 번 재시도(간격 1.2초, 최대 3회, 재시도 전 `stopBluetoothSco()`로
  잔여 상태 정리)하도록 추가. ACL_DISCONNECTED도 800ms 유예 후 반영(순간적 플랩으로 인한 깜빡임 방지).
  다만 HFP 자체가 안 붙는 건 순수 블루투스 페어링 문제라 안경 재연결/재페어링이 필요할 수 있음.

## 도보 안내 랜드마크 보완 (2026-08-08)
- T map 도보 안내 응답에 이미 자체 POI(`nearPoiName`)가 있으면("바우골에서 좌회전 후 70m 이동") 그대로
  쓰고, 비어있는 지점만 좌표 기준으로 카카오 로컬 카테고리 검색(카페 CE7 → 편의점 CS2, 반경 50m)으로
  근처 랜드마크를 찾아 "OO 지나서 [원래 안내]" 형태로 보완 — `TmapWalkingGuideRepository`가
  `KakaoLocalApi.searchNearbyLandmark()`를 호출. 지점당 API 호출이 늘어나서 보완 시도는 최대 6회로 제한.
- 실좌표로 전체 체인 검증함: nearPoiName 없는 지점(좌표 127.0296,37.4995)에서 카카오로 실제 카페
  "트리오드"(15m)를 찾아 "트리오드 지나서 10m 이동" 문장 생성까지 확인(2026-08-08).
- 버스 방향 매칭도 향후(버스 API 키 활성화 후) 종점명 문자열 매칭 대신 노선 전체 경로 방향(베어링/한강
  이남·이북 같은 굵직한 지리적 판단) 기준으로 바꾸기로 함 — 아직 미착수, 설계만 확정.

## 블루투스 SCO 재발 이슈 + 웨이크워드 오인식 수정 (2026-08-09)
- **이미 켜져있던 SCO와 충돌**: 실기기에서 앱이 손대기 전부터 안경과의 SCO 세션이 이미
  `AudioOn` 상태인 경우가 확인됨(다른 프로세스가 먼저 잡고 있었던 것으로 추정) — 이 상태에서
  기존 코드가 `stopBluetoothSco()`로 강제로 껐다 `startBluetoothSco()`로 다시 켜려 하면서 매번
  즉시 실패. `connectLegacy()`에서 `audioManager.isBluetoothScoOn`이 이미 true면 건드리지 않고
  바로 Connected로 인정하도록 수정 — 재현 시 연결까지 약 1.4초.
- **위치 "항상 허용" 추가**: `ACCESS_BACKGROUND_LOCATION` 권한을 매니페스트에 추가하고, 포그라운드
  위치가 승인된 뒤 별도로 요청하도록 함(안드로이드 11+는 포그라운드/백그라운드 위치를 한 다이얼로그로
  같이 못 받게 막아놔서 반드시 순차 요청 필요 — 실기기에서는 설정 화면으로 바로 리다이렉트됨).
- **웨이크워드가 "바로타야"를 못 알아듣던 진짜 원인**: STT가 "바로타야"를 "바로 타요"처럼 띄어쓰기·
  어미를 다르게 받아적는 경우가 실기기에서 확인됨 — 공백 없는 "바로타" 완전일치만 보던
  `WakeWordService`의 감지 로직이 이런 변형을 다 놓쳤다. `Regex("바로\\s?타[야요]?")`로 교체해서
  해결, 실기기 로그로 감지 성공 확인함.

## GPS 목적지 경로: 실시간 대기시간 반영한 버스/지하철 비교 (2026-08-09)
- **문제**: 기존 `OdsayRouteRepository.findRouteFromLocation`은 ODsay가 자체 추정한 `info.totalTime`
  (배차간격 평균을 이미 가정해 넣은 값)만으로 버스/지하철 후보 중 더 빠른 쪽을 골랐음 — "지하철이
  순수 이동은 5분 빠른데 10분 뒤에 오고, 버스는 2분 뒤 온다"처럼 실제 대기시간이 크게 갈리는 상황을
  반영하지 못함.
- **해결**: `SearchPathType=0`으로 받은 후보들을 첫 구간 수단(지하철/버스)별로 분리해 각각 최선
  후보를 뽑고, 각 후보의 첫 승차 정류장/역에 대해 `SubwayRepository`/`BusRepository`로 실시간
  도착정보를 다시 조회 — `도보시간 + 실시간대기시간 + (첫구간부터 끝까지 각 구간 sectionTime 합)`으로
  재계산한 뒤 비교해서 진짜 더 빠른 쪽을 고른다. 실시간 조회가 실패하면(선택 의존성 미주입, API 오류
  등) 해당 후보만 ODsay 추정치로 조용히 폴백 — 버스 API 키가 아직 막혀있어도 지하철 쪽은 정상 동작.
- `busRepository`/`subwayRepository`를 `OdsayRouteRepository`의 선택 의존성으로 추가(기존 호출부
  `MainActivity`/`WakeWordService`에 이미 있던 인스턴스를 그대로 주입).
- 실기기로 GPS 기반 질의("고속터미널 가려고 하는데 어떻게 가야 돼?") 실행해 크래시 없이 실제 위치
  기준 "보문 정류장(약 504m)에서 약수 방향 수도권 6호선" 응답까지 확인함(2026-08-09).

## 안경 카메라(DAT SDK) 연동 + 음성 명령 통합 (2026-08-09)
- **DAT SDK 세션 파이프라인이 실기기에서 최초로 끝까지 성공**: 안경 앱 등록 → 세션 시작 → 카메라
  권한 승인 → 스트림 시작 → 촬영까지 Ray-Ban Meta 실물 안경으로 검증됨. `Wearables.createSession()`이
  간헐적으로 `No eligible device available`로 실패한 원인은 코드 버그가 아니라 그 순간 안경의 BLE
  링크가 `reason=8`(supervision timeout)로 끊겨 있었던 것 — `adb shell dumpsys bluetooth_manager`로
  실제 연결 타임라인을 조회해서 확인, 재연결 후 재시도로 해결.
- **손상된 JPEG 버그**: DAT SDK가 준 Bitmap을 바로 `compress()`하면 Groq 같은 엄격한 이미지 검증기가
  `invalid image data`로 거부하는 미세하게 손상된 JPEG가 나옴(ffmpeg로 디코드해보면
  `error y=2 x=51` 경고). 압축 직전에 `bitmap.copy(Bitmap.Config.ARGB_8888, false)`로 픽셀 버퍼를
  정규화해서 해결.
- **비전 API 연동**: Groq `qwen/qwen3.6-27b`(이 계정에서 이미지 입력을 지원하는 유일한 모델 — curl로
  모델 목록 직접 조회해서 확인)로 사진 설명을 받아 TTS로 읽어줌. 추론 모델이라 기본으로 `<think>`
  사고 과정을 그대로 음성으로 읽어버리는 문제가 있었는데, `reasoning_effort: "none"`으로 해결.
- **`GlassesCameraController` 싱글턴 신설**: 등록/세션/스트림 생명주기를 `AndroidBluetoothWearablesGateway`와
  같은 패턴(프로세스 전체 singleton + `getInstance`)으로 뽑아내서, 화면의 수동 테스트 버튼과
  웨이크워드로 트리거되는 백그라운드 촬영이 세션/카메라 인스턴스를 공유하도록 함 — 등록/권한
  "최초 승인"만 Activity가 있어야 하고, 이후엔 `capturePhoto()`가 Activity 없이(백그라운드
  서비스에서도) 동작한다.
- **음성 명령으로 카메라 연결**: `AssistantIntent.DescribeSurroundings` 추가, `RuleBasedIntentParser`/
  `LlmIntentParser`에 "카메라로 지금 보이는 거 설명해줘" 류 트리거 추가, `AssistantOrchestrator`에
  `visionClient`/`cameraController` 선택 의존성으로 연결 — 이제 웨이크워드("바로타야 카메라로 뭐가
  보여")로도 안경 화면 버튼 없이 촬영+설명 파이프라인이 돌아갈 수 있는 구조는 갖춰짐.
- **컨트롤러 자체 버그 2건 발견·수정**:
  1. 첫 시도 실패 시 로컬 `session`/`camera` 참조만 지우고 실제 DAT 세션을 `stop()`하지 않아서
     기기 쪽엔 세션이 계속 "존재"하는 상태로 남아 다음 시도가 `A session already exists for this
     device`로 실패하는 버그 — `resetIfBroken()`에서 반드시 `stop()`부터 하도록 수정.
  2. `session.start()`는 비동기로 연결을 시작만 시키는데, 그 직후 바로 `addCamera`/`stream.start()`를
     부르면 `Session has already been stopped`처럼 앞뒤 안 맞는 에러가 남 — 수동 UI 테스트 때는
     "세션 시작"과 "스트림 시작"을 따로 눌러서 그 사이 자연스럽게 시간이 걸렸을 뿐, 실제로는 연결
     완료 대기가 필요했던 것. `session.state`가 `STARTED`가 될 때까지 최대 5초 기다리도록 수정.
- **미해결(다음 세션에서 이어서)**: 위 두 버그를 고친 뒤 마지막 실기기 테스트에서 `Device
  disconnected` / `DAT:DwaCapabilityChannel: SERVICE_NOT_FOUND`가 계속 남— 안경이 40분 넘게
  유휴 상태였어서 DAT 전용 BLE GATT 서비스(카메라 데이터 채널, 오디오용 HFP/A2DP와는 별개)가 잠든
  것으로 추정됨(HFP/A2DP는 계속 `Connected`로 정상 확인됨). 코드 로직 자체는 맞다고 판단하지만,
  **안경을 만져서 깨운 상태로 재검증이 필요** — 다음 세션 시작할 때 제일 먼저 할 일.

## 다음 세션 할 일 체크리스트 (2026-08-09 기준)
1. **안경 깨우고 카메라 음성 명령 재검증** — 위 미해결 항목. "카메라로 지금 보이는 거 설명해줘"가
   웨이크워드로도 실제로 동작하는지까지 확인.
2. **서울 버스 API 키 활성화 확인** — 2026-08-09 23:4x 시점 재확인 결과 아직
   `SERVICE KEY IS NOT REGISTERED`(curl로 직접 확인). 세션 시작하자마자 다시 curl로 확인할 것.
   활성화되면 바로 아래 항목들 착수:
   - 버스 실시간 도착정보 응답 정확도 실기기 재검증 (지금까지는 "정류장을 찾지 못했어요" 예외처리
     경로로만 확인됨)
   - **버스 방향 매칭 고도화** — 현재 종점명 문자열 매칭 방식을 노선 전체 경로의 진행 방향(지리적
     판단) 기준으로 바꾸는 설계는 이미 확정돼 있음(291번째 줄 참고), 구현만 남음
   - GPS 목적지 경로안내의 버스 쪽 실시간 대기시간 반영 로직(`OdsayRouteRepository`, 지하철 쪽은
     이미 실기기 검증 완료) 실기기 검증
3. **비전 모델 응답 품질** — 가끔 한국어 응답에 중국어 글자가 섞여 나옴(`qwen/qwen3.6-27b` 자체
   이슈로 추정), 시간 되면 다른 Groq 비전 모델로 교체 검토.
4. 포트폴리오 마무리 자료(데모 영상/스크린샷/IR 링크) — Notion 12장 참고, 아직 미착수.

## 빌드 방법
Android Studio에서 이 폴더(`barota-android`)를 열거나, `./gradlew assembleDebug` (Android Studio 설치 완료 및 SDK 라이선스 동의 후 가능).
