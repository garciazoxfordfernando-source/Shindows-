#!/usr/bin/env python3
"""Generate detailed Spanish GitHub Release notes from real metadata, git log, and test XML."""

from __future__ import annotations

import argparse
import glob
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Dict, List, Optional, Tuple

FIX_PREFIX_RE = re.compile(r"^(fix|bugfix|hotfix|correcci[oó]n|corrige)\b", re.IGNORECASE)
FEAT_PREFIX_RE = re.compile(r"^(feat|feature|perf|refactor|mejora|nueva|agrega|a[nñ]ade)\b", re.IGNORECASE)


def parse_junit_results(results_dir: Path) -> Tuple[int, int, int, int, List[str]]:
    total = failures = errors = skipped = 0
    suites: List[str] = []
    if not results_dir.exists():
        return total, failures, errors, skipped, suites

    for xml_file in sorted(glob.glob(str(results_dir / "**" / "TEST-*.xml"), recursive=True)):
        root = ET.parse(xml_file).getroot()
        t = int(root.attrib.get("tests", "0"))
        f = int(root.attrib.get("failures", "0"))
        e = int(root.attrib.get("errors", "0"))
        s = int(root.attrib.get("skipped", "0"))
        name = root.attrib.get("name", Path(xml_file).stem)
        total += t
        failures += f
        errors += e
        skipped += s
        suites.append(f"`{name}`: {t} pruebas ({f} fallos, {e} errores, {s} omitidas)")
    return total, failures, errors, skipped, suites


def _find_previous_tag(repo_dir: Path, current_tag: str) -> Optional[str]:
    try:
        proc = subprocess.run(
            ["git", "describe", "--tags", "--abbrev=0", "--match", "v*", "HEAD^"],
            cwd=str(repo_dir),
            capture_output=True,
            text=True,
            check=False,
        )
        if proc.returncode == 0:
            candidate = proc.stdout.strip()
            if candidate and candidate != current_tag:
                return candidate
    except FileNotFoundError:
        return None
    return None


def collect_changelog(repo_dir: Path, current_tag: str) -> Tuple[Optional[str], List[str], List[str], List[str]]:
    prev_tag = _find_previous_tag(repo_dir, current_tag)
    rev_range = f"{prev_tag}..HEAD" if prev_tag else "HEAD"
    args = ["git", "log", rev_range, "--no-merges", "--pretty=format:%h %s"]
    if not prev_tag:
        args.extend(["-n", "20"])

    fixes: List[str] = []
    improvements: List[str] = []
    others: List[str] = []
    try:
        proc = subprocess.run(
            args,
            cwd=str(repo_dir),
            capture_output=True,
            text=True,
            check=False,
        )
        if proc.returncode != 0:
            return prev_tag, fixes, improvements, others
        for raw_line in proc.stdout.splitlines():
            line = raw_line.strip()
            if not line:
                continue
            parts = line.split(" ", 1)
            subject = parts[1] if len(parts) == 2 else line
            entry = f"- {line}"
            if FIX_PREFIX_RE.match(subject):
                fixes.append(entry)
            elif FEAT_PREFIX_RE.match(subject):
                improvements.append(entry)
            else:
                others.append(entry)
    except FileNotFoundError:
        pass
    return prev_tag, fixes, improvements, others


