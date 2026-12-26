#!/usr/bin/env python3
# -*- coding: utf-8 -*-
import json
import sys
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor

HOST = "ar.ycncdn.online"
PROXY = "https://live-tv-116849026166.europe-west1.run.app/api/stream-proxy?url="
HEADERS = {"User-Agent": "Mozilla/5.0"}


def check(url, timeout=8):
    try:
        req = urllib.request.Request(url, headers=HEADERS)
        with urllib.request.urlopen(req, timeout=timeout) as r:
            body = r.read(8192).decode("utf-8", "ignore")
            if r.status == 200 and "#EXTM3U" in body:
                return True, body
    except Exception:
        pass
    return False, ""


def find_name(body):
    for line in body.splitlines():
        if line.startswith("#EXTINF"):
            name = line.split(",", 1)[-1].strip()
            if name:
                return name
    return ""


def main():
    start = int(sys.argv[1]) if len(sys.argv) > 1 else 1
    end = int(sys.argv[2]) if len(sys.argv) > 2 else 1000
    tasks = []
    for n in range(start, end + 1):
        num = f"{n:03d}"
        for scheme in ("http", "https"):
            tasks.append((num, scheme, f"{scheme}://{HOST}/live/{num}/index.m3u8"))

    with ThreadPoolExecutor(max_workers=24) as ex:
        results = list(ex.map(lambda t: (t, *check(t[2])), tasks))

    seen = set()
    working = []
    failed = []
    for (num, scheme, url), ok, body in results:
        if ok and num not in seen:
            seen.add(num)
            working.append({
                "number": num,
                "name": find_name(body),
                "url": url,
                "proxy": PROXY + urllib.parse.quote(url, safe=""),
                "works": True,
            })
        elif not ok and scheme == "http":
            failed.append(num)

    failed = [n for n in failed if n not in seen]
    print(json.dumps({"host": HOST, "range": [start, end],
                      "working": working, "failed_numbers": failed},
                     ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
