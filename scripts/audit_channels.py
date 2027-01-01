#!/usr/bin/env python3
"""Audit every stream URL in docs/channels.json and publish docs/status.json.

The app reads docs/status.json on startup and dims the channels listed there,
showing an OFFLINE badge and skipping them while auto-advancing, without an APK
update. When a channel comes back the next audit drops it from the list and it
reappears with its normal appearance automatically. Status entries are stable
channel IDs (status.json version 2); legacy number-based files are migrated.

Run by hand:   python3 scripts/audit_channels.py
Run in CI:     .github/workflows/audit-channels.yml (every 6 hours)

Verdicts (deliberately conservative, because GitHub's IP is not the user's ISP
and some streams are geo/BDIX restricted):

  2xx/3xx        -> online (always clears a previous failure)
  429            -> throttled, no verdict at all (our IP got rate limited)
  404/405/410/451-> gone: marked offline immediately
  401/403/5xx    -> suspicious: marked offline after THRESHOLD_SOFT consecutive bad runs
  conn error     -> ambiguous: marked offline after THRESHOLD_NET consecutive bad runs
                     AND only when at least one other channel on the same host
                     answered (otherwise the whole host is simply unreachable
                     from CI, which is normal for BDIX/local ISP streams)

docs/status.json may be edited by hand: entries the script cannot prove alive
are kept, so adding or removing a channel id there survives the next run.
"""

from __future__ import annotations

import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHANNELS_FILE = ROOT / "docs" / "channels.json"
STATUS_FILE = ROOT / "docs" / "status.json"

USER_AGENT = (
    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
)
TIMEOUT_SECONDS = 15
WORKERS = 8

THRESHOLD_SOFT = 3  # 401/403/5xx: three consecutive bad audits
THRESHOLD_NET = 3   # connection problems: three consecutive bad audits

HARD_CODES = {404, 405, 410, 451}
RATE_CODES = {429}


def safe_int(value: object, default: int = 0) -> int:
    try:
        return int(str(value).strip())
    except (TypeError, ValueError):
        return default


def channel_id(channel: dict) -> str:
    cid = str(channel.get("id", "")).strip()
    if cid:
        return cid
    return f"ch_{safe_int(channel.get('number')):04d}"