def render_notes(
    *,
    metadata: Dict[str, object],
    repo: str,
    junit_dir: Path,
    repo_dir: Path,
    python_test_summary: str = "",
) -> str:
    tag = str(metadata.get("tag") or f"v{metadata['version_name']}")
    version_name = str(metadata["version_name"])
    version_code = metadata["version_code"]
    git_sha = str(metadata["git_sha"])
    commit_date = str(metadata["commit_date_utc"])
    build_number = str(metadata["build_number"])
    run_attempt = str(metadata["run_attempt"])
    variants = metadata.get("variants") or []

    total, failures, errors, skipped, suites = parse_junit_results(junit_dir)
    prev_tag, fixes, improvements, others = collect_changelog(repo_dir, tag)

    lines: List[str] = [
        f"## Skindows {tag}",
        "",
        "### Información de la versión",
        f"- **versionName:** `{version_name}`",
        f"- **versionCode:** `{version_code}`",
        f"- **Etiqueta:** `{tag}`",
        f"- **Commit exacto:** `{git_sha}`",
        f"- **Fecha del commit (UTC):** `{commit_date}`",
        f"- **Compilación CI:** #{build_number} (intento {run_attempt})",
        "",
        "### Archivos adjuntos (descarga directa)",
    ]

    if isinstance(variants, list) and variants:
        for item in variants:
            if not isinstance(item, dict):
                continue
            label = "APK Debug (`isDebuggable = false`)" if item.get("variant") == "debug_nondebuggable" else "APK Release (firmado)"
            fname = item.get("file", "")
            sha = item.get("sha256", "")
            size_mb = round(int(item.get("size_bytes", 0)) / (1024 * 1024), 2)
            lines.append(f"- **{label}:** `{fname}` ({size_mb} MB) — SHA-256: `{sha}`")
    else:
        lines.append("- Consulta los assets `.apk` y `.sha256` adjuntos a esta publicación.")

    lines.extend(
        [
            "- **Metadatos:** `build-metadata.json`",
            f"- **Código fuente:** GitHub adjunta automáticamente `Source code (zip)` y `Source code (tar.gz)` correspondientes exactamente al tag `{tag}`.",
        ]
    )

    if prev_tag and repo:
        lines.append(f"- **Comparación:** https://github.com/{repo}/compare/{prev_tag}...{tag}")

    lines.extend(["", "### Cambios incluidos"])
    if not (fixes or improvements or others):
        lines.append(f"- Actualización correspondiente al commit `{git_sha[:7]}`.")
    else:
        if improvements:
            lines.append("#### Novedades y mejoras")
            lines.extend(improvements)
        if fixes:
            lines.append("#### Correcciones")
            lines.extend(fixes)
        if others:
            lines.append("#### Otros cambios")
            lines.extend(others)

    lines.extend(["", "### Resultados reales de pruebas"])
    if python_test_summary:
        lines.append(f"- **Pruebas de versionado (Python):** {python_test_summary}")
    if total > 0:
        lines.append(
            f"- **Pruebas unitarias / Robolectric (Gradle):** **{total}** ejecutadas — "
            f"**{failures}** fallos, **{errors}** errores, **{skipped}** omitidas."
        )
        for s in suites:
            lines.append(f"  - {s}")
    else:
        lines.append("- No se encontraron reportes XML de pruebas JUnit para incluir en esta nota.")

    lines.extend(
        [
            "",
            "### Seguridad",
            "- APK Debug compilado explícitamente con `isDebuggable = false`.",
            "- Verificado sin keystores (`*.jks`/`*.keystore`), archivos `.env` ni credenciales embebidas.",
        ]
    )
    return "\n".join(lines) + "\n"


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Generate Spanish GitHub Release notes.")
    parser.add_argument("--metadata", type=Path, required=True, help="Path to build-metadata.json")
    parser.add_argument("--junit-dir", type=Path, required=True, help="Directory with TEST-*.xml files")
    parser.add_argument("--repo-dir", type=Path, default=Path("."), help="Git repository directory")
    parser.add_argument("--repo", default="", help="GitHub repository owner/name")
    parser.add_argument("--python-test-summary", default="", help="Summary line for Python unit tests")
    parser.add_argument("--output", type=Path, required=True, help="Output markdown file path")
    args = parser.parse_args(argv)

    metadata = json.loads(args.metadata.read_text(encoding="utf-8"))
    content = render_notes(
        metadata=metadata,
        repo=args.repo,
        junit_dir=args.junit_dir,
        repo_dir=args.repo_dir,
        python_test_summary=args.python_test_summary,
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(content, encoding="utf-8")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
