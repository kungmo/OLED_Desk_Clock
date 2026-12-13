# OLED 탁상시계 / OLED Desk Clock

갤럭시 휴대전화와 태블릿에서 화면을 켜 두고 쓰는 안드로이드 탁상시계입니다. Android 9 이상을 지원합니다. Tested on Galaxy S10 5G and Galaxy Tab devices.

## 설치 / Install

[Releases](https://github.com/kungmo/OLED_Desk_Clock/releases)에 설치 APK가 게시되면 버전별로 내려받을 수 있습니다. APK를 받은 뒤 갤럭시에서 파일을 열어 설치합니다. 설치 후에는 **OLED 탁상시계** 아이콘을 누르세요.

When an APK is available in Releases, download it and open it on your Android device. Tap the clock face to change the display settings.

## 기능

- 가로 한 줄 또는 세로 두 줄 시계와 12·24시간제
- 선택형 날짜·요일 표시와 날씨
- 한국어·영어 자동 선택 및 수동 전환
- 화면 켜짐 유지, 글자 위치 이동, 선택형 화면 휴식
- 휴대전화와 태블릿의 화면 크기에 맞춘 배치

날씨를 켜면 도시 검색어 또는 날씨 조회에 사용할 좌표가 Open-Meteo로 전송됩니다. 현재 위치 날씨를 고른 경우에만 앱이 대략적인 위치 권한을 요청합니다. [Open-Meteo](https://open-meteo.com/)

## 소스에서 빌드

Android Studio에서 이 폴더를 엽니다. Gradle 준비, SDK 설정, 갤럭시에서 직접 실행하는 방법은 [설치 안내](INSTALL.md)를 참고하세요.

배포용 APK는 **Build → Generate Signed App Bundle or APK → APK → release**에서 만듭니다. 기존에 만든 배포용 서명 키가 있으면 그 키스토어와 키를 사용합니다. 새 APK는 GitHub의 **Releases**에 버전 태그를 달아 첨부합니다. [Android Studio 서명 가이드](https://developer.android.com/studio/publish/app-signing) · [GitHub 릴리스 안내](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository)
