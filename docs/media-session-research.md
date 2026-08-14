# MediaSession 특수 동작 조사

MinimalMP3가 음악 앱의 `PlaybackState.CustomAction`을 통해 직접 호출할 수 있는 동작을 실기기에서 조사한 기록이다. 앱 화면에 기능이 존재하더라도 MediaSession에 노출되지 않으면 이 런처에서는 일반적인 방식으로 호출할 수 없다.

## 조사 환경

- 조사일: 2026-08-14
- 기기: LG V30 (`joan`)
- OS: LineageOS 22.2 / Android 15 (API 35)
- 조사 방법: 실제 곡 또는 로컬 음원 재생 중 `adb shell dumpsys media_session`의 `PlaybackState.custom actions` 확인
- 결제, 무료 체험 가입 및 신규 유료 구독은 진행하지 않음

## 확인 결과

| 앱 | 패키지 / 버전 | 재생 조건 | 확인된 CustomAction | 판정 |
|---|---|---|---|---|
| Melon | `com.iloen.melon` 6.24.1.1 | 로그인 없이 미리듣기 재생 | `Shuffle Off`, `Repeat Off` | 셔플·반복 직접 호출 가능 |
| Genie | `com.ktmusic.geniemusic` 06.01.04 | 로그인 없이 미리듣기 재생 | `순서대로 재생`, `반복 해제` | 셔플·반복 직접 호출 가능 |
| Bugs | `com.neowiz.android.bugs` 5.07.06 | 로그인 없이 미리듣기 재생 | `셔플`, `리피트` | 셔플·반복 직접 호출 가능 |
| YouTube Music | `com.google.android.apps.youtube.music` 9.31.51 | 기기 로컬 MP3 재생 | `셔플 사용 안함`, `반복 사용 안함` | 로컬 재생의 셔플·반복 직접 호출 가능. 온라인 세션은 외부 로그로 4개 액션 확인 |
| YouTube | `com.google.android.youtube` 21.32.4 | 일반 영상 정상 재생 | 없음 | MediaSession 특수 동작 없음 |
| SoundCloud | `com.soundcloud.android` 2026.08.05-release | 로그인 전 | 없음, 세션 오류 `Please sign in to SoundCloud` | 로그인 후 재검증 필요 |
| Apple Music | `com.apple.android.music` 6.5.1 | 미구독 상태 | 없음, 세션 상태 `NONE` | 구독 계정 재생 후 재검증 필요 |

### 앱 화면에는 있지만 CustomAction으로 확인되지 않은 기능

- Melon: 좋아요, 믹스업, 플레이리스트 추가
- Genie: 좋아요, AI DJ, 가사 및 가사 구간 반복
- Bugs: 좋아요, 플레이리스트 추가, Favorite 관련 기능
- 일반 YouTube: 좋아요, 싫어요, 나중에 보기, 자동재생

위 기능들은 이번 재생 세션의 `CustomAction` 목록에 없었다. 별도의 공식 Intent, 위젯 리시버 또는 앱 전용 API가 확인되지 않는 한 MediaSession 방식으로 구현하지 않는다.

## YouTube 및 YouTube Music 추가 확인

### 일반 YouTube

일반 영상을 전면에서 재생했을 때:

- 상태: `PLAYING`
- CustomAction: 없음

홈으로 이동했을 때 현재 계정/지역 설정에서는 PiP로 전환되지 않고 세션이 `STOPPED`가 되었으며, CustomAction은 계속 비어 있었다. Premium 백그라운드 재생에서는 재검증이 필요하지만, 현재 확인된 범위에서는 특수 버튼을 제공할 근거가 없다.

### YouTube Music

현재 지역에서는 온라인 재생이 Premium으로 제한되어 로컬 MP3로만 MediaSession을 확인했다. 온라인 좋아요·싫어요는 아직 CustomAction으로 확인하지 못했다.

다만 설치된 공식 앱의 manifest에는 다음 위젯용 브로드캐스트 액션과 수신기가 등록되어 있다.

```text
com.google.android.youtube.music.pendingintent.controller_widget_like
com.google.android.youtube.music.pendingintent.controller_widget_dislike
com.google.android.youtube.music.pendingintent.controller_widget_play
com.google.android.youtube.music.pendingintent.controller_widget_pause
com.google.android.youtube.music.pendingintent.controller_widget_previous
com.google.android.youtube.music.pendingintent.controller_widget_next
com.google.android.youtube.music.pendingintent.controller_widget_replay
```

수신기:

```text
com.google.android.apps.youtube.music/.player.widget.base.PendingIntentReceiver
```

