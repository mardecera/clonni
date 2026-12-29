import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import MagicMock, call, patch

from host.sdk import AndroidSdk


NAME = "cl_" + "ab" * 16
SERIAL = "emulator-5554"
PACKAGE = "org.example.app"


class AndroidSdkTests(unittest.TestCase):
    def setUp(self):
        self.home = Path(self.enterContext(TemporaryDirectory())).resolve()
        self.root = self.home / "Android SDK"
        self.avds = self.home / "avds"
        self.folder = self.avds / f"{NAME}.avd"
        self.enterContext(patch.dict(os.environ, ANDROID_HOME=str(self.root),
                                     ANDROID_AVD_HOME="externo"))
        self.run_tool = self.enterContext(patch("host.sdk.subprocess.run"))
        self.spawn = self.enterContext(patch("host.sdk.subprocess.Popen"))
        self.spawn.return_value.poll.return_value = None
        self.sleep = self.enterContext(patch("host.sdk.time.sleep"))
        self.socket = self.enterContext(patch("host.sdk.socket.socket"))
        self.sdk = AndroidSdk(self.home)
        self.devices = f"List of devices attached\nUSB123\tdevice\n{SERIAL}\tdevice\n"
        self.name = NAME
        self.path = self.folder
        self.commands = []
        self.answers = {}
        self.run_tool.side_effect = self.respond

    def make_avd(self):
        self.folder.mkdir(parents=True)
        (self.folder / "config.ini").touch()
        (self.avds / f"{NAME}.ini").write_text(f"path={self.folder}\n", encoding="utf-8")

    def respond(self, argv, **kwargs):
        self.assertIsInstance(argv, list)
        self.assertFalse(kwargs.get("shell"))
        self.assertEqual(kwargs["env"]["ANDROID_AVD_HOME"], str(self.avds))
        self.commands.append(argv[1:])
        if argv[1:] == ["devices"]:
            text = self.devices
        elif argv[3:] == ["emu", "avd", "name"]:
            text = f"{self.name}\nOK\n"
        elif argv[3:] == ["emu", "avd", "path"]:
            text = f"{self.path}\nOK\n"
        elif argv[1:3] == ["create", "avd"]:
            self.make_avd()
            text = ""
        else:
            key = argv[3] if argv[1] == "-s" else argv[1]
            if key in ("shell", "emu"):
                key = argv[4]
            text = self.answers[key].pop(0)
        return subprocess.CompletedProcess(argv, 0, text, "")

    def test_inspect_apk_selects_newest_numeric_version_and_label(self):
        for version in ("36.9.0", "36.10.0", "37.0.0-rc1"):
            folder = self.root / "build-tools" / version
            folder.mkdir(parents=True)
            (folder / "aapt2.exe").touch()
        self.answers["dump"] = [
            f"package: name='{PACKAGE}' versionCode='1'\napplication-label:'Mi aplicación'\n",
            f"package: name='{PACKAGE}' versionCode='1'\napplication: label='Contador' icon=''\n",
            "package: name='bad;cmd'\n",
        ]
        apk = self.home / "Mi aplicación.apk"
        self.assertEqual(self.sdk.inspect_apk(apk), (PACKAGE, "Mi aplicación"))
        argv = self.run_tool.call_args.args[0]
        self.assertEqual(Path(argv[0]).parent.name, "36.10.0")
        self.assertEqual(argv[1:], ["dump", "badging", str(apk)])
        self.assertEqual(self.sdk.inspect_apk(apk), (PACKAGE, "Contador"))
        with self.assertRaises(RuntimeError):
            self.sdk.inspect_apk(apk)

    def test_running_rediscovers_serial_without_cached_state(self):
        self.assertEqual(AndroidSdk(self.home).running(NAME), SERIAL)
        self.assertIn(["-s", SERIAL, "emu", "avd", "name"], self.commands)
        self.assertIn(["-s", SERIAL, "emu", "avd", "path"], self.commands)
        self.assertFalse(any("USB123" in args for args in self.commands))

    def test_wrong_name_is_ignored_even_at_previous_port(self):
        self.assertEqual(self.sdk.running(NAME), SERIAL)
        self.name = "cl_control"
        self.path = self.avds / "cl_control.avd"
        self.assertIsNone(self.sdk.running(NAME))
        self.sdk.stop(NAME)
        self.assertFalse(any("kill" in args for args in self.commands))

    def test_same_name_different_home_cannot_be_modified(self):
        self.make_avd()
        self.path = self.home / "externo" / f"{NAME}.avd"
        self.assertIsNone(self.sdk.running(NAME))
        self.sdk.stop(NAME)
        with self.assertRaises(RuntimeError):
            self.sdk.install(SERIAL, self.home / "app.apk")
        self.assertFalse(any("kill" in args or "install" in args for args in self.commands))

    def test_foreign_ini_rejected_before_launch(self):
        self.devices = ""
        self.make_avd()
        (self.avds / f"{NAME}.ini").write_text(f"path={self.home / 'externo'}\n", encoding="utf-8")
        with self.assertRaises(RuntimeError):
            self.sdk.start(NAME)
        self.spawn.assert_not_called()
        self.assertNotIn("create", [args[0] for args in self.commands])

    def test_start_skips_registered_port_and_busy_adb_port(self):
        self.devices = f"{SERIAL}\toffline\n"
        self.name = "otro"
        console, busy, free, adb = [MagicMock() for _ in range(4)]
        busy.__enter__.return_value.bind.side_effect = OSError("ocupado")
        self.socket.side_effect = [console, busy, free, adb]

        def launched(*args, **kwargs):
            self.name = NAME
            return self.spawn.return_value

        self.spawn.side_effect = launched
        self.answers = {"getprop": ["0", "1", "1"], "pm": ["", "package:/system/framework/framework-res.apk"],
                        "input": [""], "wm": [""]}
        self.assertEqual(self.sdk.start(NAME), "emulator-5558")
        busy.__enter__.return_value.bind.assert_called_once_with(("127.0.0.1", 5557))
        self.assertEqual(self.sleep.call_count, 2)
        create = next(args for args in self.commands if args[0] == "create")
        self.assertIn("system-images;android-36;google_apis_playstore;x86_64", create)
        argv = self.spawn.call_args.args[0]
        self.assertEqual(argv[1:], ["-avd", NAME, "-port", "5558", "-memory", "2048", "-no-snapshot"])
        self.assertEqual(self.spawn.call_args.kwargs["env"]["ANDROID_AVD_HOME"], str(self.avds))
        self.assertEqual(os.environ["ANDROID_AVD_HOME"], "externo")
        self.assertEqual(self.commands[-1][3:], ["wm", "dismiss-keyguard"])

    def test_wrong_avd_claims_port_during_start(self):
        self.devices = ""
        self.name = "externo"
        with self.assertRaisesRegex(RuntimeError, "no corresponde"):
            self.sdk.start(NAME)
        self.assertFalse(any("shell" in args or "kill" in args for args in self.commands))

    def test_reuses_running_avd_and_waits_for_android(self):
        self.answers = {"getprop": ["1"], "pm": ["package:/system/framework/framework-res.apk"],
                        "input": [""], "wm": [""]}
        self.assertEqual(self.sdk.start(NAME), SERIAL)
        self.spawn.assert_not_called()
        self.assertIn(["-s", SERIAL, "shell", "getprop", "sys.boot_completed"], self.commands)
        self.assertIn(["-s", SERIAL, "shell", "pm", "path", "android"], self.commands)

    def test_install_requires_success_and_uses_replace(self):
        self.answers["install"] = ["Performing Streamed Install\nSuccess\n", "Failure [INVALID_APK]"]
        apk = self.home / "app con espacios.apk"
        self.sdk.install(SERIAL, apk)
        self.assertEqual(self.commands[-1], ["-s", SERIAL, "install", "-r", str(apk)])
        with self.assertRaisesRegex(RuntimeError, "INVALID_APK"):
            self.sdk.install(SERIAL, apk)

    def test_launch_waits_for_resumed_package(self):
        self.answers = {
            "cmd": [f"priority=0\n{PACKAGE}/.MainActivity\n"],
            "am": ["Status: ok\nComplete\n"],
            "dumpsys": [f"topResumedActivity=ActivityRecord{{x u0 {PACKAGE}.other/.Main}}\n",
                        f"  topResumedActivity=ActivityRecord{{x u0 {PACKAGE}/.Home t10}}\n"],
        }
        self.sdk.launch(SERIAL, PACKAGE)
        resolve = next(args for args in self.commands if "resolve-activity" in args)
        self.assertIn("android.intent.action.MAIN", resolve)
        self.assertIn("android.intent.category.LAUNCHER", resolve)
        start = next(args for args in self.commands if "am" in args)
        self.assertEqual(start[3:6], ["am", "start", "-W"])
        self.assertEqual(start[-2:], ["-n", f"{PACKAGE}/.MainActivity"])
        self.sleep.assert_called_once()

    def test_launch_times_out_if_only_in_history(self):
        self.answers = {"cmd": [f"{PACKAGE}/.Main"], "am": ["Status: ok"],
                        "dumpsys": [f"Hist #0: ActivityRecord{{x u0 {PACKAGE}/.Main}}"]}
        with patch("host.sdk.time.monotonic", side_effect=[0, 1, 21]):
            with self.assertRaisesRegex(RuntimeError, "primer plano"):
                self.sdk.launch(SERIAL, PACKAGE)

    def test_stop_rechecks_name_immediately_before_kill(self):
        with patch.object(self.sdk, "_identity", side_effect=[NAME, "cl_control"]):
            with self.assertRaises(RuntimeError):
                self.sdk.stop(NAME)
        self.assertFalse(any("kill" in args for args in self.commands))

    def test_stop_waits_for_disconnect_and_ports(self):
        self.answers["kill"] = ["OK\n"]
        with patch.object(self.sdk, "_devices", side_effect=[[SERIAL], [SERIAL], [], []]), \
             patch("host.sdk._ports_free", side_effect=[False, True]) as ports:
            self.sdk.stop(NAME)
        self.assertEqual(self.commands[-1], ["-s", SERIAL, "emu", "kill"])
        self.assertEqual(ports.call_args_list, [call(5554), call(5554)])
        self.assertEqual(self.sleep.call_count, 2)

    def test_untrusted_identifiers_do_not_reach_processes(self):
        with self.assertRaises(RuntimeError):
            self.sdk.start("../cl_control")
        with self.assertRaises(RuntimeError):
            self.sdk.adb("USB123", "get-state")
        with self.assertRaises(RuntimeError):
            self.sdk.launch(SERIAL, "app; reboot")
        self.run_tool.assert_not_called()
        self.spawn.assert_not_called()

    def test_adb_returns_stdout_and_translates_failures(self):
        self.answers["get-state"] = ["device\n"]
        self.assertEqual(self.sdk.adb(SERIAL, "get-state", timeout=7), "device\n")
        self.assertEqual(self.run_tool.call_args.kwargs["timeout"], 7)
        self.run_tool.side_effect = None
        self.run_tool.return_value = subprocess.CompletedProcess([], 1, "", "offline")
        with self.assertRaisesRegex(RuntimeError, "offline"):
            self.sdk.adb(SERIAL, "get-state")
        self.run_tool.side_effect = subprocess.TimeoutExpired("adb", 5)
        with self.assertRaises(RuntimeError):
            self.sdk.adb(SERIAL, "get-state")
