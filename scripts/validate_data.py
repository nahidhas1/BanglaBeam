#!/usr/bin/env python3
"""Validate the runtime data shipped on GitHub Pages and its version sync.

Checks:
  * docs/channels.json schema, stable unique ids/numbers, categories, and that
    every HTTP stream host is whitelisted in network_security_config.xml
  * docs/config.json version fields match app/build.gradle.kts
  * docs/status.json version 2 ids all resolve to channels in channels.json
  * docs/index.html advertises the same version as the built APK

Run by hand or in CI: python3 scripts/validate_data.py
"""

from __future__ import annotations

import json
import re
import sys
import urllib.parse
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

FIXED_CATEGORIES = {
    "General", "Movies", "Music", "Sports", "News",
    "Kids", "Islamic", "Documentary", "Others", "All",
}

ID_PATTERN = re.compile(r"^[A-Za-z0-9_-]+$")


def load_json(path: Path, errors: list[str]) -> dict | None:
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        errors.append(f"{path.relative_to(ROOT)}: invalid JSON ({exc})")
        return None
    if not isinstance(data, dict):
        errors.append(f"{path.relative_to(ROOT)}: expected a JSON object")
        return None
    return data


def gradle_versions(errors: list[str]) -> tuple[int | None, str | None]:
    text = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    code_m = re.search(r"^\s*versionCode\s*=\s*(\d+)", text, re.M)
    name_m = re.search(r'^\s*versionName\s*=\s*"([^"]+)"', text, re.M)
    if not code_m or not name_m:
        errors.append("app/build.gradle.kts: versionCode/versionName not found")
        return None, None
    return int(code_m.group(1)), name_m.group(1)


def allowed_cleartext_hosts() -> set[str]:
    xml = (ROOT / "app" / "src" / "main" / "res" / "xml" /
           "network_security_config.xml").read_text(encoding="utf-8")
    return set(re.findall(r"<domain[^>]*>([^<]+)</domain>", xml))


def validate_channels(data: dict, errors: list[str]) -> set[str]:
    allowed_hosts = allowed_cleartext_hosts()
    categories = data.get("categories")
    if not isinstance(categories, list) or set(categories) != FIXED_CATEGORIES:
        errors.append("docs/channels.json: categories must match the fixed set")
    if data.get("defaultCategory") not in FIXED_CATEGORIES:
        errors.append("docs/channels.json: invalid defaultCategory")

    channels = data.get("channels")
    if not isinstance(channels, list) or not channels:
        errors.append("docs/channels.json: missing channels list")
        return set()

    ids: set[str] = set()
    numbers: set[int] = set()
    for index, ch in enumerate(channels):
        label = f"docs/channels.json: channels[{index}]"
        if not isinstance(ch, dict):
            errors.append(f"{label}: expected an object")
            continue

        cid = str(ch.get("id", "")).strip()
        if not ID_PATTERN.match(cid):
            errors.append(f"{label}: missing or invalid stable id ({cid!r})")
        elif cid in ids:
            errors.append(f"{label}: duplicate id {cid!r}")
        else:
            ids.add(cid)

        number = ch.get("number")
        if not isinstance(number, int) or isinstance(number, bool) or number <= 0:
            errors.append(f"{label}: invalid number {number!r}")
        elif number in numbers:
            errors.append(f"{label}: duplicate number {number}")
        else:
            numbers.add(number)

        for key in ("name", "url"):
            if not str(ch.get(key, "")).strip():
                errors.append(f"{label}: blank {key}")

        category = str(ch.get("category", "")).strip()
        if category not in FIXED_CATEGORIES - {"All"}:
            errors.append(f"{label}: unknown category {category!r}")

        logo = str(ch.get("logo", "")).strip()
        if logo and urllib.parse.urlparse(logo).scheme != "https":
            errors.append(f"{label}: logo must use HTTPS")

        url = str(ch.get("url", "")).strip()
        parsed = urllib.parse.urlparse(url)
        if parsed.scheme in ("http", "https"):
            if parsed.scheme == "http" and parsed.hostname not in allowed_hosts:
                errors.append(
                    f"{label}: HTTP host {parsed.hostname!r} is not whitelisted "
                    "in network_security_config.xml"
                )
        elif url:
            errors.append(f"{label}: unsupported URL scheme {parsed.scheme!r}")

    return ids


def validate_config(data: dict, version_code: int | None,
                    version_name: str | None, errors: list[str]) -> None:
    app = data.get("app")
    if not isinstance(app, dict):
        errors.append("docs/config.json: missing app object")
        return

    for key in ("latestVersionCode", "minVersionCode"):
        value = app.get(key)
        if not isinstance(value, int) or isinstance(value, bool):
            errors.append(f"docs/config.json: app.{key} must be an integer")

    if version_code is not None:
        if app.get("latestVersionCode") != version_code:
            errors.append(
                f"version mismatch: app/build.gradle.kts versionCode={version_code} "
                f"but docs/config.json app.latestVersionCode={app.get('latestVersionCode')}"
            )
        min_code = app.get("minVersionCode")
        if isinstance(min_code, int) and min_code > version_code:
            errors.append("docs/config.json: minVersionCode is greater than APK versionCode")
    if version_name is not None and app.get("latestVersionName") != version_name:
        errors.append(
            f"version mismatch: app/build.gradle.kts versionName={version_name} "
            f"but docs/config.json app.latestVersionName={app.get('latestVersionName')}"
        )

    channels_url = str(data.get("urls", {}).get("channels", ""))
    if urllib.parse.urlparse(channels_url).scheme != "https":
        errors.append("docs/config.json: urls.channels must use HTTPS")

    image_url = str(data.get("notice", {}).get("imageUrl", ""))
    if image_url and urllib.parse.urlparse(image_url).scheme != "https":
        errors.append("docs/config.json: notice.imageUrl must use HTTPS")


def validate_status(data: dict, channel_ids: set[str], errors: list[str]) -> None:
    if data.get("version") != 2:
        errors.append("docs/status.json: version must be 2 (id-based)")
        return
    for key in ("offline", "unknown"):
        values = data.get(key, [])
        if not isinstance(values, list):
            errors.append(f"docs/status.json: {key} must be a list")
            continue
        for cid in values:
            if cid not in channel_ids:
                errors.append(f"docs/status.json: {key} has unknown channel id {cid!r}")
    for key in ("fails", "codes"):
        mapping = data.get(key, {})
        if not isinstance(mapping, dict):
            errors.append(f"docs/status.json: {key} must be an object")
            continue
        for cid in mapping:
            if cid not in channel_ids:
                errors.append(f"docs/status.json: {key} has unknown channel id {cid!r}")


def main() -> int:
    errors: list[str] = []
    version_code, version_name = gradle_versions(errors)

    channels = load_json(ROOT / "docs" / "channels.json", errors)
    channel_ids = validate_channels(channels, errors) if channels else set()

    config = load_json(ROOT / "docs" / "config.json", errors)
    if config:
        validate_config(config, version_code, version_name, errors)

    status = load_json(ROOT / "docs" / "status.json", errors)
    if status:
        validate_status(status, channel_ids, errors)

    index = (ROOT / "docs" / "index.html").read_text(encoding="utf-8")
    if version_name and f"Version {version_name}" not in index:
        errors.append(f"docs/index.html: advertised version does not match {version_name}")

    if errors:
        print("Data validation failed:", file=sys.stderr)
        for error in errors:
            print(f"  - {error}", file=sys.stderr)
        return 1
    print(
        f"OK: {len(channel_ids)} channels, status v2, "
        f"versionCode={version_code} ({version_name})"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
