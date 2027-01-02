# TowerBot Next 0.1.0

기존 앱과 분리된 Android 앱의 첫 버전입니다. 수동 입력 예시로 앱 내부 SQLite 저장과 복구를 검증합니다.
applicationId와 namespace는 모두 `io.github.nowstart.towerbot`이며 versionCode는 1입니다.
설정·기록 가져오기, 외부 저장소 접근, 네트워크 통신, 설치 및 업데이트 기능이 없습니다.
기존 앱을 삭제하거나 초기화할 필요가 없습니다.

[앱 설계도와 첫 구현 계획](docs/architecture.md) · [그림 크게 보기](docs/architecture.svg)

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

## 기존 PC 업데이트 도구 사용 중단

기존 클론의 `tools/deploy/release.py`는 이제 새 앱이 사용하는 주소를 가리킵니다. 기존 스크립트와 과거 문서의 업데이트 명령을 실행하지 마세요.
[읽기 전용 보관소](https://github.com/now-start/towerbot-legacy)에서 [기존 릴리스](https://github.com/now-start/towerbot-legacy/releases)를 확인할 수 있습니다.
