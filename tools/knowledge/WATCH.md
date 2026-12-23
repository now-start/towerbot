# 공개 자료 변경 감지

`python3 -B tools/knowledge/watch_sources.py --dry-run`은 공식 RSS, Tower Hub의 공방 표, Game Vault의 공방 문서 판, TheTowerSDK 커뮤니티 비용표의 변경 커밋을 출처별로 한 번씩 조회한다. 등록한 네 주소의 공개 GET만 사용한다. 추가 이동, 재시도, 계정 인증, 경로 전송은 하지 않는다. 원문과 작성자 정보는 저장하지 않는다.

- 기본값은 2026년 12월 23일의 `source_digests.json`과 비교하는 읽기 전용 실행이다. 종료 코드 0은 변경 없음 또는 최초 수집, 1은 지문 변경 또는 숫자 검토 필요, 2는 확인 실패를 뜻한다.
- 외부에 전용 파일 경로를 마련해 `--state /tmp/towerbot-source-state.json --save-state`를 지정하면 다음 조회를 위한 지문과 조건부 요청용 ETag를 남긴다. 실패한 출처의 직전 지문은 유지된다. 수치 검토용 공방 표는 매번 새로 받는다. 현지 사용자 디렉터리의 비공개 전용 경로를 권한다.
- `--candidate /path/to/reviewed-folder`는 로컬 후보를 `tools/updates/compare.py`로 먼저 검사한다. 공방 표와 후보의 탭, 영문명, 레벨 상한과 누적 코인 차이를 보고한다. 숫자가 달라진 경우 해당 ID를 실제 기기와 별도 출처에서 교차 검증한다. 지문 변경은 패치 확정이나 수치 신뢰도 보증이 아니다. 이 명령은 자동 다운로드 배포나 데이터 덮어쓰기를 수행하지 않는다.
- 오프라인 테스트는 `python3 -B -m unittest discover -s tools/knowledge`로 실행한다. 조건부 응답, HTTP 오류, 잘못된 표, 숫자 비교, 원문 비저장, 잘못된 상태 파일을 검사한다.