def probe(url: str) -> tuple[str, str]:
    """Fetch the first bytes of a stream. Returns (verdict, detail)."""
    request = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept": "*/*",
            "Range": "bytes=0-1",
        },
        method="GET",
    )
    try:
        with urllib.request.urlopen(request, timeout=TIMEOUT_SECONDS) as response:
            code = response.getcode() or 0
            try:
                response.read(2)
            except Exception:
                pass
    except urllib.error.HTTPError as error:
        code = error.code
        try:
            error.read(64)
        except Exception:
            pass
    except Exception:
        return "net", "conn"

    if 200 <= code < 400:
        return "ok", str(code)
    if code in RATE_CODES:
        return "rate", str(code)
    if code in HARD_CODES:
        return "hard", str(code)
    return "soft", str(code)


def load_status(number_to_id: dict[int, str]) -> dict:
    if not STATUS_FILE.exists():
        return {"offline": [], "fails": {}, "codes": {}}
    try:
        raw = json.loads(STATUS_FILE.read_text(encoding="utf-8"))
    except Exception:
        return {"offline": [], "fails": {}, "codes": {}}

    def to_id(value: object) -> str | None:
        text = str(value).strip()
        if not text:
            return None
        if text in number_to_id.values():
            return text
        number = safe_int(text, -1)
        return number_to_id.get(number)

    def map_ids(values: object) -> list[str]:
        if not isinstance(values, list):
            return []
        return sorted({cid for v in values if (cid := to_id(v))})

    def map_keyed(data: object, as_int: bool = False) -> dict:
        if not isinstance(data, dict):
            return {}
        result = {}
        for key, value in data.items():
            cid = to_id(key)
            if cid is None:
                continue
            result[cid] = safe_int(value, 0) if as_int else str(value)
        return dict(sorted(result.items()))

    return {
        "offline": map_ids(raw.get("offline", [])),
        "fails": map_keyed(raw.get("fails", {}), as_int=True),
        "codes": map_keyed(raw.get("codes", {})),
    }


def main() -> int:
    catalog = json.loads(CHANNELS_FILE.read_text(encoding="utf-8"))
    channels = [
        ch for ch in catalog.get("channels", []) if str(ch.get("url", "")).strip()
    ]
    if not channels:
        print("no channels found", file=sys.stderr)
        return 1

    ids = [channel_id(ch) for ch in channels]
    number_to_id = {
        safe_int(ch.get("number")): channel_id(ch)
        for ch in channels
        if safe_int(ch.get("number")) > 0
    }
    active_ids = set(ids)
    if len(active_ids) != len(ids):
        print("duplicate channel ids in channels.json", file=sys.stderr)
        return 1

    status = load_status(number_to_id)
    offline = set(status["offline"]) & active_ids
    fails = {k: v for k, v in status["fails"].items() if k in active_ids}
    codes = {k: v for k, v in status["codes"].items() if k in active_ids}

    results: dict[str, tuple[str, str]] = {}
    with ThreadPoolExecutor(max_workers=WORKERS) as pool:
        future_to_channel = {
            pool.submit(probe, str(ch["url"])): ch for ch in channels
        }
        for future in as_completed(future_to_channel):
            channel = future_to_channel[future]
            cid = channel_id(channel)
            try:
                results[cid] = future.result()
            except Exception:
                results[cid] = ("net", "exc")

    # A host that answered for at least one channel is reachable from CI, so a
    # connection failure on its other channels is a real per-channel failure.
    reachable_hosts = set()
    for channel in channels:
        cid = channel_id(channel)
        verdict = results.get(cid, ("net", ""))[0]
        if verdict != "net":
            host = urllib.parse.urlparse(str(channel["url"])).hostname or ""
            reachable_hosts.add(host)

    unknown: list[str] = []
    for channel in channels:
        cid = channel_id(channel)
        verdict, detail = results.get(cid, ("net", "missing"))
        host = urllib.parse.urlparse(str(channel["url"])).hostname or ""

        if verdict == "ok":
            fails.pop(cid, None)
            codes.pop(cid, None)
            offline.discard(cid)
            continue

        if verdict == "rate":
            # Throttled by our own IP: say nothing, keep whatever we knew.
            continue

        if verdict == "hard":
            fails[cid] = 999
            codes[cid] = detail
            offline.add(cid)
            continue

        if verdict == "net" and host not in reachable_hosts:
            # Whole host unreachable from CI (typical for BDIX/local ISP
            # streams) - no evidence about the channel itself.
            unknown.append(cid)
            codes[cid] = f"{detail}?"
            continue

        prev = fails.get(cid, 0)
        count = 999 if prev >= 999 else prev + 1
        fails[cid] = count
        codes[cid] = detail
        threshold = THRESHOLD_NET if verdict == "net" else THRESHOLD_SOFT
        if count >= threshold:
            offline.add(cid)

    payload = {
        "version": 2,
        "generatedAt": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "offline": sorted(offline),
        "fails": {k: fails[k] for k in sorted(fails)},
        "codes": {k: codes[k] for k in sorted(codes)},
        "unknown": sorted(set(unknown)),
    }
    STATUS_FILE.write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    online = sum(1 for v, _ in results.values() if v == "ok")
    throttled = sum(1 for v, _ in results.values() if v == "rate")
    print(f"probed {len(results)} channels")
    print(f"  online:     {online}")
    print(f"  throttled:  {throttled} (no verdict)")
    print(f"  offline:    {len(offline)} -> {sorted(offline)}")
    print(f"  unknown:    {len(set(unknown))} (host unreachable from CI)")
    print(f"wrote {STATUS_FILE.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
