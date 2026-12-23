import json
from pathlib import Path
import tempfile
import unittest
from urllib.error import HTTPError

from watch_sources import coins, numeric_changes, read_state, scan, snapshot, SOURCES

WORKSHOP = [dict(id='DANO', en='Damage', tab='ATTACK', maxLevel=6000, approxTotalCoins='816.09T')]
ROW = ['Damage', 'Attack', '6,000', '71.11M', '816.09T']
TITLE = ['Upgrade', 'Tab', 'Max level', 'Value at max', 'Coins to max']
TABLE = '<table>' + ''.join('<tr><td>' + '</td><td>'.join(r) + '</td></tr>' for r in [TITLE, ROW]) + '</table>'
FEED = ('<rss><channel><item><link>https://www.techtreegames.com/post/sample</link>'
        '<title>Example</title><description>PrivateText</description></item></channel></rss>')
FIXTURES = dict(zip(SOURCES, [FEED, TABLE, '"wgRevisionId":12,"wgPageName":"Workshop"',
                              json.dumps([{'sha': '1' * 40, 'author': 'DoNotStore'}])]))


class WatchTest(unittest.TestCase):
    def test_source_digests_ignore_noise_and_contain_no_source_text(self):
        first, rows, changes = scan({}, WORKSHOP, lambda key, *_: (FIXTURES[key], ''))
        self.assertTrue(all(row[1] == '최초' for row in rows))
        self.assertFalse(changes)
        self.assertNotIn('PrivateText', str(first))
        self.assertNotIn('DoNotStore', str(first))
        updated = FIXTURES.copy()
        updated['공식 공지'] = FEED.replace('Example', 'New')
        updated['공방 위키'] = '<header>new navigation</header>' + TABLE
        next_state, rows, _ = scan(first, WORKSHOP, lambda key, *_: (updated[key], ''))
        self.assertEqual([row[0] for row in rows if row[1] == '변경'], ['공식 공지'])
        self.assertNotEqual(first, next_state)

    def test_changes_in_cap_and_coin_totals(self):
        self.assertEqual(coins('1Q'), coins('1000q'))
        self.assertEqual(numeric_changes(WORKSHOP, [ROW]), [])
        changed = snapshot('공방 위키', TABLE.replace('6,000', '7,000').replace('816.09T', '1q'), WORKSHOP)
        self.assertEqual(len(changed[-1]), 2)
        self.assertIn('7000', changed[-1][0])
        with self.assertRaises(ValueError):
            numeric_changes(WORKSHOP, [ROW, ROW])

    def test_unavailable_sources_preserve_prior_digest(self):
        original, _, _ = scan({}, WORKSHOP, lambda key, *_: (FIXTURES[key], ''))

        def request(name, old, force):
            if name == '공식 공지':
                raise HTTPError('url', 429, 'slow down', None, None)
            if name == '공방 위키':
                return '<html></html>', ''
            return None

        state, rows, _ = scan(original, WORKSHOP, request)
        self.assertEqual(state, original)
        self.assertEqual([row[1] for row in rows], ['확인 실패', '확인 실패', '동일', '동일'])

    def test_refuse_malformed_state_and_external_entities(self):
        with tempfile.TemporaryDirectory() as temp:
            file = Path(temp) / 'bad.json'
            file.write_text('{"other":"value"}')
            with self.assertRaises(ValueError):
                read_state(file)
        with self.assertRaises(ValueError):
            snapshot('공식 공지', '<!DOCTYPE rss>' + FEED, WORKSHOP)
