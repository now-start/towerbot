import json
from pathlib import Path
import shutil
import tempfile
import unittest

from compare import DATA, compare


class ComparisonTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.target = Path(tmp.name) / 'candidate'
        shutil.copytree(DATA, self.target)
        self.file = self.target / 'workshop.json'

    def test_hash_and_field_delta(self):
        report = compare(DATA, self.target)
        self.assertEqual(report['from'], report['to'])
        self.assertFalse(report['enumMismatch'])
        data = json.loads(self.file.read_text())
        row = data['upgrades'][0]
        row['ko'] += '수정'
        self.file.write_text(json.dumps(data))
        report = compare(DATA, self.target)
        self.assertNotEqual(report['from'], report['to'])
        self.assertEqual(report['changedFields'], {row['id']: ['ko']})

    def test_duplicate_key_and_missing_files(self):
        self.file.write_text('{"schemaVersion":1,"schemaVersion":1}')
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            compare(DATA, self.target)
        self.file.unlink()
        with self.assertRaisesRegex(ValueError, 'incomplete'):
            compare(DATA, self.target)

    def test_reject_unexpected_json_like_device(self):
        (self.target / "metadata.json").write_text('{"schemaVersion":1}')
        with self.assertRaisesRegex(ValueError, "unexpected"):
            compare(DATA, self.target)

    def test_wrong_tab_flags_mismatch(self):
        data = json.loads(self.file.read_text())
        next(row for row in data['upgrades'] if row['id'] == 'DANO')['tab'] = 'UTILITY'
        self.file.write_text(json.dumps(data))
        self.assertEqual(compare(DATA, self.target)['enumMismatch'], ['DANO'])
