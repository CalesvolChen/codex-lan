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
        older = [dict(question=q, answer=f"样例{i}") for i, q in enumerate(topics)]
        result = replay(older + self.rows[-2:], topics, classes)
        self.assertEqual(result["decisions"].count("add"), 6)
        self.assertEqual(result["decisions"].count("limit"), 1)
        reverse = replay(older + self.rows[-2:], topics[::-1], classes)
        self.assertEqual(result["decisions"], reverse["decisions"][::-1])

    def test_version_and_actions(self):
        rows = [dict(question="发布版本更新", answer="发布版本 2.3.1 使用红色"),
                dict(question="发布版本更新", answer="发布版本 2.4.0 使用绿色"),
                self.rows[-1]]
        result = replay(rows, ["发布版本号？", "请更新发布版本", "把发布版本改成新版"], classes)
        self.assertEqual(result["calls"], 0)
        self.assertNotIn("红色", result["demand"])
        prior = replay(rows, ["发布版本 2.3.1 使用什么颜色？"], classes)
        self.assertIn("红色", prior["demand"])
        absent = replay(rows, ["发布版本 2.3.10 使用什么颜色？"], classes)
        self.assertEqual(absent["base"], absent["demand"])


if __name__ == "__main__":
    classes = sys.argv.pop()
    unittest.main()
