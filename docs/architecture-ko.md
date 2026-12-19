# TowerBot KR 확장 안내

소스는 `app/src/main/java/com/arisa/towerbot`, 단위 테스트는 `app/src/test/java/com/arisa/towerbot` 아래에 있습니다. 설치 식별자 `com.nowstart.towerbot`은 소스 패키지와 별개입니다. 기존 사용자 데이터를 이어받으려면 설치 식별자와 서명 키를 유지하세요.

## 코드 위치

| 변경하려는 부분 | 수정 위치 | 확인할 테스트 |
|---|---|---|
| 저장 설정, 전투 기록, 실행 상태 | core/BotModels.kt | CompatibilityTest |
| 기기 제어와 저장소 인터페이스 | core/BotContracts.kt | BotEngineTest |
| 내장 프리셋 목록과 파일 읽기 | android/BundledPresets.kt | 앱 첫 실행, 보정 관리 |
| 티어별 성장 단계와 전환 기준 | core/growth/GrowthPolicy.kt | GrowthTest |
| 구간별 구매 항목과 가중치 | core/growth/GrowthProfiles.kt | GrowthTest |
| 가격 필터, 체력 경보, 구매 우선순위 | core/growth/PurchasePlanner.kt | GrowthTest |
| 전략별 분당 코인과 최고 웨이브 | core/growth/StrategyResults.kt | GrowthTest |
| 화면별 체력 바와 가격 영역 | core/vision/BattleHud.kt | BattleHudTest |
| 움직이는 보석 | core/vision/FloatingGem.kt | FloatingGemTest |
| JSON 입출력과 검증 | core/preset/PresetCodec.kt | PresetCodecTest |
| 화면별 좌표 변환 | core/preset/PresetScaler.kt | PresetScalerTest |
| 두 기준 화면 사이의 공통 좌표 보간 | core/preset/PresetBlend.kt | PresetBlendTest |
| 첫 실행 프리셋 선택과 기존 보정 보호 | core/preset/AutoPreset.kt | AutoPresetTest |
| 프리셋 선택, 미리보기, 파일 열기 | ui/presets/CalibrationFiles.kt | 에뮬레이터에서 적용과 취소 확인 |
| 전투 진행과 기기 제어 | core/BotEngine.kt, android/BotService.kt | BotEngineTest |
| 전략 비교 실험과 학습 기록 | core/Learner.kt, core/Strategy.kt | CoreTest, BotEngineTest |

## 전략 추가

1. 기존 단계에서 구매 비중만 바꾸려면 GrowthProfiles의 Phase 목록을 수정합니다. 끝 웨이브는 오름차순이며 마지막은 Int.MAX_VALUE입니다. 업그레이드의 저장 식별자는 유지하세요.
2. 새 단계가 필요하면 GrowthStage에 값을 추가하고 GrowthPolicy.select에서 필요한 보정과 과거 전투 기준을 결정합니다. GrowthProfiles.initial과 emergency에서 초기 전략과 위험 시 전략을 지정합니다. 전략 ID는 기록 집계에 쓰이므로 기존 전략과 다른 고유한 이름을 사용합니다.
3. StrategyScreen의 titleId와 세 언어의 strings.xml에 표시 이름을 추가합니다. 화면과 엔진은 같은 GrowthPolicy.default를 사용합니다.
4. 경계 웨이브, 데이터가 없는 티어, 보정 누락, 이전 단계로 복귀하는 경우를 검사합니다. BrainState.forStage는 티어별로 이전 최적 전략을 보관하고 보류 중인 비교 점수는 초기화합니다.

## 화면 추가

- 같은 게임 배치의 다른 크기는 PresetScaler에서 처리합니다. 새 좌표 필드가 생기면 JSON 검증과 변환을 함께 추가하고 원본 크기, 같은 비율, 다른 비율에서 시험합니다.
- HUD 배치가 다른 경우 BattleHud를 구현하고 resolve에서 선택 조건을 추가합니다. 지원하지 않는 화면은 null을 반환해 잘못된 수치가 구매에 반영되지 않게 합니다.
- 원본 프리셋은 assets/presets 아래에 언어코드-너비x높이.json 형식으로 추가합니다. 원본 화면 캡처와 로그인 정보는 저장소에 넣지 않습니다.
- AutoPreset.match는 같은 언어의 원본 중 대상 비율의 바로 위와 아래를 고릅니다. 기준을 더 추가해도 전체 프리셋 조합을 별도로 등록할 필요가 없습니다. PresetBlend는 가까운 쪽 템플릿을 유지하고 같은 역할과 동작을 가진 좌표만 이동합니다.
- 기기에서 보정 관리로 원본을 선택하고 크기와 버튼 위치를 점검합니다. 화면 비율이 달라지면 실제 텍스트와 아이콘 위치가 달라질 수 있습니다.

## 검증

`./gradlew -PallAbis testDebugUnitTest assembleRelease`를 실행합니다. 단위 테스트는 실제 게임을 실행하지 않습니다. 배포된 APK에서 한 판 모드를 선택하면 첫 패배 화면에서 멈춥니다. 기기에서 구매 전후 수치, 체력 급감 시 대응, 저장된 결과를 확인하세요. 기기별 레이아웃과 OCR 결과는 단위 테스트만으로 보장되지 않습니다.
