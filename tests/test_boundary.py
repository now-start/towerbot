from pathlib import Path
import unittest
import xml.etree.ElementTree as ET


class BoundaryTest(unittest.TestCase):
    def test_manifest(self):
        root = ET.parse('app/src/main/AndroidManifest.xml').getroot()
        attr = '{http://schemas.android.com/apk/res/android}'
        self.assertEqual([node.tag for node in root], ['application'])
        self.assertNotIn(attr + 'sharedUserId', root.attrib)
        app = root.find('application')
        self.assertEqual(app.get(attr + 'allowBackup'), 'false')
        self.assertEqual([node.tag for node in app], ['activity'])
        self.assertEqual(app.find('activity').get(attr + 'name'), '.MainActivity')

    def test_identity(self):
        gradle = Path('app/build.gradle').read_text()
        for field in ('namespace', 'applicationId'):
            self.assertIn(field + " 'io.github.nowstart.towerbot'", gradle)
        self.assertIn("versionName '0.1.0'", gradle)
        self.assertIn("versionCode 1", gradle)
