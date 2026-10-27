import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import HTTPError, URLError


spec = importlib.util.spec_from_file_location("check_ai_connection", Path(__file__).with_name("check-ai-connection.py"))
checker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checker)


class Response(io.BytesIO):
    status = 200


class ConnectionCheckTest(unittest.TestCase):
    def setUp(self):
        self.config = {"AI_BASE_URL": "https://api.river.ai/v1/", "AI_API_KEY": "test-only-secret",
                       "AI_MODEL": "deepseek-ai/DeepSeek-V4.1-Flash-1017"}

    def run_check(self, content=None, error=None):
        output = io.StringIO()
        with patch.object(checker, "open_request", side_effect=error,
                          return_value=Response(content or b"")) as opened, contextlib.redirect_stdout(output):
            result = checker.check(self.config)
        text = output.getvalue()
        self.assertNotIn("test-only-secret", text)
        self.assertNotIn("private-upstream-body", text)
        return result, text, opened

    def test_request_and_valid_stream(self):
        body = b'data: {"choices":[{"delta":{"content":"OK"},"finish_reason":"stop"}]}\n\ndata: [DONE]\n\n'
        result, text, opened = self.run_check(body)
        self.assertEqual(0, result)
        request = opened.call_args.args[0]
        self.assertEqual("https://api.river.ai/v1/chat/completions", request.full_url)
        self.assertEqual("POST", request.method)
        self.assertEqual("Bearer test-only-secret", request.get_header("Authorization"))
        payload = json.loads(request.data)
        self.assertEqual("Reply only OK.", payload["messages"][0]["content"])
        self.assertEqual(self.config["AI_MODEL"], payload["model"])
        self.assertTrue(payload["stream"])

    def test_missing_key_checks_authentication_without_sending_bearer(self):
        self.config["AI_API_KEY"] = ""
        error = HTTPError("https://api.river.ai/v1/chat/completions", 401, "unauthorized", {}, io.BytesIO())
        result, text, opened = self.run_check(error=error)
        self.assertEqual(2, result)
        self.assertIn("401", text)
        self.assertIn("AI_API_KEY", text)
        self.assertIsNone(opened.call_args.args[0].get_header("Authorization"))

    def test_auth_failure_redacts_response(self):
        error = HTTPError("https://api.river.ai/v1/chat/completions", 403, "test-only-secret", {},
                          io.BytesIO(b"private-upstream-body"))
        result, text, _ = self.run_check(error=error)
        self.assertEqual(1, result)
        self.assertIn("403", text)

    def test_invalid_empty_truncated_and_error_streams_fail(self):
        for body in [b'data: {"choices":[{"delta":{"content":"partial"}}]}\n\n',
                     b'data: [DONE]\n\n', b'data: not-json\n\n',
                     b'data: {"error":{"message":"test-only-secret private-upstream-body"}}\n\n',
                     b'data: {"choices":[{"delta":{"content":"partial"},"finish_reason":"length"}]}\n\ndata: [DONE]\n\n']:
            with self.subTest(body=body):
                self.assertEqual(1, self.run_check(body)[0])

    def test_network_failure_is_explicit(self):
        result, text, _ = self.run_check(error=URLError("test-only-secret"))
        self.assertEqual(1, result)
        self.assertIn("连接失败", text)

    def test_dotenv_and_environment_precedence(self):
        with tempfile.TemporaryDirectory() as folder, patch.dict(os.environ, {}, clear=True):
            env_file = Path(folder) / ".env"
            env_file.write_text('AI_API_KEY="dotenv#key" # comment\nAI_MODEL=dotenv-model\nDB_PASSWORD=unrelated\n')
            self.assertEqual("dotenv#key", checker.load_config(env_file)["AI_API_KEY"])
            os.environ["AI_API_KEY"] = "environment-key"
            self.assertEqual("environment-key", checker.load_config(env_file)["AI_API_KEY"])
            os.environ["AI_API_KEY"] = ""
            self.assertEqual("", checker.load_config(env_file)["AI_API_KEY"])

    def test_invalid_url_or_config_fails_without_printing_values(self):
        with tempfile.TemporaryDirectory() as folder, patch.dict(os.environ, {}, clear=True):
            env_file = Path(folder) / ".env"
            for config in ['AI_BASE_URL=https://user:secret@example.test/v1', 'AI_BASE_URL=https://example.test/v1?key=secret',
                           'AI_API_KEY="unterminated', 'AI_BASE_URL=']:
                env_file.write_text(config)
                with self.subTest(config=config), self.assertRaises(ValueError):
                    checker.load_config(env_file)

    def test_redirect_does_not_forward_authentication(self):
        self.assertIsNone(checker.NoRedirect().redirect_request(None, None, 302, "Found", {}, "https://other.test"))


if __name__ == "__main__":
    unittest.main()
