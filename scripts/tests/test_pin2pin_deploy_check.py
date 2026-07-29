import os
import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
DEPLOY_CHECK = ROOT / "scripts" / "pin2pin-deploy-check.sh"


class Pin2PinDeployCheckTest(unittest.TestCase):

    def test_checks_the_hashed_javascript_asset_from_the_generated_index(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            temp = Path(temp_dir)
            request_log = temp / "requests.log"
            fake_curl = temp / "curl"
            fake_curl.write_text(
                textwrap.dedent(
                    """\
                    #!/bin/sh
                    for arg in "$@"; do url="$arg"; done
                    printf '%s\\n' "$url" >> "$REQUEST_LOG"
                    case "$url" in
                      */static/pin2pin-v2/index.html)
                        case " $* " in
                          *" --output /dev/null "*) printf '200' ;;
                          *) printf '%s' '<script type="module" src="/pin2pin-v2/assets/pin2pin-ui.release123.js"></script>' ;;
                        esac
                        ;;
                      */static/pin2pin-v2/assets/pin2pin-ui.release123.js) printf '200' ;;
                      */login|*/chip/compare-v2) printf '302' ;;
                      *) printf '404' ;;
                    esac
                    """
                ),
                encoding="utf-8",
            )
            fake_curl.chmod(0o755)

            env = os.environ.copy()
            env["CURL_BIN"] = str(fake_curl)
            env["REQUEST_LOG"] = str(request_log)
            env["PATH"] = "/usr/bin:/bin"
            result = subprocess.run(
                [str(DEPLOY_CHECK), "http://127.0.0.1:8082"],
                cwd=ROOT,
                env=env,
                text=True,
                capture_output=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn(
                "PASS  /static/pin2pin-v2/assets/pin2pin-ui.release123.js",
                result.stdout,
            )
            requests = request_log.read_text(encoding="utf-8")
            self.assertIn("/static/pin2pin-v2/assets/pin2pin-ui.release123.js", requests)
            self.assertNotIn("/static/pin2pin-v2/assets/pin2pin-ui.js\n", requests)


if __name__ == "__main__":
    unittest.main()
