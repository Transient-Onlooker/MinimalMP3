# MinimalMP3

LG V30을 음악 플레이어처럼 쓰기 위한 Android 홈 런처입니다. 어두운 화면과 앨범 아트를 중심으로, 선택한 음악 앱의 미디어 세션을 표시하고 제어합니다.

## 설치 및 업데이트

- [Obtainium에 MinimalMP3 추가](https://obtainium.imranr.dev/?url=https%3A%2F%2Fgithub.com%2FTransient-Onlooker%2FMinimalMP3)
- [최신 릴리스에서 APK 받기](https://github.com/Transient-Onlooker/MinimalMP3/releases/latest)

Obtainium에서 직접 추가하려면 앱 추가 화면에 `https://github.com/Transient-Onlooker/MinimalMP3`를 입력합니다. 이전에 CI 디버그 APK를 설치했다면 서명이 달라 릴리스 APK로 전환할 때 기존 앱을 삭제해야 합니다. 앱을 삭제하면 로컬 설정도 지워집니다.

## 기능

- 현재 곡의 앨범 아트, 제목, 아티스트, 재생 위치와 전체 시간 표시
- 긴 제목은 2초 뒤 부드럽게 가로 스크롤
- 재생/일시정지, 이전/다음 곡, ±10초 탐색과 진행 바 드래그
- 진행 바를 드래그하는 동안 선택한 시간을 미리 보여주고 놓으면 해당 위치로 이동
- 음악 앱이 재생 길이를 제공하지 않으면 전체 시간을 `—`로 표시하고 진행 바 비활성화
- 재생 상태에 따라 바뀌는 재생/일시정지 버튼과 터치 피드백
- Spotify 커스텀 동작: 라이브러리 추가·제거, 라디오 시작
- Samsung Music 커스텀 동작: 셔플, 반복
- Melon, Genie, Bugs 커스텀 동작: 셔플, 반복
- YouTube Music 온라인 커스텀 동작: 좋아요, 반복
- 현재 재생 앱 표시와 하단 바로가기 앱 설정
- 설치된 앱의 이름을 검색할 수 있는 앱 서랍과 화면 너비에 맞춘 앱 목록
- 화면 높이에 맞춘 앨범 아트와 콘텐츠 스크롤
- 기본 홈 런처 전환, 앨범 커버 라운딩·화면 유지·Gboard 표시 설정

## 요구 사항

- Android 6.0 (API 23) 이상
- 빌드 환경은 Android SDK 35와 JDK 17을 사용합니다.
- 앱은 Kotlin 2.1.21과 Android View로 작성했으며, 저장소에 포함된 Gradle Wrapper 8.10.2로 빌드합니다.

음악 앱의 현재 곡과 재생 상태를 표시하고 제어하려면 **알림 접근 권한**을 허용해야 합니다. 사용 가능한 재생 제어와 커스텀 동작은 음악 앱이 제공하는 미디어 세션에 따라 달라집니다.

**설정 → 음악 앱 선택**에는 현재 기기에 설치된 실행 가능한 앱이 표시됩니다. 여기서 고른 앱의 미디어 세션을 감지합니다.

## 빌드

`local.properties`에 설치된 Android SDK 위치를 지정합니다. 이 파일은 저장소에 포함하지 않습니다.

```properties
sdk.dir=C\:\\Android\\Sdk
```

그 다음 프로젝트 루트에서 Gradle Wrapper로 빌드합니다.

```powershell
.\gradlew.bat assembleDebug
```

생성된 APK 경로:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 설치 후 설정

1. 앱을 실행하고 홈 화면의 **알림 접근 허용** 안내를 눌러 MinimalMP3의 알림 접근을 켭니다.
2. 하단 **설정**에서 `Player Home을 기본 런처로 사용`을 선택합니다.
3. **설정 → 음악 앱 선택**에서 사용할 앱을 고르고 해당 앱에서 음악을 재생합니다.

## 릴리스

`app/build.gradle`에서 `versionCode`를 올리고 `versionName`을 갱신합니다. 변경을 `main`에 반영한 뒤 `versionName`과 일치하는 `vX.Y.Z` 태그를 푸시하면 GitHub Actions가 앱에 서명하고 GitHub Releases에 APK를 게시합니다.

## 참고

- Spotify가 미디어 세션에 제공하는 앨범 아트 크기에는 서비스 측 제한이 있을 수 있습니다.
- 이 프로젝트는 Spotify 및 Samsung Music과 제휴하거나 보증 관계가 아닙니다.
- 음악 앱별 MediaSession 특수 동작 실기기 조사 결과는 [docs/media-session-research.md](docs/media-session-research.md)에 기록합니다.
