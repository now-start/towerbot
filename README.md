# TowerBot Next 0.1.0

기존 앱과 분리된 Android 앱의 첫 버전입니다. 시작 화면에 버전과 설치 패키지를 표시합니다.
applicationId와 namespace는 모두 `io.github.nowstart.towerbot`이며 versionCode는 1입니다.
설정·기록 가져오기, 외부 저장소 접근, 네트워크 통신, 설치 및 업데이트 기능이 없습니다.
기존 앱을 삭제하거나 초기화할 필요가 없습니다.

## 빌드와 테스트

JDK 17, Android SDK Command-line Tools, Python 3를 준비하고 ANDROID_HOME을 SDK 경로로 설정합니다.
SDK 사용 조건에 동의한 환경에서 다음 명령을 실행합니다.

```sh
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-35" "build-tools;35.0.0"
python3 -m unittest discover tests
./gradlew --no-daemon lintDebug testDebugUnitTest assembleDebug assembleRelease
```

디버그 APK는 app/build/outputs/apk/debug/app-debug.apk, 서명 전 APK는 app/build/outputs/apk/release/app-release-unsigned.apk에 생성됩니다.
Gradle 8.11.1 배포본의 SHA-256을 고정했습니다. gradlew와 wrapper JAR의 출처는 [Gradle v8.11.1](https://github.com/gradle/gradle/tree/v8.11.1)이며 Apache 2.0 고지는 [gradle/wrapper/LICENSE.txt](gradle/wrapper/LICENSE.txt)에 있습니다. 기존 앱 소스는 포함하지 않았습니다.

## CI

[GitOps 공통 Android CI](https://github.com/now-start/gitops/pull/697)의 병합 커밋을 고정해 main 푸시와 PR에서 빌드합니다.
릴리스 서명과 배포는 연결하지 않았습니다. 수동 실행에서는 디버그 APK로 인증서 지문 파싱을 추가 검증합니다. 기존 키를 가져오지 마세요.

## 이전 프로젝트

[기존 포크](https://github.com/now-start/towerbot-legacy)는 별도 저장소에 보존했습니다.
이전 프로젝트의 MIT 저작권 고지(Copyright (c) 2026 IvanSalas12)는 [LEGACY-MIT.txt](LEGACY-MIT.txt)에 보존했습니다.
이 고지는 기존 프로젝트에 해당합니다. 새 앱에는 해당 앱 소스가 포함되지 않습니다.

### 기존 PC 업데이트 도구 사용 중단

기존 클론의 `tools/deploy/release.py`는 `now-start/towerbot`을 고정 주소로 사용합니다.
현재 이 주소는 새 앱의 저장소입니다. 기존 클론의 배포 스크립트와 과거 문서의 업데이트 명령을 실행하지 마세요.
기존 앱의 기록은 [보존된 릴리스](https://github.com/now-start/towerbot-legacy/releases)에서 확인할 수 있습니다.
새 APK는 기존 앱을 교체하지 않습니다. 기존 앱 데이터 삭제나 마이그레이션도 필요하지 않습니다.