이 경로는 MediaSession CustomAction이 아니며 앱 버전에 종속될 수 있다. Premium 온라인 재생 중 좋아요·싫어요의 상태 동기화와 실제 호출 성공 여부를 별도로 시험한 뒤에만 구현한다.

## 온라인 재생 자료 조사

### YouTube Music: 온라인 세션 액션 확인

오픈소스 프로젝트의 Android 로그에 `com.google.android.apps.youtube.music` 온라인 재생 세션의 실제 `PlaybackState`가 포함되어 있다. 해당 세션에는 다음 네 CustomAction이 기록되어 있다.

```text
シャッフル（オフ）  # 셔플 끔
高く評価           # 좋아요
リピート（オフ）    # 반복 끔
低く評価           # 싫어요
```

출처: [react-native-video issue #4106의 MediaRemoteController 로그](https://github.com/TheWidlarzGroup/react-native-video/issues/4106)

따라서 YouTube Music 온라인 재생에서는 `셔플`, `좋아요`, `반복`, `싫어요`를 특수 버튼 후보로 취급할 수 있다. 다만 외부 로그의 앱 버전과 현재 설치 버전 9.31.51이 같다는 보장은 없으므로, 이름 별칭을 유연하게 처리하고 현재 Premium 세션에서 최종 회귀 시험한다.

### Apple Music: 버튼 존재, CustomAction 여부 미확정

Apple은 Android의 Now Playing 화면에서 즐겨찾기를 지원한다고 공식 안내한다. Android 알림/미디어 컨트롤에 즐겨찾기와 셔플 아이콘이 표시된다는 사용자 사례도 확인된다.

- [Apple 지원: Android에서 Apple Music 즐겨찾기](https://support.apple.com/en-la/111118)
- [Android 알림에 favorite와 shuffle이 표시된 사례](https://www.reddit.com/r/AppleMusic/comments/1kzg23h)

그러나 현재 찾은 온라인 자료에는 `dumpsys media_session` 또는 `PlaybackState.CustomAction` 원문이 없다. Android 13 이상에서는 알림 버튼이 Media3 `Player` 상태나 세션의 custom layout에서 만들어질 수도 있어, 알림에 버튼이 보인다는 사실만으로 기존 `PlaybackState.CustomAction` 호출 가능성을 확정할 수 없다. 구독 계정 실재생 덤프 전까지 미확정으로 유지한다.

### SoundCloud: CustomAction 근거 없음

SoundCloud 공식 문서로 Android 앱의 셔플·반복 기능 자체는 확인된다. 하지만 검색된 자료에서 SoundCloud 온라인 재생 세션의 `PlaybackState.CustomAction` 덤프는 찾지 못했다.

- [SoundCloud 공식 도움말: 셔플 및 반복](https://help.soundcloud.com/hc/en-us/articles/115003449687-Shuffling-and-Repeating-tracks)
- [Android 알림에는 기본 다음·재생 버튼만 보였다는 사례](https://www.reddit.com/r/soundcloud/comments/nvt00j)

현재 설치된 앱도 로그인 전에는 `Please sign in to SoundCloud` 오류와 빈 CustomAction만 반환했다. 좋아요, 리포스트, Station, 셔플, 반복은 로그인 실재생 덤프 전까지 구현 대상으로 확정하지 않는다.

## 구현 시 주의점

- 표시 이름은 앱 언어와 버전에 따라 바뀔 수 있으므로 패키지별 별칭을 허용한다.
- CustomAction 객체의 실제 action ID를 그대로 `sendCustomAction()`에 전달하고, 화면 표시 이름만으로 임의 ID를 만들지 않는다.
- 셔플 및 반복은 현재 상태에 따라 이름과 아이콘이 바뀌므로 액션 목록 갱신을 즉시 반영한다.
- 액션이 하나라도 누락된 앱은 현재 정책대로 특수 버튼 영역 전체를 숨길지, 존재하는 액션만 표시할지 구현 전에 결정한다.
- 로그인/구독 없이 확인하지 못한 앱을 지원 완료로 표시하지 않는다.

## 남은 검증

- YouTube Music Premium 온라인 곡: 외부 로그에서 확인한 좋아요, 싫어요, 셔플, 반복을 현재 앱 버전에서 회귀 시험하고 위젯 브로드캐스트 상태 동기화 확인
- SoundCloud 로그인 재생: 좋아요, 리포스트, Station, 셔플, 반복
- Apple Music 구독 재생: 즐겨찾기, 추천 줄이기, 셔플, 반복, 자동재생
- 각 앱에서 셔플·반복 상태를 전환한 뒤 CustomAction 이름과 아이콘 변화 기록

조사용으로 설치한 앱은 검증이 끝나기 전까지 삭제하지 않는다.
