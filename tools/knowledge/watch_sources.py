"""Read four public sources and compare a candidate without uploading or patching files.

Default is a dry run. State contains digests and optional conditional HTTP validators only.
"""
import argparse
from datetime import datetime, timezone
from decimal import Decimal
from hashlib import sha256
from html.parser import HTMLParser
import json
from pathlib import Path
import re
import sys
from urllib.error import HTTPError
from urllib.request import build_opener, HTTPRedirectHandler, Request
from xml.etree.ElementTree import fromstring, ParseError

HERE = Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(HERE.parent / 'updates'))
from compare import compare, inspect, DATA  # noqa: E402

SOURCES = {
    '공식 공지': 'https://www.techtreegames.com/blog-feed.xml',
    '공방 위키': 'https://www.tower-hub.com/wiki/workshop',
    '공방 문서 편집': 'https://the-tower-idle-tower-defense.game-vault.net/wiki/Workshop',
    '커뮤니티 비용표': 'https://api.github.com/repos/TmRxJD/TheTowerSDK/commits?path=src/data/workshop/table.json&per_page=1',
}
LIMIT = 1_500_000
PIN = HERE / 'source_digests.json'


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def fetch(name, old, force=False):
    headers = {'User-Agent': 'TowerBot-source-watch/1.2'}
    tag = old.get('etag', '')
    if not force and re.fullmatch(r'(?:W/)?"[a-f0-9]{16,64}"', tag):
        headers['If-None-Match'] = tag
    req = Request(SOURCES[name], headers=headers)
    try:
        with build_opener(NoRedirect).open(req, timeout=12) as response:
            if response.status != 200:
                raise ValueError('unexpected HTTP status')
            body = response.read(LIMIT + 1)
            if len(body) > LIMIT:
                raise ValueError('response too large')
            return body.decode('utf-8'), response.headers.get('ETag', '')
    except HTTPError as exc:
        exc.close()
        if exc.code == 304 and 'If-None-Match' in headers:
            return None
        raise


class FirstTable(HTMLParser):
    def __init__(self):
        super().__init__()
        self.rows = []
        self.active = self.done = False
        self.cell = None

    def handle_starttag(self, tag, attrs):
        if tag == 'table' and not self.done:
            self.active = True
        if self.active:
            if tag == 'tr':
                self.rows.append([])
            if tag in ('th', 'td'):
                self.cell = []

    def handle_data(self, data):
        if self.cell is not None:
            self.cell.append(data)

    def handle_endtag(self, tag):
        if self.active and tag in ('th', 'td'):
            self.rows[-1].append(' '.join(''.join(self.cell).split()))
            self.cell = None
        if self.active and tag == 'table':
            self.active = False
            self.done = True


def coins(value):
    match = re.fullmatch(r'(\d+(?:\.\d+)?)([KMBTqQ]?)', value)
    if not match:
        raise ValueError('invalid coin suffix')
    return Decimal(match[1]) * 1000 ** (' KMBTqQ'.index(match[2]) if match[2] else 0)


def numeric_changes(upgrades, rows):
    """Never use a source-provided string as a catalog ID or report text."""
    table = {}
    for en, tab, level, _, total in rows:
        if en in table or not re.fullmatch(r'\d{1,3}(?:,\d{3})*|\d+', level):
            raise ValueError('invalid workshop row')
        cap, amount = int(level.replace(',', '')), coins(total)
        if not 1 <= cap <= 1_000_000 or amount <= 0:
            raise ValueError('number outside bounds')
        table[en] = tab.upper(), cap, amount
    changes = []
    for item in upgrades:
        key = item['id']
        if item['en'] not in table:
            changes.append(f'{key} 영문명 확인 필요')
            continue
        tab, cap, total = table.pop(item['en'])
        if tab != item['tab']:
            changes.append(f'{key} 탭 불일치')
        if cap != item['maxLevel']:
            changes.append(f"{key} 상한 {item['maxLevel']} → {cap}")
        known = coins(item['approxTotalCoins'])
        if known != total:
            changes.append(f'{key} 누적 코인 {known:f} → {total:f}')
    if table:
        changes.append(f'미등록 항목 {len(table)}개')
    return changes


