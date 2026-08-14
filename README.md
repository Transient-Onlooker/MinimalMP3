# MinimalMP3

LG V30을 음악 플레이어처럼 쓰기 위한 Android 홈 런처입니다. 검은 화면과 큰 앨범 아트 중심의 최소한 UI 위에서 Spotify와 Samsung Music의 현재 재생 세션을 제어합니다.

## 기능

- 현재 재생 중인 곡의 앨범 아트, 제목, 아티스트, 진행 시간 표시
- 긴 제목은 2초 뒤 부드럽게 가로 스크롤
- 재생/일시정지, 이전/다음 곡, ±10초 탐색
- Spotify 커스텀 동작: 라이브러리 추가·제거, 라디오 시작
- Samsung Music 커스텀 동작: 셔플, 반복
- Melon, Genie, Bugs 커스텀 동작: 셔플, 반복
- YouTube Music 온라인 커스텀 동작: 좋아요, 반복
- 현재 재생 앱 표시와 Spotify/Samsung Music 바로 실행
- 전체 화면 Apps 서랍과 아래에서 올라오고 내려가는 전환 애니메이션
- 기본 홈 런처 전환, 앨범 커버 라운딩·화면 유지·Gboard 표시 설정

## 요구 사항

- Android 6.0 (API 23) 이상
- Android SDK 35 / JDK 17
- Gradle 8.10 이상

Spotify와 Samsung Music의 현재 곡·제어 정보를 받으려면 앱의 **알림 접근 권한**을 허용해야 합니다.

Settings의 **음악 앱 선택**은 고정 목록이 아니라 현재 기기에 설치된 실행 가능한 앱을 읽어옵니다. 원하는 음악 앱을 직접 선택하면 해당 앱의 미디어 세션만 감지합니다.

## 빌드

`local.properties`에 설치된 Android SDK 위치를 지정합니다. 이 파일은 저장소에 포함하지 않습니다.

```properties
sdk.dir=C\:\\Android\\Sdk
```

그 다음 프로젝트 루트에서 빌드합니다.

```powershell
gradle assembleDebug
```

생성된 APK 경로:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 설치 후 설정

1. 앱을 실행하고 알림 접근 권한을 허용합니다.
2. 하단 Settings에서 `Player Home을 기본 런처로 사용`을 선택합니다.
3. Spotify 또는 Samsung Music에서 음악을 재생합니다.

## 참고

- Spotify가 미디어 세션에 제공하는 앨범 아트 크기에는 서비스 측 제한이 있을 수 있습니다.
- 이 프로젝트는 Spotify 및 Samsung Music과 제휴하거나 보증 관계가 아닙니다.
- 음악 앱별 MediaSession 특수 동작 실기기 조사 결과는 [docs/media-session-research.md](docs/media-session-research.md)에 기록합니다.
