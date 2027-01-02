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
Gradle 8.11.1 배포본의 SHA-256을 고정했습니다. gradlew와 wrapper JAR의 출처는 [Gradle v8.11.1](https://github.com/gradle/gradle/tree/v8.11.1)이며 Apache 2.0 고지는 GRADLE-LICENSE.txt에 있습니다. 기존 앱 소스는 포함하지 않았습니다.

## CI

공통 빌드는 [GitOps PR 697](https://github.com/now-start/gitops/pull/697)의 커밋으로 고정했습니다. 병합 후 검토된 커밋으로 갱신할 수 있습니다.
서명과 배포는 연결하지 않았습니다. 기존 키를 가져오지 마세요.
