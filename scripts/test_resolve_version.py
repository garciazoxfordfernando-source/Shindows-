#!/usr/bin/env python3
"""Unit tests for deterministic Skindows versioning (no Android SDK required)."""

from __future__ import annotations

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

from resolve_version import load_version_properties, resolve_version


def _git(cwd: Path, *args: str, env_extra: dict[str, str] | None = None) -> str:
    env = os.environ.copy()
    env.update(
        {
            "GIT_AUTHOR_NAME": "Skindows Test",
            "GIT_AUTHOR_EMAIL": "test@example.com",
            "GIT_COMMITTER_NAME": "Skindows Test",
            "GIT_COMMITTER_EMAIL": "test@example.com",
        }
    )
    if env_extra:
        env.update(env_extra)
    return subprocess.run(
        ["git", *args],
        cwd=str(cwd),
        check=True,
        capture_output=True,
        text=True,
        env=env,
    ).stdout.strip()


def _init_repo_with_commits(repo: Path, count: int) -> list[str]:
    _git(repo, "init", "-b", "main")
    props = repo / "version.properties"
    props.write_text(
        "VERSION_MAJOR=1\nVERSION_MINOR=2\nVERSION_PATCH=3\nVERSION_CODE_BASE=100\n",
        encoding="utf-8",
    )
    shas: list[str] = []
    for i in range(1, count + 1):
        (repo / f"file_{i}.txt").write_text(f"update {i}\n", encoding="utf-8")
        _git(repo, "add", ".")
        stamp = f"2026-12-0{i}T12:00:00Z"
        _git(
            repo,
            "commit",
            "-m",
            f"commit {i}",
            env_extra={"GIT_AUTHOR_DATE": stamp, "GIT_COMMITTER_DATE": stamp},
        )
        shas.append(_git(repo, "rev-parse", "HEAD"))
    return shas


