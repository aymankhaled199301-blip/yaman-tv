#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Yaman TV channel list builder (0.3.1).

Reads channels/seed.json (the editable source of truth) and writes channels.json
for the app (schema 1). What it does, in order:

  1. Unifies duplicate channel names. Names are compared with an Arabic-aware key
     (hamza/alef forms, taa marbuta, yaa, tashkeel, tatweel, Latin case, quality
     tags such as HD/1080p/4K and filler words such as "قناة" or "live" are
     normalised away). Every record that maps to the same key becomes ONE channel.
  2. Merges servers. The duplicate records' servers are combined under the first
     record's channel (same stream URL is kept once), aliases are collected, and
     missing section/country/company/language/provider values are filled in.
  3. Drops dead channels. With --check every server URL is probed (HTTPS GET,
     an HLS playlist must start with #EXTM3U); dead servers are removed and a
     channel left with no live server is removed too.
  4. Orders everything by section -> country -> company -> channel name.

Usage:
  python3 tools/build_channels.py --seed channels/seed.json \\
      --out ../channels.json --asset src/main/assets/channels.json [--check]
  python3 tools/build_channels.py --selftest
"""
import argparse
import io
import json
import os
import re
import sys
import unicodedata
import urllib.error
import urllib.request
from datetime import datetime, timezone

SCHEMA = 1
SECTION_ORDER = [
    "أخبار", "رياضة", "قنوات دينية", "أطفال", "وثائقيات", "أفلام ومسلسلات",
    "ثقافة", "تعليم", "منوّعات", "طبيعة", "طبيعة واسترخاء",
    "تقنية وثقافة", "ثقافة ومجتمع", "أفلام كلاسيكية", "موسيقى ورسوم",
    "قنوات محلية", "بث تجريبي مباشر",
]
UNKNOWN = ("غير محدد", "", None)
USER_AGENT = "YamanTV-QA/0.3 (+channel list builder)"

# Quality / filler tokens that never tell two channels apart.
_LATIN_NOISE = re.compile(
    r"\b(?:full[\s-]?hd|fhd|uhd|hd|sd|hq|4k|8k|1080p?|720p?|576p?|480p?|360p?|"
    r"hevc|h\.?264|h\.?265|live|stream|tv\s*web|web|official)\b",
    re.IGNORECASE,
)
_ARABIC_NOISE = ("بث مباشر", "مباشر", "لايف", "جودة عالية", "عالي الجودة", "عالية الجودة",
                 "الرسمية", "الرسمي", "قناة")
_TASHKEEL = re.compile(r"[\u0610-\u061a\u064b-\u065f\u0670\u06d6-\u06ed\u0640]")
_NON_WORD = re.compile(r"[^a-z0-9\u0621-\u063a\u0641-\u064a]+")


def fold(text):
    """Arabic-aware fold used for duplicate detection and sorting."""
    text = unicodedata.normalize("NFKC", text or "")
    text = _TASHKEEL.sub("", text)
    text = (text.replace("أ", "ا").replace("إ", "ا").replace("آ", "ا").replace("ٱ", "ا")
                .replace("ى", "ي").replace("ة", "ه").replace("ؤ", "و").replace("ئ", "ي"))
    return text.lower()


_ARABIC_NOISE_FOLDED = tuple(fold(w) for w in _ARABIC_NOISE)

_FILLER_WORDS = set()
for _w in ("tv", "channel", "live", "ar", "arabic", "hd", "fhd", "uhd", "sd", "4k", "8k",
           "1080p", "720p", "540p", "480p", "h265", "hevc", "قناة", "قناه", "بث", "مباشر",
           "لايف", "تي", "في", "تيڤي", "الفضائية", "عربيه", "عربية"):
    _FILLER_WORDS.add(fold(_w))


def name_key(name):
    """مفتاح هوية القناة: صيغتان لنفس القناة يعطيان نفس المفتاح.

    - يحذف الأقواس والوصف، والتشكيل والهمزات (fold).
    - يحذف كلمات لا تغيّر الهوية: tv, channel, live, ar, arabic, hd, 1080p, قناة, بث, مباشر...
    - يرتّب الكلمات أبجدياً حتى يتساوى «TV Universitaria» و«Universitaria TV».
    """
    text = fold(name)
    text = re.sub(r"\([^)]*\)|\[[^\]]*\]", " ", text)      # drop bracketed descriptors
    for noise in _ARABIC_NOISE_FOLDED:
        text = text.replace(noise, " ")
    text = _LATIN_NOISE.sub(" ", text)
    text = _NON_WORD.sub(" ", text)
    words = [w for w in text.split() if w and w not in _FILLER_WORDS]
    return " ".join(sorted(words))


def text_key(value):
    return _NON_WORD.sub(" ", fold(value)).strip()


def is_unknown(value):
    return value is None or str(value).strip() in ("", "غير محدد")


def merge_channels(records):
    """Unify duplicate names and merge their servers. Returns (channels, merged_log).

    A record joins an existing channel when its name (normalised) matches that
    channel's name key OR any of that channel's alias keys; this also catches the
    same channel written in Arabic and in Latin (alias "Elyssa TV" for "عليسة").
    """
    channels, index, merged_log = [], {}, []
    for raw in records:
        name = str(raw.get("name", "")).strip()
        if not name:
            continue
        aliases = [str(a).strip() for a in (raw.get("aliases") or []) if str(a).strip()]
        keys = []
        for candidate in [name] + aliases:
            key = name_key(candidate) or text_key(candidate)
            if key and key not in keys:
                keys.append(key)
        servers = []
        for server in raw.get("servers") or []:
            stream = str(server.get("stream", "")).strip()
            label = str(server.get("name", "")).strip() or "المصدر"
            if stream:
                servers.append({"name": label, "stream": stream})
        channel = next((index[k] for k in keys if k in index), None)
        duplicate = channel is not None
        if channel is None:
            channel = {
                "id": str(raw.get("id", "")).strip(),
                "name": name,
                "aliases": [],
                "section": str(raw.get("section", "") or "").strip(),
                "country": str(raw.get("country", "") or "").strip(),
                "company": str(raw.get("company", "") or "").strip(),
                "language": str(raw.get("language", "") or "").strip(),
                "provider": str(raw.get("provider", "") or "").strip(),
                "live_page": str(raw.get("live_page", "") or "").strip(),
                "directory_required": False,
                "flash": False,
                "technical_demo": False,
                "servers": [],
            }
            # حقول اختيارية لـ0.3.4: شعار القناة ومفتاح فك التشفير ClearKey
            if raw.get("image"):
                channel["image"] = str(raw["image"]).strip()
            if raw.get("drm"):
                channel["drm"] = str(raw["drm"]).strip()
            if raw.get("keys"):
                channel["keys"] = raw["keys"]
            channels.append(channel)
        for key in keys:
            index.setdefault(key, channel)
        if name != channel["name"] and name not in channel["aliases"]:
            channel["aliases"].append(name)
        for alias in aliases:
            if alias != channel["name"] and alias not in channel["aliases"]:
                channel["aliases"].append(alias)
        for field in ("section", "country", "company", "language", "provider", "live_page"):
            if is_unknown(channel[field]) and not is_unknown(raw.get(field)):
                channel[field] = str(raw[field]).strip()
        channel["directory_required"] = bool(channel["directory_required"] or raw.get("directory_required"))
        channel["flash"] = bool(channel["flash"] or raw.get("flash"))
        channel["technical_demo"] = bool(channel["technical_demo"] or raw.get("technical_demo"))
        known = {s["stream"] for s in channel["servers"]}
        before = len(channel["servers"])
        for server in servers:
            if server["stream"] not in known:
                channel["servers"].append(server)
                known.add(server["stream"])
        if duplicate and before != len(channel["servers"]) and raw.get("id") and raw.get("id") != channel["id"]:
            merged_log.append("%s: دُمج مع %s (%d سيرفر)" % (channel["id"], raw.get("id"), len(channel["servers"])))
    for c in channels:
        if not c["id"]:
            c["id"] = re.sub(r"[^a-z0-9]+", "-", text_key(c["name"])).strip("-") or "channel-%d" % (channels.index(c) + 1)
    return channels, merged_log


def probe(stream, timeout=12):
    """True when the server answers with a playable playlist/media header."""
    request = urllib.request.Request(stream, headers={"User-Agent": USER_AGENT, "Accept": "*/*"})
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            if getattr(response, "status", 200) != 200:
                return False, "HTTP %s" % getattr(response, "status", "?")
            head = response.read(4096)
    except urllib.error.HTTPError as error:
        return False, "HTTP %s" % error.code
    except Exception as error:  # noqa: BLE001 - any transport failure means dead for our purpose
        return False, type(error).__name__
    if not head:
        return False, "empty"
    path = stream.split("?", 1)[0].lower()
    if path.endswith(".m3u8"):
        text = head.decode("utf-8", "replace").lstrip("\ufeff \t\r\n")
        if text.startswith("#EXTM3U"):
            return True, "HLS"
        return False, "not a playlist"
    return True, "media"


def check_channels(channels, timeout=12, probe_fn=probe):
    """Remove dead servers; remove channels left with no server. Returns (channels, report)."""
    alive, report = [], []
    for channel in channels:
        kept, dead = [], []
        for server in channel["servers"]:
            ok, detail = probe_fn(server["stream"], timeout)
            if ok:
                kept.append(server)
            else:
                dead.append("%s (%s)" % (server["stream"], detail))
        if kept:
            channel = dict(channel, servers=kept)
            alive.append(channel)
            for line in dead:
                report.append("سيرفر ميت: %s — %s" % (channel["name"], line))
        else:
            report.append("قناة محذوفة (بلا سيرفر يعمل): %s" % channel["name"])
    return alive, report


def section_rank(section):
    text = str(section or "").strip()
    if text in SECTION_ORDER:
        return (0, SECTION_ORDER.index(text), "")
    return (1, 0, text_key(text))


def country_rank(country):
    return (1, "") if is_unknown(country) else (0, text_key(country))


def company_rank(company):
    return (1, "") if is_unknown(company) else (0, text_key(company))


def order_channels(channels):
    return sorted(channels, key=lambda c: (
        section_rank(c.get("section")),
        country_rank(c.get("country")),
        company_rank(c.get("company")),
        text_key(c.get("name")),
        c.get("id", ""),
    ))


def payload_for(channels, updated):
    out = []
    for c in channels:
        out.append({
            "id": c["id"],
            "name": c["name"],
            "aliases": c.get("aliases", []),
            "section": c.get("section", ""),
            "country": c.get("country", ""),
            "company": c.get("company", ""),
            "language": c.get("language", ""),
            "provider": c.get("provider", ""),
            "live_page": c.get("live_page", ""),
            "directory_required": bool(c.get("directory_required")),
            "flash": bool(c.get("flash")),
            "technical_demo": bool(c.get("technical_demo")),
            **({"image": c["image"]} if c.get("image") else {}),
            **({"drm": c["drm"]} if c.get("drm") else {}),
            **({"keys": c["keys"]} if c.get("keys") else {}),
            "servers": c.get("servers", []),
        })
    return {"schema": SCHEMA, "updated": updated, "channels": out}


def dump(payload):
    return json.dumps(payload, ensure_ascii=False, indent=2) + "\n"


def read_json(path):
    with io.open(path, "r", encoding="utf-8") as handle:
        return json.load(handle)


def write_channels(path, channels, now=None):
    """Write channels.json. Keeps the old 'updated' value when the channels did not change."""
    now = now or datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    updated = now
    if os.path.exists(path):
        try:
            old = read_json(path)
            if old.get("channels") == payload_for(channels, "")["channels"] and old.get("updated"):
                updated = old["updated"]
        except Exception:  # noqa: BLE001 - an unreadable old file is simply replaced
            pass
    payload = payload_for(channels, updated)
    text = dump(payload)
    old_text = None
    if os.path.exists(path):
        with io.open(path, "r", encoding="utf-8") as handle:
            old_text = handle.read()
    if old_text == text:
        return False
    with io.open(path, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(text)
    return True


def build(seed_path, check=False, timeout=12, probe_fn=probe):
    seed = read_json(seed_path)
    records = seed.get("channels", seed if isinstance(seed, list) else [])
    channels, merged = merge_channels(records)
    report = []
    if check:
        channels, report = check_channels(channels, timeout, probe_fn)
    channels = order_channels(channels)
    return channels, merged, report


def selftest():
    records = [
        {"id": "a", "name": "قناة عليسة الإخبارية HD", "aliases": ["Elyssa TV", "عليسة"],
         "section": "أخبار", "country": "تونس", "company": "Elyssa TV",
         "servers": [{"name": "s1", "stream": "https://a.example/live/master.m3u8"}]},
        {"id": "b", "name": "Elyssa TV 1080p", "section": "", "country": "",
         "servers": [{"name": "s2", "stream": "https://b.example/hls/stream.m3u8"},
                     {"name": "s1", "stream": "https://a.example/live/master.m3u8"}]},
        {"id": "c", "name": "عليسة", "servers": [{"name": "s3", "stream": "https://c.example/hls/stream.m3u8"}]},
        {"id": "d", "name": "قناة أخرى", "section": "رياضة", "country": "اليمن", "company": "X",
         "servers": [{"name": "d1", "stream": "https://d.example/hls/stream.m3u8"}]},
    ]
    channels, merged = merge_channels(records)
    assert len(channels) == 2, channels
    assert channels[0]["id"] == "a" and channels[0]["country"] == "تونس", channels[0]
    assert [s["stream"] for s in channels[0]["servers"]] == [
        "https://a.example/live/master.m3u8",
        "https://b.example/hls/stream.m3u8",
        "https://c.example/hls/stream.m3u8",
    ], channels[0]["servers"]
    assert "Elyssa TV 1080p" in channels[0]["aliases"], channels[0]["aliases"]
    assert name_key("قناة عليسة الإخبارية") == name_key("عليسة الاخباريه"), "arabic fold"
    assert name_key("XON TV") == name_key("xon") == name_key("XON HD"), "latin fold"

    fake = {"https://a.example/live/master.m3u8": (True, "HLS"), "https://b.example/hls/stream.m3u8": (False, "HTTP 404")}
    alive, report = check_channels(channels, probe_fn=lambda url, timeout: fake.get(url, (True, "HLS")))
    assert len(alive) == 2 and len(alive[0]["servers"]) == 2, alive
    assert all(s["stream"] != "https://b.example/hls/stream.m3u8" for s in alive[0]["servers"]), alive
    assert any("سيرفر ميت" in line for line in report), report

    dead_only = [dict(channels[0], servers=[{"name": "x", "stream": "https://dead.example/hls/stream.m3u8"}])]
    left, report = check_channels(dead_only, probe_fn=lambda url, timeout: (False, "HTTP 502"))
    assert left == [] and any("قناة محذوفة" in line for line in report), report

    ordered = order_channels(channels + [{"id": "z", "name": "ZZ", "section": "مجهول", "country": "غير محدد", "company": "", "servers": []}])
    assert ordered[0]["section"] == "أخبار" and ordered[-1]["id"] == "z", [c["id"] for c in ordered]
    print("selftest OK: merge, aliases, fold, dead-server drop, dead-channel drop, ordering")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Build Yaman TV channels.json from the seed list")
    parser.add_argument("--seed", default="channels/seed.json")
    parser.add_argument("--out", default="", help="external channels.json to write")
    parser.add_argument("--asset", default="", help="asset copy inside the app source")
    parser.add_argument("--check", action="store_true", help="probe every server and drop dead ones")
    parser.add_argument("--timeout", type=int, default=12)
    parser.add_argument("--selftest", action="store_true")
    parser.add_argument("--quiet", action="store_true")
    args = parser.parse_args(argv)

    if args.selftest:
        selftest()
        return 0

    channels, merged, report = build(args.seed, args.check, args.timeout)
    if not args.quiet:
        print("channels: %d, servers: %d" % (len(channels), sum(len(c["servers"]) for c in channels)))
        for line in merged:
            print("  " + line)
        for line in report:
            print("  " + line)
        for c in channels:
            print("  [%s] %s — %s — %s (%d)" % (c["section"], c["country"], c["company"], c["name"], len(c["servers"])))
    if not channels:
        print("no channels left; refusing to write an empty list", file=sys.stderr)
        return 1
    for path in [p for p in (args.out, args.asset) if p]:
        changed = write_channels(path, channels)
        if not args.quiet:
            print("%s %s" % ("wrote" if changed else "unchanged", path))
    return 0


if __name__ == "__main__":
    sys.exit(main())
