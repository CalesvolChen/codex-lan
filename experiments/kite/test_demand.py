"""Offline checks with synthetic data. Pass the compiled Java class directory."""
import json
from pathlib import Path
import sys
import unittest

from demand import replay


class DemandTest(unittest.TestCase):
    rows = json.loads(Path(__file__).with_name("sample.json").read_bytes())["rows"]

    def test_skip_reuse_and_isolation(self):
        result = replay(self.rows, ["下面做什么？", "航空航天？", "配色怎么定？", "配色怎么定？"], classes)
        self.assertEqual(result["decisions"], ["skip", "miss", "add", "reuse"])
        self.assertNotIn("深蓝", result["base"])
        self.assertEqual(result["demand"].count("深蓝"), 1)
        other = replay(self.rows[-2:], ["配色怎么定？"], classes)
        self.assertEqual(other["base"], other["demand"])

    def test_limit(self):
        topics = ["天空颜色", "河流长度", "花园面积", "房屋高度", "风力等级", "历史年份", "星球质量"]
        older = [dict(question=q, answer="样例") for q in topics]
        result = replay(older + self.rows[-2:], topics, classes)
        self.assertEqual(result["decisions"], ["add"] * 6 + ["limit"])


if __name__ == "__main__":
    classes = sys.argv.pop()
    unittest.main()