class ResolveVersionTest(unittest.TestCase):
    def test_sequential_commits_increment_version_code_without_duplicates(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            _init_repo_with_commits(repo, 3)
            v3 = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="ci",
                build_number="10",
                run_attempt="1",
                require_git_history=True,
            )
            self.assertEqual(v3["version_code"], 103)
            self.assertTrue(str(v3["version_name"]).startswith("1.2.3-build.3+"))

            (repo / "file_4.txt").write_text("update 4\n", encoding="utf-8")
            _git(repo, "add", ".")
            _git(
                repo,
                "commit",
                "-m",
                "commit 4",
                env_extra={
                    "GIT_AUTHOR_DATE": "2026-12-04T12:00:00Z",
                    "GIT_COMMITTER_DATE": "2026-12-04T12:00:00Z",
                },
            )
            v4 = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="ci",
                build_number="11",
                run_attempt="1",
                require_git_history=True,
            )
            self.assertEqual(v4["version_code"], 104)
            self.assertGreater(v4["version_code"], v3["version_code"])
            self.assertNotEqual(v4["artifact_name"], v3["artifact_name"])

    def test_retry_and_parallel_ci_release_do_not_double_increment(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            _init_repo_with_commits(repo, 2)
            attempt1 = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="ci",
                build_number="7",
                run_attempt="1",
                require_git_history=True,
            )
            attempt2 = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="ci",
                build_number="7",
                run_attempt="2",
                require_git_history=True,
            )
            rel = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="release",
                tag="v1.2.3",
                build_number="1",
                run_attempt="1",
                require_git_history=True,
            )
            # Same commit => exact same versionCode & commit_date_utc (zero double increment!)
            self.assertEqual(attempt1["version_code"], attempt2["version_code"])
            self.assertEqual(attempt1["version_name"], attempt2["version_name"])
            self.assertEqual(attempt1["commit_date_utc"], attempt2["commit_date_utc"])
            self.assertEqual(attempt1["version_code"], rel["version_code"])
            self.assertEqual(rel["version_name"], "1.2.3")
            self.assertFalse(rel["is_prerelease"])
            # Artifact name differentiates retry attempt without overwriting attempt 1
            self.assertNotEqual(attempt1["artifact_name"], attempt2["artifact_name"])

    def test_release_tag_validation_and_prerelease_detection(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            _init_repo_with_commits(repo, 2)
            rc = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="release",
                tag="v1.3.0-rc.1",
                require_git_history=True,
            )
            self.assertTrue(rc["is_prerelease"])
            self.assertEqual(rc["version_name"], "1.3.0-rc.1")

            with self.assertRaises(ValueError):
                resolve_version(
                    repo_dir=repo,
                    props_path=repo / "version.properties",
                    mode="release",
                    tag="1.3.0",  # missing leading 'v'
                    require_git_history=True,
                )

            with self.assertRaises(ValueError):
                resolve_version(
                    repo_dir=repo,
                    props_path=repo / "version.properties",
                    mode="release",
                    tag="v1.2.2",  # lower than version.properties 1.2.3
                    require_git_history=True,
                )

    def test_rejects_non_monotonic_version_code(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            _init_repo_with_commits(repo, 2)
            with self.assertRaises(ValueError):
                resolve_version(
                    repo_dir=repo,
                    props_path=repo / "version.properties",
                    mode="release",
                    tag="v1.2.3",
                    previous_release_version_code=102,
                    require_git_history=True,
                )

    def test_rejects_shallow_clone_in_ci_mode(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            origin = Path(tmp) / "origin"
            shallow = Path(tmp) / "shallow"
            origin.mkdir()
            _init_repo_with_commits(origin, 3)
            _git(Path(tmp), "clone", "--depth", "1", f"file://{origin}", str(shallow))
            with self.assertRaises(ValueError):
                resolve_version(
                    repo_dir=shallow,
                    props_path=shallow / "version.properties",
                    mode="ci",
                    require_git_history=True,
                )

    def test_pr_mode_formats_semver_and_requires_pr_number(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            _init_repo_with_commits(repo, 2)
            pr = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="pr",
                pr_number=42,
                require_git_history=True,
            )
            self.assertTrue(str(pr["version_name"]).startswith("1.2.3-pr.42.2+"))
            self.assertTrue(pr["is_prerelease"])
            with self.assertRaises(ValueError):
                resolve_version(
                    repo_dir=repo,
                    props_path=repo / "version.properties",
                    mode="pr",
                    require_git_history=True,
                )

    def test_local_fallback_without_git_and_missing_props(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            props = root / "version.properties"
            props.write_text(
                "VERSION_MAJOR=1\nVERSION_MINOR=0\nVERSION_PATCH=0\nVERSION_CODE_BASE=100\n",
                encoding="utf-8",
            )
            local = resolve_version(
                repo_dir=root,
                props_path=props,
                mode="local",
                require_git_history=False,
            )
            self.assertEqual(local["version_code"], 100)
            self.assertEqual(local["version_name"], "1.0.0")
            self.assertEqual(local["git_sha"], "local")

            with self.assertRaises(ValueError):
                resolve_version(
                    repo_dir=root,
                    props_path=props,
                    mode="ci",
                    require_git_history=True,
                )

            with self.assertRaises(ValueError):
                load_version_properties(root / "nonexistent.properties")

    def test_auto_release_mode_generates_unique_monotonic_semver_tag(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            _init_repo_with_commits(repo, 3)
            r1 = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="auto-release",
                build_number="12",
                run_attempt="1",
                require_git_history=True,
            )
            r1_retry = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="auto-release",
                build_number="12",
                run_attempt="2",
                require_git_history=True,
            )
            # base 1.2.3 + 3 commits => versionName 1.2.6, tag v1.2.6, versionCode 103
            self.assertEqual(r1["version_code"], 103)
            self.assertEqual(r1["version_name"], "1.2.6")
            self.assertEqual(r1["tag"], "v1.2.6")
            self.assertFalse(r1["is_prerelease"])
            # Retrying the same commit yields exact same versionCode, versionName, and tag
            self.assertEqual(r1["version_code"], r1_retry["version_code"])
            self.assertEqual(r1["version_name"], r1_retry["version_name"])
            self.assertEqual(r1["tag"], r1_retry["tag"])

            # Next commit increments both versionCode and tag monotonically
            (repo / "file_4.txt").write_text("fix: issue\n", encoding="utf-8")
            _git(repo, "add", ".")
            _git(
                repo,
                "commit",
                "-m",
                "fix: crash on drag",
                env_extra={
                    "GIT_AUTHOR_DATE": "2026-12-04T12:00:00Z",
                    "GIT_COMMITTER_DATE": "2026-12-04T12:00:00Z",
                },
            )
            r2 = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="auto-release",
                build_number="13",
                run_attempt="1",
                require_git_history=True,
            )
            self.assertEqual(r2["version_code"], 104)
            self.assertEqual(r2["tag"], "v1.2.7")
            self.assertNotEqual(r1["tag"], r2["tag"])

    def test_generate_release_notes_includes_real_junit_counts_and_changelog(self) -> None:
        from generate_release_notes import render_notes

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            repo = root / "repo"
            junit_dir = root / "junit"
            repo.mkdir()
            junit_dir.mkdir()
            _init_repo_with_commits(repo, 2)
            _git(repo, "tag", "-a", "v1.2.5", "-m", "v1.2.5")
            (repo / "fix.txt").write_text("fix\n", encoding="utf-8")
            _git(repo, "add", ".")
            _git(repo, "commit", "-m", "fix: prevent duplicate broadcast")
            (repo / "feat.txt").write_text("feat\n", encoding="utf-8")
            _git(repo, "add", ".")
            _git(repo, "commit", "-m", "feat: automatic releases")

            (junit_dir / "TEST-Sample.xml").write_text(
                '<testsuite name="com.skindows.SampleTest" tests="12" failures="0" errors="0" skipped="1" time="1.2"/>',
                encoding="utf-8",
            )
            meta = resolve_version(
                repo_dir=repo,
                props_path=repo / "version.properties",
                mode="auto-release",
                build_number="9",
                run_attempt="1",
                require_git_history=True,
            )
            meta["variants"] = [
                {
                    "variant": "debug_nondebuggable",
                    "file": "Skindows-v1.2.7-vc104-debug-nondebuggable.apk",
                    "size_bytes": 13 * 1024 * 1024,
                    "sha256": "deadbeef" * 8,
                }
            ]
            notes = render_notes(
                metadata=meta,
                repo="garciazoxfordfernando-source/Shindows-",
                junit_dir=junit_dir,
                repo_dir=repo,
                python_test_summary="9 aprobadas (0 fallos)",
            )
            self.assertIn("## Skindows v1.2.7", notes)
            self.assertIn("`104`", notes)
            self.assertIn("fix: prevent duplicate broadcast", notes)
            self.assertIn("feat: automatic releases", notes)
            self.assertIn("**12** ejecutadas", notes)
            self.assertIn("Skindows-v1.2.7-vc104-debug-nondebuggable.apk", notes)
            self.assertIn("Source code (zip)", notes)
            self.assertIn("Source code (tar.gz)", notes)


if __name__ == "__main__":
    unittest.main()
