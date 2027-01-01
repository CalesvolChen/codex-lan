"""Exercise the actual CLI with a private PC, fake transports and no physical installs."""
import contextlib
import io
import json
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools/agent"))
import devices as d
import kit


class Bindings(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        gate = patch("device_gate.require_claims")
        gate.start()
        self.addCleanup(gate.stop)
        for ctx in (patch.dict(os.environ, {"LOCALAPPDATA": str(self.root)}),
                    patch.object(d, "command", side_effect=self.adb),
                    patch.object(d, "adb_path", return_value="adb")):
            ctx.start()
            self.addCleanup(ctx.stop)
        self.rows = {11: "test-one", 22: "test-two", 33: "private", 44: "emulator-5554"}
        self.hardware = {v: v for v in self.rows.values()}
        self.market = ""
        self.installs = []
        self.sha = self.build(b"candidate")
        self.on_device = self.sha
        self.pick = {n: device["id"][:12] for n, device in d.scan("adb").items()}

    def build(self, data):
        sha = d.digest(data)
        version = d.ET.parse(d.ROOT / "android/AndroidManifest.xml").getroot()
        prefix = "{http://schemas.android.com/apk/res/android}version"
        self.badging = (f"package: name='lan.codex.mobile' versionCode='{version.get(prefix+'Code')}' "
                        f"versionName='{version.get(prefix+'Name')}'")
        (self.root / "Codex-LAN.apk").write_bytes(data)
        (self.root / "Codex-LAN.sha256").write_text(
            " ".join([version.get(prefix+"Name"), version.get(prefix+"Code"), sha]), encoding="ascii")
        return sha

    def adb(self, exe, *args, **kwargs):
        if Path(exe).name == "aapt2.exe":
            return self.badging
        if exe == "git":
            return "main" if "branch" in args else "https://example.invalid/fork.git"
        self.assertEqual(exe, "adb")
        if args == ("devices", "-l"):
            return "\n".join(f"{s} device product:fake transport_id:{n}" for n, s in self.rows.items())
        self.assertEqual(args[0], "-t")
        n = int(args[1])
        if args[2] == "install":
            self.assertEqual(args[3], "-r")
            self.assertEqual(d.digest(args[4].read_bytes()), self.sha)
            self.installs.append(n)
            return "Success"
        if args[3] == "pm":
            return "package:/data/app/~~random/lan.codex.mobile-ab12==/base.apk"
        if args[3] == "sha256sum":
            return self.on_device.lower() + "  /data/app/base.apk"
        if args[4] == "ro.serialno":
            return self.hardware[self.rows[n]]
        if args[4] == "ro.boot.qemu.avd_name":
            return "Tablet_A"
        return {"ro.product.marketname": self.market, "ro.product.model": "Phone",
                "ro.product.device": "example", "ro.kernel.qemu": "0"}[args[4]]

    def cli(self, *args):
        buf = io.StringIO()
        with patch.object(sys, "argv", ["kit.py", *args]), contextlib.redirect_stdout(buf):
            kit.main()
        return buf.getvalue()

    def setup_profile(self, ordered=True):
        if ordered:
            d.save(d.home() / "policy.json", dict(schema=1, orderedAcceptance=True,
                   acceptedDownloadsOnly=True, publisherRequiresSigning=True))
        self.cli("init", "--test", self.pick[11], "--test", self.pick[22], "--primary", self.pick[33])

    def test_independent_devices_and_policy_switch(self):
        self.setup_profile(False)
        self.deploy(22)
        self.record(22)
        self.deploy(33, "--primary")
        self.assertEqual(d.test_target(33), ("adb", 33))
        self.record(11)
        self.assertFalse((d.home() / "acceptance").exists())
        d.save(d.home() / "policy.json", dict(schema=1, orderedAcceptance=True,
               acceptedDownloadsOnly=True, publisherRequiresSigning=True))
        with self.assertRaises(SystemExit):
            self.deploy(33, "--primary")
        with self.assertRaises(SystemExit):
            d.test_target(33)

    def test_source_publisher_without_android(self):
        with patch.object(d, "official") as git, patch.object(d, "certificate", side_effect=AssertionError):
            self.cli("init", "--maintainer", "--none")
            self.cli("publisher")
            self.assertEqual(git.call_count, 2)
            with self.assertRaises(SystemExit):
                self.deploy(11)

    def test_broken_policy_blocks_deployment(self):
        self.setup_profile()
        d.save(d.home() / "policy.json", {})
        with self.assertRaises(SystemExit):
            self.deploy(33, "--primary")

    def record(self, number, outcome="--passed"):
        self.cli("acceptance", "--transport", str(number), "--dist", str(self.root), "--sha256", self.sha, outcome)

    def deploy(self, n, *options):
        self.cli("deploy", "--dist", str(self.root), "--transport", str(n), "--sha256", self.sha, *options)

    def test_unconfigured_status_is_passive_and_discovery_redacts_serial(self):
        with patch.object(d, "scan", side_effect=AssertionError("Unexpected device scan")):
            status = json.loads(self.cli("devices", "--offline"))
        self.assertFalse(status["configured"])
        self.assertNotIn("online", status)
        self.assertNotIn("choices", status)
        out = self.cli("devices")
        self.assertNotIn("test-one", out)
        self.assertNotIn("private", out)
        report = json.loads(out)
        self.assertEqual(len(report["online"]), 4)
        self.assertNotIn("choices", report)
        self.assertFalse(d.home().exists())
        with self.assertRaises(SystemExit):
            self.cli("init")
        with self.assertRaises(SystemExit):
            d.test_target(11)
        self.cli("init", "--none")
        with self.assertRaises(SystemExit):
            d.test_target(11)
        with self.assertRaises(SystemExit):
            self.setup_profile()
        self.cli("init", "--replace", d.load()[1][:12], "--test", self.pick[44])
        self.assertTrue(d.load()[0]["devices"][0]["emulator"])
        self.assertEqual(d.test_target(44), ("adb", 44))

    def test_registration_does_not_follow_transport(self):
        self.setup_profile()
        self.assertEqual(d.test_target(None, serial="test-one"), ("adb", 11))
        with self.assertRaises(SystemExit):
            d.test_target(33)
        self.rows[11], self.rows[33] = self.rows[33], self.rows[11]
        with self.assertRaises(SystemExit):
            d.test_target(11)
        self.market = "Phone"
        self.assertEqual(d.test_target(33), ("adb", 33))
        self.market = "changed"
        with self.assertRaises(SystemExit):
            d.test_target(33)

    def test_ambiguous_or_missing(self):
        for args in (["--test", self.pick[11], "--test", self.pick[11]],
                     ["--test", self.pick[33], "--primary", self.pick[33]],
                     ["--primary", self.pick[44]], ["--test", "unknown"]):
            with self.assertRaises(SystemExit):
                self.cli("init", *args)
        self.rows[22] = self.rows[11]
        with self.assertRaises(SystemExit):
            d.connections("adb")

    def test_wireless_reconnect_and_duplicate_physical_device(self):
        self.setup_profile()
        self.hardware["new-wireless"] = self.rows.pop(11)
        self.rows[51] = "new-wireless"
        self.assertEqual(d.test_target(51), ("adb", 51))
        self.rows[11] = "test-one"
        with self.assertRaises(SystemExit):
            d.scan("adb")
        self.hardware["new-wireless"] = "unknown"
        with self.assertRaises(SystemExit):
            d.test_target(51)

    def test_order_and_revocation(self):
        self.setup_profile()
        for target in (22, 33, 44):
            with self.assertRaises(SystemExit):
                self.deploy(target)
        self.deploy(11)
        with self.assertRaises(SystemExit):
            self.record(22)
        self.record(11)
        with self.assertRaises(SystemExit):
            self.deploy(33, "--primary")
        self.deploy(22)
        self.record(22)
        self.deploy(33, "--primary")
        self.assertEqual(self.installs, [11, 22, 33])
        self.record(11, "--failed")
        with self.assertRaises(SystemExit):
            self.deploy(33, "--primary")
        with self.assertRaises(SystemExit):
            self.record(22)

    def test_artifacts_and_config_bound(self):
        self.setup_profile()
        self.on_device = "0"*64
        with self.assertRaises(SystemExit):
            self.record(11)
        self.on_device = self.sha
        self.record(11)
        self.record(22)
        profile, rev = d.load()
        d.save(d.home() / "profile.json", dict(profile, sdk="another-sdk"))
        with self.assertRaises(SystemExit):
            self.deploy(33, "--primary")
        d.save(d.home() / "profile.json", profile)
        self.assertEqual(d.load()[1], rev)
        new = self.build(b"same version, other package")
        with self.assertRaises(SystemExit):
            self.deploy(33, "--primary")
        self.sha = new
        with self.assertRaises(SystemExit):
            self.deploy(33, "--primary")
        self.assertFalse(self.installs)

    def test_unrelated_package(self):
        self.setup_profile()
        self.badging = self.badging.replace("lan.codex.mobile", "foreign.package")
        with self.assertRaises(SystemExit):
            self.deploy(11)
        self.assertFalse(self.installs)

    def test_maintainer_checks(self):
        self.setup_profile()
        with self.assertRaises(SystemExit):
            d.official()
        with self.assertRaises(SystemExit):
            self.cli("publisher")
        with patch.object(d, "official") as git, patch.object(d, "certificate", return_value="A"*64), \
                patch.object(d, "signer", return_value="B"*64):
            with self.assertRaises(SystemExit):
                self.cli("init", "--replace", d.load()[1][:12], "--maintainer", "--test", self.pick[11])
            git.assert_called_once()
            self.assertEqual(d.load()[0]["role"], "contributor")

    def test_reconnect_before_install(self):
        self.setup_profile()
        with patch.object(d, "resolve", side_effect=[(11, d.scan("adb")[11]), SystemExit("lost connection")]):
            with self.assertRaises(SystemExit):
                self.deploy(11)
        self.assertFalse(self.installs)


if __name__ == "__main__":
    unittest.main()
