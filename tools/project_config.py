#!/usr/bin/env python3
"""Read and validate the deliberately simple shared Java-properties subset."""
import argparse
import os
from pathlib import Path
import re
from urllib.parse import urlsplit
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[1]
THEME_KEYS = (
    "background", "surface", "surfaceElevated", "surfaceHighlight", "primary",
    "onPrimary", "secondary", "onSecondary", "textPrimary", "textSecondary",
    "textMuted", "upcoming", "ended", "error", "border", "focusRing",
)
TEXT_KEYS = (
    "app.name", "app.brand", "nav.home", "nav.categories", "nav.channels",
    "nav.favorites", "nav.search", "action.refresh", "action.watch", "action.info",
)


def load_config(path=ROOT / "shared/app.properties", build_version=None):
    config = {}
    for number, line in enumerate(Path(path).read_text(encoding="utf-8").splitlines(), 1):
        line = line.strip()
        if not line or line.startswith(("#", "!")):
            continue
        key, separator, value = line.partition("=")
        key, value = key.strip(), value.strip()
        if not separator or not re.fullmatch(r"[A-Za-z0-9_.]+", key) or key in config or "\\" in line:
            raise ValueError(f"Invalid or duplicate property on line {number}")
        if any(ord(char) < 32 for char in value):
            raise ValueError(f"Control character in {key}")
        config[key] = value
    if build_version:
        config["app.version"] = build_version.strip()
    required = (*TEXT_KEYS, "app.version", "api.baseUrl", "api.streamsPath",
                *("theme." + key for key in THEME_KEYS))
    for key in required:
        if not config.get(key):
            raise ValueError(f"Missing shared setting: {key}")
    version = config["app.version"]
    if not re.fullmatch(r"(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})", version):
        raise ValueError("app.version must be MAJOR.MINOR.PATCH, each from 0 to 999")
    if version == "0.0.0":
        raise ValueError("app.version must be greater than 0.0.0")
    repository = config.get("updates.repository", "")
    if repository and not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repository):
        raise ValueError("updates.repository must be owner/repository or blank")
    base = urlsplit(config["api.baseUrl"])
    if (base.scheme not in ("http", "https") or not base.hostname or base.username
            or base.password or base.query or base.fragment or not config["api.baseUrl"].endswith("/")):
        raise ValueError("api.baseUrl must be an HTTP(S) base URL ending in /")
    if not re.fullmatch(r"[A-Za-z0-9_./-]+", config["api.streamsPath"]) or config["api.streamsPath"].startswith("/") or ".." in config["api.streamsPath"].split("/"):
        raise ValueError("api.streamsPath must be a relative endpoint path")
    for key in THEME_KEYS:
        if not re.fullmatch(r"#[0-9A-Fa-f]{6}", config["theme." + key]):
            raise ValueError(f"theme.{key} must be #RRGGBB")
    return config


def render_roku(text, config, extension):
    values = dict(config)
    if extension in (".xml", ".brs"):
        for key in THEME_KEYS:
            values["theme." + key] = "0x" + config["theme." + key][1:].upper() + "FF"
    major, minor, patch = config["app.version"].split(".")
    values.update({"version.major": major, "version.minor": minor, "version.patch": patch})

    def substitute(match):
        key = match.group(1)
        if key not in values:
            raise ValueError(f"Unknown Roku configuration token: {key}")
        value = values[key]
        if extension == ".xml":
            return escape(value, {'"': "&quot;"})
        if extension == ".brs":
            return value.replace('"', '""')
        return value

    return re.sub(r"\{\{([A-Za-z0-9_.]+)\}\}", substitute, text)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--get", help="Print a validated setting")
    args = parser.parse_args()
    config = load_config(build_version=os.environ.get("PPV_BUILD_VERSION"))
    print(config[args.get] if args.get else "Shared configuration is valid")