def snapshot(name, body, upgrades):
    changes = []
    if name == '공식 공지':
        if re.search('<!DOCTYPE|<!ENTITY', body, re.I):
            raise ValueError('unsupported feed')
        entries = fromstring(body).findall('./channel/item')
        value = sorted((e.findtext('link'), e.findtext('pubDate'), e.findtext('title'),
                        e.findtext('description')) for e in entries)
        if not value or any(not x[0].startswith('https://www.techtreegames.com/post/') for x in value):
            raise ValueError('unexpected RSS feed')
        note = f'RSS 공지 {len(value)}건'
    elif name == '공방 위키':
        parser = FirstTable()
        parser.feed(body)
        if not parser.done or parser.rows[0] != ['Upgrade', 'Tab', 'Max level', 'Value at max', 'Coins to max']:
            raise ValueError('unexpected table')
        value = sorted(parser.rows[1:])
        if not value:
            raise ValueError('empty table')
        changes = numeric_changes(upgrades, value)
        note = f'공방 {len(value)}종, 검토 {len(changes)}건'
    elif name == '공방 문서 편집':
        match = re.search(r'"wgRevisionId"\s*:\s*(\d+)', body)
        if not match or '"wgPageName":"Workshop"' not in body:
            raise ValueError('missing workshop revision')
        value = int(match[1])
        note = f'문서 판 {value}'
    elif name == '커뮤니티 비용표':
        value = json.loads(body)[0]['sha']
        if not re.fullmatch('[a-f0-9]{40}', value):
            raise ValueError('invalid commit')
        note = '비용표 변경 커밋 ' + value[:8]
    else:
        raise ValueError('unknown source')
    digest = sha256(json.dumps(value, ensure_ascii=False).encode()).hexdigest()
    return digest, note, changes


def scan(old, catalog, request=fetch, force=False):
    state, rows, differences = {}, [], []
    for name in SOURCES:
        prior = old.get(name, {})
        try:
            result = request(name, prior, force or name == '공방 위키')
            if result is None:
                if not prior.get('digest'):
                    raise ValueError('no baseline')
                state[name] = prior
                rows.append((name, '동일', 'HTTP 304'))
                continue
            digest, note, changes = snapshot(name, result[0], catalog)
            state[name] = {'digest': digest}
            if re.fullmatch(r'(?:W/)?"[a-f0-9]{16,64}"', result[1] or ''):
                state[name]['etag'] = result[1]
            status = '최초' if not prior else '동일' if digest == prior['digest'] else '변경'
            rows.append((name, status, note))
            differences.extend(changes)
        except (OSError, ValueError, KeyError, IndexError, TypeError, AttributeError, ParseError) as error:
            if isinstance(error, HTTPError):
                error.close()
            if prior:
                state[name] = prior
            reason = f'HTTP {error.code}' if isinstance(error, HTTPError) else type(error).__name__
            rows.append((name, '확인 실패', reason))
    return state, rows, differences


def read_state(path):
    if not path.exists():
        return {}
    state = json.loads(path.read_text(encoding='utf8'))
    if not isinstance(state, dict) or set(state) - SOURCES.keys():
        raise ValueError('invalid state file')
    for item in state.values():
        if not isinstance(item, dict) or item.keys() - {'digest', 'etag'} or not re.fullmatch(
                r'[a-f0-9]{64}', str(item.get('digest', ''))):
            raise ValueError('invalid state entry')
        if 'etag' in item and not re.fullmatch(r'(?:W/)?"[a-f0-9]{16,64}"', str(item['etag'])):
            raise ValueError('invalid etag')
    return state


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--candidate', type=Path, help='local reviewed folder, validated by tools/updates/compare.py')
    cli.add_argument('--state', type=Path, default=PIN)
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument('--dry-run', action='store_true', help='default, no state writes')
    mode.add_argument('--save-state', action='store_true', help='requires explicit local --state outside packaged files')
    args = cli.parse_args()
    if args.save_state and (args.state.resolve().is_relative_to(HERE.parents[1]) or args.state.is_symlink()):
        cli.error('use an external state file')
    old = read_state(args.state)
    candidate = args.candidate or DATA
    diff = compare(DATA, candidate)
    bad = diff['removed'] or diff['enumMismatch'] or diff['dateRegressed']
    if args.candidate and bad:
        cli.error('candidate rejected by tools/updates/compare.py')
    catalog = inspect(candidate)[1]['workshop.json']['upgrades']
    state, rows, changes = scan(old, catalog, force=False)
    print('# 게임 자료 변경 확인\n')
    print(datetime.now(timezone.utc).strftime('%Y-%m-%d %H:%M UTC'), '·', '로컬 상태 갱신' if args.save_state else '읽기 전용')
    print('\n| 출처 | 이전 지문 대비 | 확인 내용 |\n|---|---|---|')
    for name, status, note in rows:
        print(f'| [{name}]({SOURCES[name]}) | {status} | {note} |')
    print('\n## 공방 수치 검토\n')
    if any(name == '공방 위키' and status == '확인 실패' for name, status, _ in rows):
        print('표를 확인하지 못해 수치 비교를 보류합니다.')
    else:
        print('\n'.join('- ' + change for change in changes) or '상한과 공방 누적 코인이 기준표와 일치합니다.')
    print('\n공식 공지, 위키, 커뮤니티의 변경 여부를 구분했습니다. 게임과 앱의 값은 수정하지 않았습니다.')
    if args.candidate:
        print(f"\n로컬 후보에서 변경된 파일 {len(diff['changedFiles'])}개")
    if args.save_state:
        args.state.write_text(json.dumps(state, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    if any(status == '확인 실패' for _, status, _ in rows):
        return 2
    return int(bool(changes) or any(status == '변경' for _, status, _ in rows))


if __name__ == '__main__':
    sys.exit(main())
