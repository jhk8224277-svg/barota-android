# DAT SDK vs 표준 Android Bluetooth — 기능 경계

Meta 공식 문서(wearables.developer.meta.com) 확인 결과 기준.

## 표준 Android API로 충분한 것 (DAT 승인/GitHub PAT 불필요)
- Ray-Ban Meta 마이크로 오디오 캡처: `AudioManager` + `AudioDeviceInfo.TYPE_BLUETOOTH_SCO` 라우팅
- Ray-Ban Meta 스피커로 TTS 출력: 동일한 SCO 라우팅 경로
- 요구사항: Android API 31+ (`Build.VERSION_CODES.S`)
- 근거: Meta 공식 마이크/스피커 문서가 Android 쪽에서 DAT 전용 패키지가 아니라 표준
  `AudioManager` 코드를 예시로 제공함 (iOS는 `AVAudioSession`/`AVAudioEngine` 사용).

## DAT SDK가 필요한 것 (Meta Wearables Developer Center 등록 + GitHub PAT 필요)
- 카메라 스트리밍/사진 캡처 (`mwdat-camera`)
- 안경 탭/제스처 이벤트 감지 (pause/resume/stop 표준 이벤트)
- Ray-Ban Display 모델의 인렌즈 디스플레이 (`mwdat-display`) — 우리 안경은 디스플레이 없는
  모델이라 해당 없음
- MockDeviceKit을 통한 공식 모의 디바이스 테스트 (`mwdat-mockdevice`)
- 앱을 Meta 생태계에 정식 등록해 페어링 신뢰성/배포를 관리하는 것

## 현재 결정
1차 개발은 표준 Bluetooth 오디오 경로로 진행한다. 즉:
- 3단계(DAT 스파이크)는 **"표준 BT 오디오로 마이크 캡처 + 스피커 출력이 되는가"를 먼저 검증**하고,
  안 되는 경우에만 DAT SDK 등록으로 넘어간다.
- 트리거(듣기 시작)는 안경 탭 제스처(DAT 필요) 대신 **폰 앱의 "듣기" 버튼을 MVP 기본으로** 한다
  (`docs/DEVELOPMENT_PLAN.md` 8단계 트리거 우선순위와 동일한 결정).
- DAT 등록/PAT는 카메라 등 확장 기능이 실제로 필요해질 때 진행한다 (지금은 불필요).

## 리스크
- 표준 BT SCO 경로가 실기기에서 예상대로 동작하지 않을 경우, DAT 등록 승인 대기 시간이
  일정에 영향을 줄 수 있다. 3단계에서 가장 먼저 검증해 이 리스크를 조기에 확인한다.
