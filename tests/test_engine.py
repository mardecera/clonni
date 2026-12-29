import http.client
import json
import tempfile
import threading
import unittest
from contextlib import closing
from pathlib import Path
from unittest.mock import Mock

from host.api import LocalApi
from host.engine import Engine


class EngineTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.home = Path(temp.name)
        self.sdk = Mock()
        self.sdk.inspect_apk.return_value = "dev.demo", "Demo"
        self.sdk.running.return_value = None
        self.sdk.start.return_value = "emulator-5562"
        self.engine = Engine(self.home, self.sdk)
        self.addCleanup(lambda: self.engine.close())
        apk = self.home / "demo.apk"
        apk.write_bytes(b"test")
        self.app_id = self.engine.register(apk)
        self.assertEqual(self.engine.register(apk), self.app_id)

    def test_persist_and_recover(self):
        key = self.engine.create(self.app_id, "Ana")
        self.engine.submit(key, "open").result()
        self.sdk.launch.assert_called_once_with("emulator-5562", "dev.demo")
        self.engine.close()
        self.sdk.running.return_value = "emulator-5564"
        self.engine = Engine(self.home, self.sdk)
        self.sdk.running.assert_called_with("cl_" + key)
        [row] = self.engine.state()["instances"]
        self.assertEqual((row["name"], row["serial"], row["status"]),
                         ("Ana", "emulator-5564", "running"))
        self.engine.submit(key, "stop").result()
        self.sdk.stop.assert_called_once_with("cl_" + key)
        self.assertEqual(self.engine.state()["instances"][0]["status"], "stopped")

    def test_launch_failure_not_reported_as_open(self):
        key = self.engine.create(self.app_id, "A")
        self.sdk.launch.side_effect = RuntimeError("No llegó a primer plano")
        with self.assertLogs(level="ERROR"):
            self.engine.submit(key, "open").result()
        [row] = self.engine.state()["instances"]
        self.assertEqual(row["status"], "error")
        self.assertIn("primer plano", row["error"])
        self.sdk.launch.side_effect = None
        self.engine.submit(key, "open").result()
        self.assertEqual(self.engine.state()["instances"][0]["status"], "running")

    def test_duplicate_action_is_rejected(self):
        key = self.engine.create(self.app_id, "B")
        resume = threading.Event()
        self.sdk.start.side_effect = lambda name: resume.wait(3) and "emulator-5558"
        job = self.engine.submit(key, "open")
        try:
            with self.assertRaises(ValueError):
                self.engine.submit(key, "stop")
        finally:
            resume.set()
        job.result()

    def test_open_running_app_does_not_reinstall_and_external_shutdown_is_detected(self):
        key = self.engine.create(self.app_id, "Equipo")
        self.engine.submit(key, "open").result()
        self.engine.submit(key, "open").result()
        self.sdk.install.assert_called_once()
        self.assertEqual(self.sdk.launch.call_count, 2)
        self.sdk.running.return_value = None
        self.engine.reconcile()
        [row] = self.engine.state()["instances"]
        self.assertEqual((row["status"], row["serial"]), ("stopped", None))

    def test_interrupted_boot_can_be_retried(self):
        key = self.engine.create(self.app_id, "Reinicio")
        self.engine._set(key, "starting")
        self.engine.close()
        self.engine = Engine(self.home, self.sdk)
        self.assertEqual(self.engine.state()["instances"][0]["status"], "error")
        self.engine.submit(key, "open").result()
        self.sdk.start.assert_called_once_with("cl_" + key)

    def test_changed_apk_rejected_before_boot(self):
        key = self.engine.create(self.app_id, "C")
        (self.home / "apks" / f"{self.app_id}.apk").write_bytes(b"changed")
        with self.assertLogs(level="ERROR"):
            self.engine.submit(key, "open").result()
        self.sdk.start.assert_not_called()
        self.assertEqual(self.engine.state()["instances"][0]["status"], "error")

    def test_api_restricts_catalog_and_actions(self):
        with LocalApi(self.engine, port=0) as server:
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()

            def call(method, path, body=None, token=server.token):
                with closing(http.client.HTTPConnection(*server.server_address, timeout=3)) as client:
                    client.request(method, "/v1/" + path, None if body is None else json.dumps(body),
                                   {"Authorization": "Bearer " + token})
                    response = client.getresponse()
                    return response.status, json.load(response)

            try:
                self.assertEqual(call("GET", "state", token="incorrect")[0], 401)
                self.assertEqual(call("GET", "state")[1]["apps"][0]["id"], self.app_id)
                self.assertEqual(call("POST", "instances", {"appId": "../x", "name": "A"})[0], 400)
                body = {"appId": self.app_id, "name": "A"}
                status, data = call("POST", "instances", body)
                self.assertEqual(status, 201)
                self.assertEqual(call("POST", "instances", body)[0], 400)
                path = "instances/" + data["id"]
                self.assertEqual(call("POST", path + "/shell", {})[0], 404)
                self.assertEqual(call("POST", path + "/open", {"serial": "bad"})[0], 404)
                self.assertEqual(call("POST", path + "/open", {})[0], 202)
            finally:
                server.shutdown()
                thread.join()
