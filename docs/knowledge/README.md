# 코인 파밍 자료 조사와 검증

2026년 12월 23일 기준 · 데이터 스키마 1 · 한국어 1200×1920 기본 프리셋 기준

**전투 중 캐시로 강화할 수 있는 공방 항목 48개를 대조했다.** 0.5.7의 기존 이름 목록은 33개, 그중 태블릿 프리셋에 버튼 표본이 있는 항목은 27개다. 플레이어가 실제로 해금한 개수는 화면에서 따로 확인해야 한다. 유료 구매, 보석, 스톤, 연구소, 공방 코인 지출은 이 자료로 자동 실행하지 않는다.

| 탭 | 공방 목록 | 0.5.7 태블릿 표본 | 표본에서 빠진 항목 |
|---|---:|---:|---|
| 공격 | 17 | 9 | 다중 발사 2종, 속사 2종, 슈퍼 치명타 2종, 방어구 파괴 2종 |
| 방어 | 18 | 10 | 충격파 2종, 지뢰 3종, 죽음 무시, 벽 2종 |
| 유틸리티 | 13 | 8 | 회복 패키지 3종, 적 레벨 건너뛰기 2종 |

## 자료를 읽는 방법

- [공방 48개](../../app/src/main/assets/knowledge/workshop.json)는 영문 게임명, 앱의 한국어 번역, 탭, 기존 코드와 연결하는 ID, 효과, 기본 상한, 해금 코인, 누적 코인 근삿값을 제공한다. 같은 탭에서 같은 `unlockGroup`은 묶음 해금이므로 비용을 한 번만 센다. 먼저 [Game Vault의 해금 설명](https://the-tower-idle-tower-defense.game-vault.net/wiki/Workshop)을 확인하고 [Tower Hub 공방 총괄표](https://www.tower-hub.com/wiki/workshop)에서 최대 레벨과 표시값을 대조했다. [치명타](https://www.tower-hub.com/wiki/workshop/critical-hits)와 [이자](https://the-tower-idle-tower-defense.game-vault.net/wiki/Interest)는 개별 문서도 확인했다.
- [레벨별 표본 239개](../../app/src/main/assets/knowledge/milestones.json)는 항목별 공개 표에서 처음, 사분위 지점, 마지막 행을 뽑아 중복 레벨을 제거했다. 열 순서는 레벨, 표시 효과, 해당 레벨의 공방 코인 근삿값이다. 대미지·체력·절대 방어 비용은 공개 표의 단위가 누적액과 일관되지 않아 제외했다. 거리당 피해는 배율 표기가 달라 비웠다. `null`은 미확인이고 0으로 해석하지 않는다. 생략된 레벨을 보간해 실제 구매에 사용하지 않는다. 전투 캐시 지출은 해당 장면의 버튼 가격과 구매 단위를 기준으로 기록한다.
- [성장 목록](../../app/src/main/assets/knowledge/growth.json)에는 [공방 강화](https://www.tower-hub.com/wiki/workshop/workshop-upgrades) 18종, [연구](https://www.tower-hub.com/wiki/lab) 230종, [궁극 무기](https://www.tower-hub.com/wiki/uw) 10종과 각 플러스 명칭, [카드](https://www.tower-hub.com/wiki/card) 32종, [봇](https://www.tower-hub.com/wiki/bot) 5종, [가디언 칩](https://www.tower-hub.com/wiki/system/chips) 6종, [모듈](https://www.tower-hub.com/wiki/module/modules) 28종, [부가 효과](https://www.tower-hub.com/wiki/module/sub-module-effects) 76종, [특전](https://www.tower-hub.com/wiki/system/perks) 35종을 정리했다. 탭별 기본 강화 상한과 연구·모듈이 적용된 수치를 분리한다.
- [수집품 표본](../../app/src/main/assets/knowledge/collections.json)은 [유물](https://www.tower-hub.com/wiki/system/relics) 340개와 [이벤트 테마](https://www.tower-hub.com/wiki/system/themes-menu) 141개다. 명칭 확인용이며, 모든 시즌과 상점의 획득 조건이나 보유 배율을 뜻하지 않는다.

코인 표기의 K, M, B, T, q, Q는 각각 10의 3, 6, 9, 12, 15, 18승을 뜻한다. 대소문자를 유지한다. 위키의 수치는 반올림, 버전 차이, 할인 전 값을 포함한다. 모든 레벨의 가격, 미래 업데이트, 미공개 기능과 모든 커뮤니티 게시물을 빠짐없이 확인했다는 의미는 아니다.

## 개발사 변경 기록과 대조한 내용

| 근거 | 파밍 기록에 미치는 영향 |
|---|---|
| [v29 프리셋 개편](https://www.techtreegames.com/post/v29-patch-notes-august-25-2026) 및 [v29.1 연구](https://www.techtreegames.com/post/v29-1-patch-notes-october-13-2026) | 카드뿐 아니라 공방, 봇, 모듈, 가디언 구성이 바뀔 수 있다. Cells 카드는 코인과 다른 목표에 쓰이므로 지표를 분리한다. |
| [신규 모듈 네 개](https://www.techtreegames.com/post/tower-tea-october-26-2026) | [Gilded Sniper](https://www.techtreegames.com/post/tower-tea-september-14-2026)는 코인 수익에 관여한다. [Infinity Threshold](https://www.techtreegames.com/post/tower-tea-october-9-2026) 장착 시 무료 강화가 일부 기본 상한을 넘을 수 있다. 표의 상한만 보고 구매 성공을 판단하지 않는다. |
| [v30 변경 예고](https://www.techtreegames.com/post/v30-patch-notes-preview-december-4-2026)와 [수정 공지](https://www.techtreegames.com/post/v30-0-1-patch-notes-december-14-2026) | 돔과 관련 특전을 목록에 포함했다. 첫 특전 연구 3단계, 금지 연구 9단계, 특전 프리셋을 더한 프리셋 연구 6단계로 보정했다. 구버전 비용은 제외했다. 실제 기기에서 제공 여부를 확인한다. |

## 계정별 실험 순서

1. **기준선 확보.** 티어별로 자동 시작부터 결과 확인까지 완료된 판을 비교한다. 같은 조건에서 총 획득 코인에 3,600을 곱하고 전투와 다음 판 준비에 들어간 총 초로 나눈다. 재개한 판, 기록 오류, 장시간 외부 중단은 분리한다. 짧은 판과 긴 판의 시간당 수익을 단순 평균하지 않는다. [티어별 수익 측정 사례](https://www.reddit.com/r/TheTowerGame/comments/1dafd46)와 [티어 이동 경험](https://www.reddit.com/r/TheTowerGame/comments/1fxqxjp)을 참고했다.
2. **경제와 생존의 전환점.** 웨이브당 현금과 현금 배율로 초반 구매를 앞당긴 뒤 처치당 코인 비중을 높이는 경로를 시험한다. 조기 사망이 많으면 체력·방어율·가시 조합으로 전환하는 시점만 바꿔 대조한다. 지속 시간이 길어져도 시간당 코인이 감소하면 채택하지 않는다.
3. **신규 유틸리티 해금.** [적 레벨 건너뛰기](https://the-tower-idle-tower-defense.game-vault.net/wiki/Enemy_Level_Skip)는 회복 패키지 뒤의 10억 코인 묶음이다. 해금이 확인되면 무료 유틸리티 강화 우선과 기존 구매를 교차 시험한다. 공격 상승 생략은 생존 위주, 체력 상승 생략은 피해 위주 계정에서 먼저 평가하는 가설이다. [커뮤니티 사례](https://www.reddit.com/r/TheTowerGame/comments/1pxgvnt/enemy_level_skip/)만으로 지출하지 않는다.
4. **계정 구성.** 코인, 적 밸런스, 치명타 코인, 웨이브 건너뛰기 등 [카드 조합](https://www.reddit.com/r/TheTowerGame/comments/1rc7s29/top_10_cards_for_farming/)과 [골든 타워·블랙홀·죽음의 파동 동기화](https://www.reddit.com/r/TheTowerGame/comments/1uj3gii/help_regarding_gtbhdw_sync/)는 보유 여부와 연구 상태부터 확인한다. 동일 티어·동일 구성끼리 반복 비교한다. 스톤 투자와 재사용 시간 변경은 추천 대상으로만 둔다.
5. **판정.** 작은 표본에서 최고 기록 한 번으로 승자를 결정하지 않는다. 이전 전략과 후보를 번갈아 돌리고 비교 쌍의 수, 수익 변화, 실패율을 함께 남긴다. 전투마다 특전·이벤트 배율이 달라지면 비교 조건을 갱신한다. 위 실험 순서는 제안이며 이 태블릿에서 이득이 검증된 순위표가 아니다.

## 갱신 절차

개발사 패치 노트와 각 항목의 출처를 다시 대조해 추가·삭제·명칭 변경을 확인한다. 신규 항목은 기존 ID와 구분하고 한국어 캡처로 조작 가능 여부를 별도 검증한다. 데이터 파일의 조사일, 아래 검증기의 기준 개수, 문서의 수치를 함께 갱신한다.

```sh
python3 tools/knowledge/validate.py
```

검증기는 네 파일의 날짜, 식별자, 한국어 리소스, 탭, 해금 묶음, 프리셋, 레벨 표본과 항목 수의 일관성을 검사한다. 네트워크를 사용하지 않으며 실시간 게임 규칙이나 기기 터치 성공을 검증하지 않는다.

## 선택 도구로 전체 레벨 조회 및 내보내기

[TheTowerSDK 공방 데이터](https://github.com/TmRxJD/TheTowerSDK/blob/9a95672578fa064d71ddd54fad2ce5027a310b3a/src/data/workshop/table.json)는 [Effective Paths](https://docs.google.com/spreadsheets/d/1YwZtKP6B4WYhRba5T6APJ1YxKNdfnIGQnprgnxmO7zc)의 도움을 받은 커뮤니티 자료다. 정식 게임 API는 아니다. 아래 독립 실행 도구는 고정된 공개 JSON 한 개를 검증한다. 태블릿의 저장 파일이나 네트워크 트래픽을 읽지 않는다. 앱은 이 파일을 자동으로 내려받지 않는다.

```sh
python3 tools/knowledge/levels.py --check
python3 tools/knowledge/levels.py --id SALUD --level 120
python3 tools/knowledge/levels.py --export workshop-levels.zip
python3 tools/knowledge/levels.py --input table.json --id SALUD --export health.zip
```

- 전체 48개 항목에서 0레벨을 포함한 상태 31,155개와 다음 단계 31,107개를 확인했다. 지정 커밋의 SHA-256이 다르면 읽기를 중단한다. ZIP에는 CSV와 출처, 원본 라이선스, 저작권 고지가 포함된다. 기존 경로를 덮어쓰지 않는다.
- `level`은 현재 단계, `rawValue`는 원자료의 수치다. 일부 단위는 화면 표시와 다르다. `nextBaseCash`와 `nextBaseCoins`는 해당 행의 단일 다음 단계 기준값이다. 최종 레벨에는 다음 비용이 없다. 할인·묶음 구매·무료 강화·전투 시작 레벨이 반영된 실기기 호가와 구분한다.
- `coinTotalCheck`는 각 코인 비용 합과 공개 위키의 반올림된 총액을 대조한다. 47종은 1% 이내였으며, 방어구 파괴 배율(`REND_MULT`)은 위키 약 418.97q와 SDK 약 15.34Q로 달라 `conflict`를 표시한다. 이 수치를 확정 예산에 사용하지 않는다. 일치한 항목도 모든 중간 레벨이나 전투 캐시가 검증됐다는 뜻은 아니다.
