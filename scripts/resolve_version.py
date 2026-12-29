#!/usr/bin/env python3
"""Deterministic, retry-safe semantic versioning resolver for Skindows.

Uses only the Python standard library and works without the Android SDK.
Computes:
  - versionCode = VERSION_CODE_BASE + git commit count (monotonic along main/tags)
  - versionName = strict SemVer 2.0.0 tailored to mode (local, ci, pr, release)
  - reproducible metadata tying every APK to its exact commit, date, and build number
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from typing import Dict, Optional, Tuple

MAX_VERSION_CODE = 2_100_000_000
SEMVER_TAG_RE = re.compile(
    r"^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)"
    r"(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?$"
)
SAFE_SLUG_RE = re.compile(r"[^A-Za-z0-9._-]+")
HEX_SHA_RE = re.compile(r"^[0-9a-fA-F]{7,40}$")
UTC_ISO_RE = re.compile(r"^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$")


def load_version_properties(path: Path) -> Dict[str, int]:
    if not path.is_file():
        raise ValueError(f"version.properties not found: {path}")
    raw: Dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        if "=" not in stripped:
            raise ValueError(f"Malformed line in {path}: {line}")
        key, value = stripped.split("=", 1)
        raw[key.strip()] = value.strip()

    required = ("VERSION_MAJOR", "VERSION_MINOR", "VERSION_PATCH", "VERSION_CODE_BASE")
    props: Dict[str, int] = {}
    for key in required:
        if key not in raw:
            raise ValueError(f"Missing required key {key} in {path}")
        try:
            val = int(raw[key])
        except ValueError as exc:
            raise ValueError(f"Key {key} must be an integer, got: {raw[key]!r}") from exc
        if val < 0:
            raise ValueError(f"Key {key} must be >= 0, got: {val}")
        props[key] = val

    if props["VERSION_CODE_BASE"] < 1:
        raise ValueError(f"VERSION_CODE_BASE must be >= 1, got: {props['VERSION_CODE_BASE']}")
    return props


def _run_git(repo_dir: Path, args: list[str]) -> Optional[str]:
    try:
        proc = subprocess.run(
            ["git", *args],
            cwd=str(repo_dir),
            check=True,
            capture_output=True,
            text=True,
        )
        return proc.stdout.strip()
    except (FileNotFoundError, subprocess.CalledProcessError):
        return None


def _normalize_utc_iso(raw_iso: str) -> str:
    candidate = raw_iso.strip()
    if candidate.endswith("Z"):
        candidate = candidate[:-1] + "+00:00"
    parsed = dt.datetime.fromisoformat(candidate)
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=dt.timezone.utc)
    return parsed.astimezone(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def inspect_git(repo_dir: Path, require_git_history: bool) -> Tuple[bool, int, str, str, str]:
    git_dir = _run_git(repo_dir, ["rev-parse", "--git-dir"])
    if git_dir is None:
        if require_git_history:
            raise ValueError("Git repository is required for reproducible CI/release versioning.")
        return False, 0, "local", "local", "local"

    shallow = _run_git(repo_dir, ["rev-parse", "--is-shallow-repository"])
    if require_git_history and shallow == "true":
        raise ValueError(
            "Shallow git clone detected. Use fetch-depth: 0 so versionCode is deterministic and unique."
        )

    count_raw = _run_git(repo_dir, ["rev-list", "--count", "HEAD"])
    sha = _run_git(repo_dir, ["rev-parse", "HEAD"])
    commit_date_raw = _run_git(repo_dir, ["show", "-s", "--format=%cI", "HEAD"])
    ref_name = _run_git(repo_dir, ["rev-parse", "--abbrev-ref", "HEAD"]) or "HEAD"

    if not count_raw or not sha or not commit_date_raw:
        if require_git_history:
            raise ValueError("Could not read git commit count, SHA, or commit date.")
        return False, 0, "local", "local", ref_name

    commit_count = int(count_raw)
    if commit_count < 1:
        raise ValueError(f"Expected commit_count >= 1, got {commit_count}")
    return True, commit_count, sha.lower(), _normalize_utc_iso(commit_date_raw), ref_name


def sanitize_slug(value: str) -> str:
    cleaned = value.replace("+", "-")
    cleaned = SAFE_SLUG_RE.sub("-", cleaned).strip(".-")
    return cleaned or "0"


def resolve_version(
    *,
    repo_dir: Path,
    props_path: Path,
    mode: str,
    tag: Optional[str] = None,
    pr_number: Optional[int] = None,
    build_number: Optional[str] = None,
    run_attempt: Optional[str] = None,
    require_git_history: bool = False,
    previous_release_version_code: Optional[int] = None,
    commit_count_override: Optional[int] = None,
    git_sha_override: Optional[str] = None,
    commit_date_override: Optional[str] = None,
    git_ref_override: Optional[str] = None,
) -> Dict[str, object]:
    if mode not in ("local", "ci", "pr", "release", "auto-release"):
        raise ValueError(f"Unsupported mode: {mode}")

    props = load_version_properties(props_path)
    base_major = props["VERSION_MAJOR"]
    base_minor = props["VERSION_MINOR"]
    base_patch = props["VERSION_PATCH"]
    version_code_base = props["VERSION_CODE_BASE"]
    semver_base = f"{base_major}.{base_minor}.{base_patch}"

    has_git, commit_count, git_sha, commit_date_utc, git_ref = inspect_git(
        repo_dir, require_git_history=(require_git_history and commit_count_override is None)
    )

    if commit_count_override is not None:
        if commit_count_override < 0:
            raise ValueError(f"commit_count must be >= 0, got {commit_count_override}")
        commit_count = commit_count_override
        has_git = commit_count > 0
    if git_sha_override is not None:
        if not HEX_SHA_RE.match(git_sha_override):
            raise ValueError(f"Invalid git SHA override: {git_sha_override!r}")
        git_sha = git_sha_override.lower()
    if commit_date_override is not None:
        if not UTC_ISO_RE.match(commit_date_override):
            raise ValueError(f"commit_date_override must be UTC ISO-8601 (YYYY-MM-DDTHH:MM:SSZ)")
        commit_date_utc = commit_date_override
    if git_ref_override is not None:
        git_ref = git_ref_override

    version_code = version_code_base + commit_count
    if version_code < 1 or version_code > MAX_VERSION_CODE:
        raise ValueError(f"Computed versionCode out of valid Android range: {version_code}")

    if previous_release_version_code is not None and version_code <= previous_release_version_code:
        raise ValueError(
            f"Non-monotonic versionCode: computed {version_code} <= previous release {previous_release_version_code}. "
            "Add new commits or raise VERSION_CODE_BASE in version.properties."
        )

    short_sha = git_sha[:7] if git_sha != "local" else "local"
    eff_build_number = (build_number or os.environ.get("GITHUB_RUN_NUMBER") or "0").strip()
    eff_run_attempt = (run_attempt or os.environ.get("GITHUB_RUN_ATTEMPT") or "1").strip()
    if not eff_build_number.isdigit() or not eff_run_attempt.isdigit():
        raise ValueError(
            f"build_number and run_attempt must be numeric, got {eff_build_number!r} / {eff_run_attempt!r}"
        )

    is_prerelease = False
    resolved_tag = tag or ""
    if mode == "release":
        if not tag:
            raise ValueError("--tag is required in release mode")
        match = SEMVER_TAG_RE.match(tag)
        if not match:
            raise ValueError(
                f"Invalid SemVer release tag: {tag!r}. Expected format vMAJOR.MINOR.PATCH[-prerelease]."
            )
        t_major, t_minor, t_patch = int(match.group(1)), int(match.group(2)), int(match.group(3))
        prerelease = match.group(4)
        if (t_major, t_minor, t_patch) < (base_major, base_minor, base_patch):
            raise ValueError(
                f"Release tag {tag} is lower than version.properties base {semver_base}"
            )
        version_name = tag[1:]
        is_prerelease = prerelease is not None
        git_ref = f"refs/tags/{tag}"
        resolved_tag = tag
    elif mode == "auto-release":
        if commit_count < 1:
            raise ValueError("auto-release mode requires at least 1 commit in git history")
        auto_patch = base_patch + commit_count
        version_name = f"{base_major}.{base_minor}.{auto_patch}"
        resolved_tag = f"v{version_name}"
        is_prerelease = False
        git_ref = f"refs/tags/{resolved_tag}"
    elif mode == "pr":
        if pr_number is None or pr_number < 1:
            raise ValueError("--pr-number (>= 1) is required in pr mode")
        version_name = f"{semver_base}-pr.{pr_number}.{commit_count}+{short_sha}"
        is_prerelease = True
    elif mode == "ci":
        version_name = f"{semver_base}-build.{commit_count}+{short_sha}"
        is_prerelease = True
    else:
        version_name = f"{semver_base}+{short_sha}" if has_git else semver_base

    version_name_slug = sanitize_slug(version_name)
    artifact_name = (
        f"skindows-v{version_name_slug}-vc{version_code}-{short_sha}"
        f"-run{eff_build_number}-a{eff_run_attempt}"
    )
    workflow_timestamp = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    return {
        "mode": mode,
        "app_name": "Skindows",
        "application_id": "com.skindows.freeform",
        "semver_base": semver_base,
        "version_major": base_major,
        "version_minor": base_minor,
        "version_patch": base_patch,
        "version_code_base": version_code_base,
        "commit_count": commit_count,
        "version_code": version_code,
        "version_name": version_name,
        "version_name_slug": version_name_slug,
        "is_prerelease": is_prerelease,
        "git_sha": git_sha,
        "git_short_sha": short_sha,
        "git_ref": git_ref,
        "commit_date_utc": commit_date_utc,
        "workflow_build_timestamp_utc": workflow_timestamp,
        "build_number": eff_build_number,
        "run_attempt": eff_run_attempt,
        "artifact_name": artifact_name,
        "tag": resolved_tag,
    }


def write_github_output(path: Path, data: Dict[str, object]) -> None:
    lines = []
    for key, value in data.items():
        if isinstance(value, bool):
            serialized = "true" if value else "false"
        else:
            serialized = str(value)
        if "\n" in serialized or "\r" in serialized:
            raise ValueError(f"Unexpected newline in output value for {key}")
        lines.append(f"{key}={serialized}")
    with path.open("a", encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Resolve deterministic Skindows version metadata.")
    parser.add_argument("--repo-dir", type=Path, default=Path("."), help="Repository root directory")
    parser.add_argument(
        "--props", type=Path, default=Path("version.properties"), help="Path to version.properties"
    )
    parser.add_argument(
        "--mode",
        choices=("local", "ci", "pr", "release", "auto-release"),
        default="local",
        help="Versioning mode",
    )
    parser.add_argument("--tag", default=None, help="SemVer tag (required for release mode)")
    parser.add_argument("--pr-number", type=int, default=None, help="PR number (required for pr mode)")
    parser.add_argument("--build-number", default=None, help="CI build/run number")
    parser.add_argument("--run-attempt", default=None, help="CI run attempt number")
    parser.add_argument(
        "--require-git-history",
        action="store_true",
        help="Fail if .git is missing or clone is shallow",
    )
    parser.add_argument(
        "--previous-release-version-code",
        type=int,
        default=None,
        help="Fail unless computed versionCode is strictly greater than this value",
    )
    parser.add_argument("--commit-count", type=int, default=None, help="Override commit count (testing)")
    parser.add_argument("--git-sha", default=None, help="Override git SHA (testing)")
    parser.add_argument("--commit-date-utc", default=None, help="Override commit date UTC (testing)")
    parser.add_argument("--git-ref", default=None, help="Override git ref")
    parser.add_argument("--output-env", type=Path, default=None, help="Append key=value to GITHUB_OUTPUT")
    parser.add_argument("--output-json", type=Path, default=None, help="Write JSON metadata file")
    args = parser.parse_args(argv)

    data = resolve_version(
        repo_dir=args.repo_dir,
        props_path=args.props,
        mode=args.mode,
        tag=args.tag,
        pr_number=args.pr_number,
        build_number=args.build_number,
        run_attempt=args.run_attempt,
        require_git_history=args.require_git_history,
        previous_release_version_code=args.previous_release_version_code,
        commit_count_override=args.commit_count,
        git_sha_override=args.git_sha,
        commit_date_override=args.commit_date_utc,
        git_ref_override=args.git_ref,
    )

    if args.output_env is not None:
        write_github_output(args.output_env, data)
    if args.output_json is not None:
        args.output_json.parent.mkdir(parents=True, exist_ok=True)
        args.output_json.write_text(json.dumps(data, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    print(json.dumps(data, indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
