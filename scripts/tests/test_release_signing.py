import base64
import os
from pathlib import Path
import stat
import subprocess
import tempfile
import unittest


SCRIPT = Path(__file__).resolve().parents[1] / "prepare-release-signing.sh"
NAMES = ("LOCALDEX_KEYSTORE_BASE64", "LOCALDEX_KEYSTORE_PASSWORD", "LOCALDEX_KEY_ALIAS", "LOCALDEX_KEY_PASSWORD")


class ReleaseSigningSetupTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="localdex-signing-test-")
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.output = self.root / "github-output"
        self.env = {k: v for k, v in os.environ.items() if k not in (*NAMES, "REQUIRE_RELEASE_SIGNING")}
        self.env.update(RUNNER_TEMP=str(self.root), GITHUB_OUTPUT=str(self.output))

    def run_setup(self, **values):
        return subprocess.run(["bash", str(SCRIPT)], env={**self.env, **values}, capture_output=True, text=True, timeout=5)

    def test_no_credentials_allows_an_explicitly_unsigned_build(self):
        result = self.run_setup()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.output.read_text(), "configured=false\n")
        self.assertFalse((self.root / "localdex-release.jks").exists())

    def test_publication_without_credentials_is_rejected(self):
        result = self.run_setup(REQUIRE_RELEASE_SIGNING="true")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Release signing credentials are required", result.stderr)
        self.assertFalse(self.output.exists())

    def test_partial_credentials_are_rejected_without_logging_values(self):
        result = self.run_setup(LOCALDEX_KEYSTORE_PASSWORD="fixture-secret-never-log")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Incomplete release signing configuration", result.stderr)
        self.assertNotIn("fixture-secret-never-log", result.stdout + result.stderr)
        self.assertFalse(self.output.exists())

    def test_configured_keystore_is_private_and_outputs_only_its_path(self):
        result = self.run_setup(
            LOCALDEX_KEYSTORE_BASE64=base64.b64encode(b"test-keystore-bytes").decode(),
            LOCALDEX_KEYSTORE_PASSWORD="fixture-store-password",
            LOCALDEX_KEY_ALIAS="fixture-alias",
            LOCALDEX_KEY_PASSWORD="fixture-key-password",
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        store = self.root / "localdex-release.jks"
        self.assertEqual(store.read_bytes(), b"test-keystore-bytes")
        self.assertEqual(stat.S_IMODE(store.stat().st_mode), 0o600)
        self.assertEqual(self.output.read_text(), f"configured=true\nkeystore_path={store}\n")
        self.assertNotIn("password", result.stdout + result.stderr + self.output.read_text())

    def test_bad_base64_is_rejected_and_the_partial_file_is_removed(self):
        result = self.run_setup(
            LOCALDEX_KEYSTORE_BASE64="not valid base64!!!",
            LOCALDEX_KEYSTORE_PASSWORD="fixture-store-password",
            LOCALDEX_KEY_ALIAS="fixture-alias",
            LOCALDEX_KEY_PASSWORD="fixture-key-password",
        )
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Invalid base64 keystore", result.stderr)
        self.assertFalse((self.root / "localdex-release.jks").exists())
        self.assertFalse(self.output.exists())


if __name__ == "__main__":
    unittest.main()
