from pathlib import Path
import os
import stat
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[3]
SCRIPT = ROOT / "scripts/ci/gradle_oci_cache.sh"


class GradleOciCacheTest(unittest.TestCase):
    def _make_fake_oras(self, directory: Path, store: Path) -> Path:
        oras = directory / "oras"
        oras.write_text(
            "#!/usr/bin/env python3\n"
            "import os, shutil, sys\n"
            "from pathlib import Path\n"
            f"store = Path({str(store)!r})\n"
            "args = sys.argv[1:]\n"
            "cmd = args[0]\n"
            "if cmd == 'login':\n"
            "    sys.stdin.read()\n"
            "    sys.exit(0)\n"
            "if cmd == 'manifest':\n"
            "    ref = [a for a in args if a.startswith('ghcr.io/')][0]\n"
            "    src = store / ref.replace('/', '_').replace(':', '_')\n"
            "    sys.exit(0 if src.is_file() else 1)\n"
            "if cmd == 'push':\n"
            "    ref = [a for a in args if a.startswith('ghcr.io/')][0]\n"
            "    src = args[-1].split(':', 1)[0]\n"
            "    dest = store / ref.replace('/', '_').replace(':', '_')\n"
            "    dest.parent.mkdir(parents=True, exist_ok=True)\n"
            "    shutil.copyfile(src, dest)\n"
            "    sys.exit(0)\n"
            "if cmd == 'pull':\n"
            "    out = Path(args[args.index('--output') + 1])\n"
            "    ref = [a for a in args if a.startswith('ghcr.io/')][0]\n"
            "    src = store / ref.replace('/', '_').replace(':', '_')\n"
            "    if not src.is_file():\n"
            "        sys.exit(1)\n"
            "    shutil.copyfile(src, out / 'gradle-deps.tar.zst')\n"
            "    sys.exit(0)\n"
            "sys.exit(2)\n",
            encoding="utf-8",
        )
        oras.chmod(oras.stat().st_mode | stat.S_IXUSR)
        return oras

    def _run(self, *args, env):
        return subprocess.run(
            ["bash", str(SCRIPT), *args],
            cwd=ROOT,
            env=env,
            capture_output=True,
            text=True,
        )

    def test_publish_refused_outside_trusted_main_push(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            oras = self._make_fake_oras(root, root / "store")
            env = {
                **os.environ,
                "GH_TOKEN": "tok",
                "ORAS_BIN": str(oras),
                "GRADLE_USER_HOME": str(root / "gradle"),
                "GITHUB_EVENT_NAME": "pull_request",
                "GITHUB_REF": "refs/pull/999/merge",
            }
            res = self._run("publish", "linux-x64", env=env)
            self.assertNotEqual(0, res.returncode)
            self.assertIn("refused outside refs/heads/main", res.stderr)

    def test_cold_restore_is_nonfatal_and_round_trip_hydrates_only_cache_paths(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            oras = self._make_fake_oras(root, root / "store")
            src_home = root / "src-gradle"
            (src_home / "caches/modules-2/files-2.1/example").mkdir(parents=True)
            (src_home / "caches/modules-2/files-2.1/example/a.jar").write_bytes(b"jar-bytes")
            (src_home / "caches/modules-2/modules-2.lock").write_bytes(b"lock")
            (src_home / "wrapper/dists/gradle-8.13-bin").mkdir(parents=True)
            (src_home / "wrapper/dists/gradle-8.13-bin/ok.txt").write_text("ok", encoding="utf-8")
            (src_home / "caches/build-cache-1").mkdir(parents=True)
            (src_home / "caches/build-cache-1/stale").write_text("skip", encoding="utf-8")

            dst_home = root / "dst-gradle"
            base_env = {
                **os.environ,
                "GH_TOKEN": "tok",
                "ORAS_BIN": str(oras),
                "RUNNER_TEMP": str(root / "runner-temp"),
            }
            (root / "runner-temp").mkdir()

            cold = self._run("restore", "android-utp", env={**base_env, "GRADLE_USER_HOME": str(dst_home)})
            self.assertEqual(0, cold.returncode, cold.stderr)
            self.assertIn("cold miss", cold.stdout)

            pub = self._run(
                "publish",
                "android-utp",
                env={
                    **base_env,
                    "GRADLE_USER_HOME": str(src_home),
                    "GITHUB_EVENT_NAME": "push",
                    "GITHUB_REF": "refs/heads/main",
                },
            )
            self.assertEqual(0, pub.returncode, pub.stderr)
            self.assertIn("published", pub.stdout)

            pub_again = self._run(
                "publish",
                "android-utp",
                env={
                    **base_env,
                    "GRADLE_USER_HOME": str(src_home),
                    "GITHUB_EVENT_NAME": "push",
                    "GITHUB_REF": "refs/heads/main",
                },
            )
            self.assertEqual(0, pub_again.returncode, pub_again.stderr)
            self.assertIn("already published", pub_again.stdout)

            hit = self._run("restore", "android-utp", env={**base_env, "GRADLE_USER_HOME": str(dst_home)})
            self.assertEqual(0, hit.returncode, hit.stderr)
            self.assertIn("hydrated", hit.stdout)
            self.assertEqual(b"jar-bytes", (dst_home / "caches/modules-2/files-2.1/example/a.jar").read_bytes())
            self.assertFalse((dst_home / "caches/modules-2/modules-2.lock").exists())
            self.assertFalse((dst_home / "caches/build-cache-1").exists())
            self.assertEqual("ok", (dst_home / "wrapper/dists/gradle-8.13-bin/ok.txt").read_text(encoding="utf-8"))

    def test_restore_rejects_archives_with_unexpected_or_traversal_members(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            store = root / "store"
            oras = self._make_fake_oras(root, store)
            bad_src = root / "bad"
            (bad_src / "caches/build-cache-1").mkdir(parents=True)
            (bad_src / "caches/build-cache-1/poison").write_text("bad", encoding="utf-8")
            # Compute exact tag via publish dry layout: find digest by running publish on valid then replacing stored blob.
            src_home = root / "src"
            (src_home / "caches/modules-2").mkdir(parents=True)
            (src_home / "caches/modules-2/x").write_text("x", encoding="utf-8")
            env = {
                **os.environ,
                "GH_TOKEN": "tok",
                "ORAS_BIN": str(oras),
                "RUNNER_TEMP": str(root / "rt"),
                "GITHUB_EVENT_NAME": "push",
                "GITHUB_REF": "refs/heads/main",
            }
            (root / "rt").mkdir()
            self.assertEqual(0, self._run("publish", "linux-x64", env={**env, "GRADLE_USER_HOME": str(src_home)}).returncode)
            stored, = list(store.iterdir())
            subprocess.run(["tar", "--zstd", "-cf", str(stored), "-C", str(bad_src), "caches/build-cache-1"], check=True)
            dst = root / "dst"
            res = self._run("restore", "linux-x64", env={**env, "GRADLE_USER_HOME": str(dst)})
            self.assertNotEqual(0, res.returncode)
            self.assertIn("unexpected cache member", res.stderr)
            self.assertFalse((dst / "caches/build-cache-1").exists())


if __name__ == "__main__":
    unittest.main()
