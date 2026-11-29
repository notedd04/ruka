#!/usr/bin/env python3
"""Create a full, reproducible Ruka source checkpoint ZIP."""

from __future__ import annotations

import argparse
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
EXCLUDED_DIRS = {
    ".git",
    ".gradle",
    ".idea",
    ".kotlin",
    ".build-outputs",
    "build",
    "builds",
    ".venv",
    "__pycache__",
}
EXCLUDED_FILES = {
    ".env",
    ".env.local",
    "secrets.properties",
    "local.properties",
    "debug.keystore",
    "my-upload-key.jks",
    "google-services.json",
    "GoogleService-Info.plist",
}
EXCLUDED_SUFFIXES = {".jks", ".keystore", ".p12", ".pem", ".key"}


def should_include(path: Path) -> bool:
    relative = path.relative_to(ROOT)
    if any(part in EXCLUDED_DIRS for part in relative.parts):
        return False
    if path.name in EXCLUDED_FILES or path.suffix.lower() in EXCLUDED_SUFFIXES:
        return False
    if path.name.startswith(".env.") and path.name != ".env.example":
        return False
    if path.name.endswith(".iml") or path.name.startswith(".~"):
        return False
    return path.is_file()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--output",
        type=Path,
        default=ROOT.parent.parent / "Ruka_Discord_Android_1.4.0_Diagnostics_Reconciliation_Audit_Pass_04.zip",
        help="Output ZIP path (default: sibling to the project folder)",
    )
    args = parser.parse_args()
    output = args.output.expanduser().resolve()
    output.parent.mkdir(parents=True, exist_ok=True)

    files = sorted(path for path in ROOT.rglob("*") if should_include(path))
    if not files:
        print("No project files found; refusing to create an empty archive.", file=sys.stderr)
        return 2

    if output.exists():
        output.unlink()

    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
        for path in files:
            relative = Path(ROOT.name) / path.relative_to(ROOT)
            archive.write(path, relative.as_posix())

    with zipfile.ZipFile(output) as archive:
        bad_member = archive.testzip()
        if bad_member is not None:
            output.unlink(missing_ok=True)
            print(f"ZIP integrity failure in {bad_member}; deleted incomplete archive.", file=sys.stderr)
            return 3

    print(f"Created: {output}")
    print(f"Files:   {len(files)}")
    print(f"Size:    {output.stat().st_size:,} bytes")
    print("Excluded: local env files, signing keys, local.properties, Git and build caches")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
