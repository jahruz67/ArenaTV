#!/usr/bin/env python3
"""Choose an automatic version above the local baseline and all existing releases."""
import argparse
import os
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from tools.project_config import load_config


def version_code(version):
    match = re.fullmatch(r"v?(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})", version)
    if match is None:
        return None
    major, minor, patch = map(int, match.groups())
    return major * 1_000_000 + minor * 1_000 + patch


def next_version(baseline, existing, run_number):
    base = version_code(baseline)
    if base is None or run_number < 1:
        raise ValueError("Invalid local version baseline or workflow run number")
    known = [code for tag in existing if (code := version_code(tag.strip())) is not None]
    code = max(base + run_number, max(known, default=base) + 1)
    if code > 999_999_999:
        raise ValueError("The app version range has been exhausted")
    return f"{code // 1_000_000}.{code // 1_000 % 1_000}.{code % 1_000}"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--existing", type=Path, required=True)
    parser.add_argument("--run-number", type=int, default=int(os.environ.get("GITHUB_RUN_NUMBER", "1")))
    args = parser.parse_args()
    print(next_version(load_config()["app.version"], args.existing.read_text().splitlines(), args.run_number))
