import importlib.util
import json
import re
from pathlib import Path
import stat
import sys
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("configure", Path(__file__).with_name("configure.py"))
configure = importlib.util.module_from_spec(spec)
spec.loader.exec_module(configure)


class DeploymentConfigurationTest(unittest.TestCase):
    def run_configuration(self, root, release="first", finalize=False):
        arguments = ["configure.py", "--root", str(root), "--ip", "127.0.0.1", "--release", release]
        if finalize:
            arguments.append("--finalize")
        with patch.object(sys, "argv", arguments):
            configure.main()

    def test_generated_credentials_are_private_and_not_replaced_on_update(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.run_configuration(root)
            env = (root / ".env").read_text()
            credentials = (root / "initial-admin.txt").read_text()
            self.assertEqual(stat.S_IMODE((root / ".env").stat().st_mode), 0o600)
            self.assertEqual(stat.S_IMODE((root / "initial-admin.txt").stat().st_mode), 0o600)
            self.run_configuration(root, "second")
            self.assertEqual(env.replace("RELEASE_TAG='first'", "RELEASE_TAG='second'"), (root / ".env").read_text())
            self.assertEqual(credentials, (root / "initial-admin.txt").read_text())

    def test_finalize_removes_bootstrap_secret_and_keeps_it_disabled(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.run_configuration(root)
            self.run_configuration(root, finalize=True)
            env = (root / ".env").read_text()
            self.assertIn("ADMIN_BOOTSTRAP_ENABLED='false'", env)
            self.assertIn("ADMIN_BOOTSTRAP_PASSWORD=''", env)
            self.run_configuration(root, "next")
            self.assertEqual(env.replace("RELEASE_TAG='first'", "RELEASE_TAG='next'"), (root / ".env").read_text())

    def test_bootstrap_password_obeys_the_application_character_rule(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.run_configuration(root)
            password_line = next(line for line in (root / "initial-admin.txt").read_text().splitlines() if line.startswith("Password: "))
            password = password_line.removeprefix("Password: ")
            self.assertIsNotNone(re.fullmatch(r"[A-Za-z0-9#&_]{12,128}", password))
            self.assertEqual(len(password), 48)

    def test_imports_only_ai_configuration_and_removes_transfer_file(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            transfer = root / ".ai-config.json"
            transfer.write_text(json.dumps({"AI_API_KEY": "synthetic-test-key", "DB_PASSWORD": "must-not-be-imported"}))
            self.run_configuration(root)
            env = (root / ".env").read_text()
            self.assertIn("AI_API_KEY='synthetic-test-key'", env)
            self.assertNotIn("must-not-be-imported", env)
            self.assertFalse(transfer.exists())

    def test_rejects_configuration_line_injection(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / ".ai-config.json").write_text(json.dumps({"AI_API_KEY": "test\nADMIN_BOOTSTRAP_ENABLED=true"}))
            with self.assertRaises(SystemExit):
                self.run_configuration(root)
            self.assertFalse((root / ".env").exists())


if __name__ == "__main__":
    unittest.main()
