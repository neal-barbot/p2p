#!/usr/bin/env python3
"""Pin2Pin full-pipeline E2E: login → upload×2 → MinerU ready → markdown → analyze SSE → page DOM checks.

Usage:
  python3 scripts/e2e_pin2pin_pipeline.py [--base-url URL] [--report PATH] [--label LABEL]
"""
import argparse
import concurrent.futures
import json
import os
import re
import shutil
import subprocess
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import requests
from requests.adapters import HTTPAdapter
from urllib3.util.retry import Retry

BASE_DEFAULT = "https://127.0.0.1"
USER = "user_c_001@test.com"
PASSWORD = "Ctest001!!"
PDF_DIR = Path("/home/chip/files/pdf")
SOURCE_PDF_CANDIDATES = [
    "SouthChip-Regular_SC81430Q_datasheet_20241226.pdf",
    "ADI-LTC1042.pdf",
    "TJA1041.pdf",
    "Nexperia-74HCT1G08GW-Q100.pdf",
]

# SLOs from plan
SLO_PARSE_READY_S = 60.0
SLO_FIRST_TOOL_S = 15.0
SLO_FIRST_MESSAGE_S = 45.0
SLO_REPORT_MIN_CHARS = 800
SLO_LS_MAX = 1
SLO_GREP_MAX = 4
SLO_READ_PER_CHIP_MAX = 2

# login.js SPKI (DER) base64 — matches rsa.public used by /api/admin/authentication
PUB_DER_B64 = (
    "MFwwDQYJKoZIhvcNAQEBBQADSwAwSAJBAJfxev3T3AP8ClI38wYNWT37I+ut5sbeWD87"
    "9nE9ceq88Hk4DO6YFj+L20F1afuhxaaX/oaYcYhgxHRXvMDOz3kCAwEAAQ=="
)


def rsa_encrypt(plain: str) -> str:
    """RSA PKCS1v15 encrypt → base64 (same as JSEncrypt + login.js publicKey)."""
    import base64

    from cryptography.hazmat.primitives import serialization
    from cryptography.hazmat.primitives.asymmetric import padding

    key = serialization.load_der_public_key(base64.b64decode(PUB_DER_B64))
    return base64.b64encode(key.encrypt(plain.encode("utf-8"), padding.PKCS1v15())).decode(
        "ascii"
    )


def make_session() -> requests.Session:
    s = requests.Session()
    retries = Retry(total=2, backoff_factor=0.3, status_forcelist=[502, 503, 504])
    s.mount("https://", HTTPAdapter(max_retries=retries))
    s.mount("http://", HTTPAdapter(max_retries=retries))
    s.verify = False
    s.headers.update({"User-Agent": "e2e-pin2pin-pipeline/1.0"})
    return s


def pick_source_pdfs() -> List[Path]:
    found: List[Path] = []
    for name in SOURCE_PDF_CANDIDATES:
        p = PDF_DIR / name
        if p.is_file():
            found.append(p)
        if len(found) >= 2:
            break
    if len(found) < 2:
        # fallback: smallest pdfs
        cands = sorted(
            [
                (f.stat().st_size, f)
                for f in PDF_DIR.glob("*.pdf")
                if "mineru_" not in f.name and "e2e_" not in f.name
            ]
        )
        found = [p for _, p in cands[:2]]
    if len(found) < 2:
        raise RuntimeError(f"Need ≥2 PDFs under {PDF_DIR}")
    return found[:2]


def copy_as_e2e(src: Path, tag: str) -> Path:
    stamp = int(time.time())
    dest = PDF_DIR / f"e2e_{tag}_{stamp}.pdf"
    shutil.copy2(src, dest)
    return dest


def login(session: requests.Session, base: str) -> Dict[str, Any]:
    t0 = time.time()
    resp = session.post(
        f"{base}/api/admin/authentication",
        data={"username": rsa_encrypt(USER), "password": rsa_encrypt(PASSWORD)},
        timeout=30,
    )
    data = resp.json() if resp.content else {}
    ok = resp.status_code == 200 and int(data.get("status", -1)) == 0 and bool(session.cookies)
    return {
        "ok": ok,
        "status": resp.status_code,
        "api_status": data.get("status"),
        "message": data.get("message"),
        "elapsed_s": round(time.time() - t0, 3),
        "cookie_count": len(session.cookies),
    }


def session_clone(parent: requests.Session) -> requests.Session:
    """Thread-safe session with copied cookies (requests.Session is not thread-safe)."""
    s = make_session()
    s.cookies.update(parent.cookies)
    return s


def upload_one(session: requests.Session, base: str, path: Path) -> Dict[str, Any]:
    t0 = time.time()
    with path.open("rb") as f:
        resp = session.post(
            f"{base}/api/chip/pdf/upload",
            files={"file": (path.name, f, "application/pdf")},
            timeout=120,
        )
    data = resp.json() if resp.content else {}
    # BaseResponse: {status:0, data:[{fileName,...}, ...]}
    payload = data.get("data")
    file_name = path.name
    if isinstance(payload, list) and payload:
        file_name = payload[0].get("fileName") or payload[0].get("filename") or file_name
    elif isinstance(payload, dict):
        file_name = payload.get("fileName") or payload.get("filename") or file_name
    ok = resp.status_code == 200 and int(data.get("status", -1)) == 0
    return {
        "ok": ok,
        "status": resp.status_code,
        "api_status": data.get("status"),
        "elapsed_s": round(time.time() - t0, 3),
        "file_name": file_name,
        "local_path": str(path),
        "raw": data,
    }


def poll_parse(session: requests.Session, base: str, file_name: str, timeout_s: float) -> Dict[str, Any]:
    t0 = time.time()
    last: Dict[str, Any] = {}
    while time.time() - t0 < timeout_s:
        resp = session.get(
            f"{base}/api/chip/pdf/parse-status",
            params={"fileName": file_name},
            timeout=30,
        )
        data = resp.json() if resp.content else {}
        payload = data.get("data") if isinstance(data.get("data"), dict) else data
        last = payload if isinstance(payload, dict) else {"raw": data}
        status = str(last.get("parseStatus") or last.get("status") or "").lower()
        if status == "ready":
            return {
                "ok": True,
                "status": status,
                "elapsed_s": round(time.time() - t0, 3),
                "detail": last,
            }
        if status in ("failed", "error"):
            return {
                "ok": False,
                "status": status,
                "elapsed_s": round(time.time() - t0, 3),
                "detail": last,
            }
        time.sleep(1.0)
    return {
        "ok": False,
        "status": "timeout",
        "elapsed_s": round(time.time() - t0, 3),
        "detail": last,
    }


def get_markdown(session: requests.Session, base: str, file_name: str) -> Dict[str, Any]:
    t0 = time.time()
    resp = session.get(
        f"{base}/api/chip/pdf/markdown",
        params={"fileName": file_name},
        timeout=60,
    )
    data = {}
    try:
        data = resp.json() if resp.content else {}
    except Exception:
        return {
            "ok": False,
            "status": resp.status_code,
            "elapsed_s": round(time.time() - t0, 3),
            "chars": 0,
            "has_page_anchor": False,
            "has_heading": False,
            "preview": (resp.text or "")[:200],
            "error": "non-json response",
        }
    payload = data.get("data") if isinstance(data.get("data"), (dict, str)) else data
    text = ""
    if isinstance(payload, str):
        text = payload
    elif isinstance(payload, dict):
        text = str(payload.get("markdown") or payload.get("content") or payload.get("text") or "")
    has_anchor = "[Page" in text or bool(re.search(r"^#+\s", text, re.M))
    api_ok = int(data.get("status", -1)) == 0
    return {
        "ok": resp.status_code == 200 and api_ok and len(text) > 100 and has_anchor,
        "status": resp.status_code,
        "api_status": data.get("status"),
        "elapsed_s": round(time.time() - t0, 3),
        "chars": len(text),
        "has_page_anchor": "[Page" in text,
        "has_heading": bool(re.search(r"^#+\s", text, re.M)),
        "preview": text[:200].replace("\n", " "),
    }


def parse_sse_line(line: str) -> Optional[Dict[str, Any]]:
    line = line.strip()
    if not line or line.startswith(":"):
        return None
    if line.startswith("data:"):
        line = line[5:].strip()
    try:
        return json.loads(line)
    except json.JSONDecodeError:
        return None


def wait_rate_limit() -> None:
    """Non-admin users need ≥30s between compare calls (user_id=4 for test account)."""
    try:
        out = subprocess.check_output(
            [
                "bash",
                "-lc",
                "mysql -uroot -p'RushB@4355608' chip -N -e "
                "\"SELECT TIMESTAMPDIFF(SECOND, modify_time, NOW()) FROM chip_compare_record "
                "WHERE user_id=4 ORDER BY id DESC LIMIT 1;\" 2>/dev/null",
            ],
            text=True,
            timeout=10,
        ).strip()
        secs = int(out or "999")
    except Exception:
        secs = 0
    wait = max(0, 35 - secs)
    if wait > 0:
        print(f"[T4] rate-limit wait {wait}s (last compare {secs}s ago)...", flush=True)
        time.sleep(wait)
    else:
        print(f"[T4] rate-limit ok (last compare {secs}s ago)", flush=True)


def analyze_stream(
    session: requests.Session,
    base: str,
    file_names: List[str],
    part_numbers: List[str],
) -> Dict[str, Any]:
    wait_rate_limit()

    body = {
        "fileList": file_names,
        "chipPartNumberList": part_numbers,
        "stream": True,
        "language": "zh",
        "modelName": "deepseek-v4-flash",
        # unique prompt disables server-side compare cache for fair timing
        "userPrompt": "E2E_NOCACHE_%s" % int(time.time()),
    }
    t0 = time.time()
    first_tool_at: Optional[float] = None
    first_message_at: Optional[float] = None
    tools: List[Dict[str, Any]] = []
    messages: List[str] = []
    errors: List[str] = []
    finished = False
    raw_event_count = 0

    with session.post(
        f"{base}/api/chip/analyze/stream",
        json=body,
        stream=True,
        timeout=(30, 600),
        headers={"Accept": "text/event-stream"},
    ) as resp:
        if resp.status_code != 200:
            return {
                "ok": False,
                "http_status": resp.status_code,
                "error": resp.text[:500],
                "elapsed_s": round(time.time() - t0, 3),
            }
        buf = ""
        for chunk in resp.iter_content(chunk_size=None, decode_unicode=True):
            if chunk is None:
                continue
            if isinstance(chunk, bytes):
                chunk = chunk.decode("utf-8", errors="replace")
            buf += chunk
            while "\n" in buf:
                line, buf = buf.split("\n", 1)
                evt = parse_sse_line(line)
                if not evt:
                    continue
                raw_event_count += 1
                typ = str(evt.get("type") or "message").lower()
                content = evt.get("content")
                is_finished = bool(evt.get("finished") or evt.get("isFinished"))
                now = time.time() - t0
                if typ == "tool":
                    if first_tool_at is None:
                        first_tool_at = now
                    tools.append({"t": round(now, 3), "content": content})
                elif typ == "error":
                    errors.append(str(content))
                elif typ in ("message", "text", "") or typ == "null":
                    if content:
                        if first_message_at is None and str(content).strip():
                            first_message_at = now
                        messages.append(str(content))
                if is_finished:
                    finished = True
                    break
            if finished:
                break

    report = "".join(messages)
    # Count tool_execution_start only (content is JSON from buildToolSsePayload)
    ls_n = grep_n = read_n = 0
    read_by_chip: Dict[str, int] = {}
    for t in tools:
        raw = t.get("content")
        obj: Dict[str, Any] = {}
        if isinstance(raw, dict):
            obj = raw
        else:
            try:
                obj = json.loads(str(raw))
            except Exception:
                obj = {}
        phase = str(obj.get("phase") or "").lower()
        if phase and phase != "start":
            continue
        name = str(obj.get("toolName") or obj.get("name") or "").lower()
        args = obj.get("args") if isinstance(obj.get("args"), dict) else {}
        path_arg = str(args.get("path") or "").lower()
        if "datasheet_ls" in name or name.endswith("_ls") or name == "ls":
            ls_n += 1
        elif "datasheet_grep" in name or "grep" in name:
            grep_n += 1
        elif "datasheet_read" in name or name.endswith("_read") or name == "read":
            read_n += 1
            matched = False
            for i, fn in enumerate(file_names):
                stem = Path(fn).stem.lower()
                if stem and (stem in path_arg or fn.lower() in path_arg or f"ctx-{i+1}" in path_arg):
                    read_by_chip[fn] = read_by_chip.get(fn, 0) + 1
                    matched = True
            if not matched:
                read_by_chip["_unscoped"] = read_by_chip.get("_unscoped", 0) + 1

    has_heading = bool(re.search(r"^#+\s", report, re.M)) or "#" in report[:200]
    ok = (
        not errors
        and len(report) >= SLO_REPORT_MIN_CHARS
        and has_heading
        and first_message_at is not None
    )
    return {
        "ok": ok,
        "http_status": 200,
        "elapsed_s": round(time.time() - t0, 3),
        "first_tool_s": None if first_tool_at is None else round(first_tool_at, 3),
        "first_message_s": None if first_message_at is None else round(first_message_at, 3),
        "tool_count": len(tools),
        "ls_count": ls_n,
        "grep_count": grep_n,
        "read_count": read_n,
        "read_by_chip": read_by_chip,
        "message_chars": len(report),
        "has_heading": has_heading,
        "errors": errors,
        "finished": finished,
        "raw_event_count": raw_event_count,
        "report_preview": report[:400].replace("\n", " "),
        "tools_timeline": tools[:20],
    }


def check_pages(session: requests.Session, base: str) -> Dict[str, Any]:
    out: Dict[str, Any] = {}
    for path in ("/login", "/chip/compare"):
        t0 = time.time()
        resp = session.get(f"{base}{path}", timeout=30)
        text = resp.text or ""
        out[path] = {
            "status": resp.status_code,
            "elapsed_s": round(time.time() - t0, 3),
            "ok": resp.status_code == 200,
        }
        if path == "/chip/compare":
            out[path]["has_notebook_grid"] = "notebook-grid" in text
            out[path]["has_studio"] = "studio" in text.lower() or "id=\"studio\"" in text
            out[path]["has_library"] = "library" in text.lower()
            out[path]["dead_trace_modal"] = 'id="trace-modal"' in text
            out[path]["ok"] = (
                resp.status_code == 200
                and out[path]["has_notebook_grid"]
                and not out[path]["dead_trace_modal"]
            )
    return out


def check_journal_via() -> Dict[str, Any]:
    try:
        r = subprocess.run(
            ["journalctl", "-u", "spring_chip", "-n", "80", "--no-pager"],
            capture_output=True,
            text=True,
            timeout=15,
        )
        text = r.stdout or ""
        via_pi = "via=pi" in text or "via = pi" in text.lower()
        via_deepseek = "via=deepseek" in text or "fallback" in text.lower()
        return {"ok": True, "via_pi_seen": via_pi, "via_deepseek_hint": via_deepseek, "snip": text[-800:]}
    except Exception as e:
        return {"ok": False, "error": str(e)}


def score_slos(results: Dict[str, Any]) -> List[Dict[str, Any]]:
    rows = []
    parses = results.get("parses") or []
    for i, p in enumerate(parses):
        rows.append(
            {
                "metric": f"MinerU ready chip{i+1}",
                "target": f"≤ {SLO_PARSE_READY_S}s",
                "actual": p.get("elapsed_s"),
                "pass": bool(p.get("ok")) and float(p.get("elapsed_s") or 999) <= SLO_PARSE_READY_S,
            }
        )
    for i, m in enumerate(results.get("markdowns") or []):
        rows.append(
            {
                "metric": f"Markdown preview chip{i+1}",
                "target": "body + [Page] or #",
                "actual": f"chars={m.get('chars')} page={m.get('has_page_anchor')} h={m.get('has_heading')}",
                "pass": bool(m.get("ok")),
            }
        )
    a = results.get("analyze") or {}
    rows.append(
        {
            "metric": "SSE first tool",
            "target": f"≤ {SLO_FIRST_TOOL_S}s",
            "actual": a.get("first_tool_s"),
            "pass": a.get("first_tool_s") is not None
            and float(a["first_tool_s"]) <= SLO_FIRST_TOOL_S,
        }
    )
    rows.append(
        {
            "metric": "SSE first message",
            "target": f"≤ {SLO_FIRST_MESSAGE_S}s",
            "actual": a.get("first_message_s"),
            "pass": a.get("first_message_s") is not None
            and float(a["first_message_s"]) <= SLO_FIRST_MESSAGE_S,
        }
    )
    rows.append(
        {
            "metric": "Tool budget ls",
            "target": f"≤ {SLO_LS_MAX}",
            "actual": a.get("ls_count"),
            "pass": int(a.get("ls_count") or 0) <= SLO_LS_MAX,
        }
    )
    rows.append(
        {
            "metric": "Tool budget grep",
            "target": f"≤ {SLO_GREP_MAX}",
            "actual": a.get("grep_count"),
            "pass": int(a.get("grep_count") or 0) <= SLO_GREP_MAX,
        }
    )
    read_by = a.get("read_by_chip") or {}
    max_read = 0
    for k, v in read_by.items():
        if k.startswith("_"):
            continue
        max_read = max(max_read, int(v or 0))
    # If unscoped only, use total reads / 2 heuristic
    if max_read == 0 and int(a.get("read_count") or 0) > 0:
        max_read = int(a.get("read_count") or 0)
    rows.append(
        {
            "metric": "Tool budget read/chip",
            "target": f"≤ {SLO_READ_PER_CHIP_MAX}",
            "actual": f"max={max_read} by={read_by} total={a.get('read_count')}",
            "pass": max_read <= SLO_READ_PER_CHIP_MAX,
        }
    )
    rows.append(
        {
            "metric": "Report quality",
            "target": f"≥{SLO_REPORT_MIN_CHARS} chars + heading",
            "actual": f"chars={a.get('message_chars')} heading={a.get('has_heading')}",
            "pass": int(a.get("message_chars") or 0) >= SLO_REPORT_MIN_CHARS
            and bool(a.get("has_heading")),
        }
    )
    rows.append(
        {
            "metric": "No SSE error",
            "target": "none",
            "actual": a.get("errors") or [],
            "pass": not (a.get("errors")),
        }
    )
    pages = results.get("pages") or {}
    for path, info in pages.items():
        rows.append(
            {
                "metric": f"Page {path}",
                "target": "200 + layout OK",
                "actual": info,
                "pass": bool(info.get("ok")),
            }
        )
    return rows


def render_report(label: str, results: Dict[str, Any], slo_rows: List[Dict[str, Any]], prev: Optional[dict]) -> str:
    now = datetime.now(timezone.utc).astimezone().strftime("%Y-%m-%d %H:%M:%S %z")
    passed = sum(1 for r in slo_rows if r["pass"])
    total = len(slo_rows)
    lines = [
        f"# Pin2Pin E2E Pipeline Report — {label}",
        "",
        f"- Time: {now}",
        f"- Base URL: `{results.get('base_url')}`",
        f"- SLO pass: **{passed}/{total}**",
        "",
        "## SLO Scorecard",
        "",
        "| Metric | Target | Actual | Pass |",
        "|--------|--------|--------|------|",
    ]
    for r in slo_rows:
        actual = r.get("actual")
        if isinstance(actual, (dict, list)):
            actual = json.dumps(actual, ensure_ascii=False)[:80]
        lines.append(
            f"| {r['metric']} | {r['target']} | {actual} | {'✅' if r['pass'] else '❌'} |"
        )

    lines += ["", "## Steps", ""]
    lines.append(f"### T1 Login\n```json\n{json.dumps(results.get('login'), ensure_ascii=False, indent=2)}\n```\n")
    lines.append(f"### T2 Upload\n```json\n{json.dumps(results.get('uploads'), ensure_ascii=False, indent=2)}\n```\n")
    lines.append(f"### T2 Parse\n```json\n{json.dumps(results.get('parses'), ensure_ascii=False, indent=2)}\n```\n")
    lines.append(f"### T3 Markdown\n```json\n{json.dumps(results.get('markdowns'), ensure_ascii=False, indent=2)}\n```\n")
    a = dict(results.get("analyze") or {})
    a.pop("tools_timeline", None)
    a.pop("report_preview", None)
    lines.append(f"### T4 Analyze SSE\n```json\n{json.dumps(a, ensure_ascii=False, indent=2)}\n```\n")
    if (results.get("analyze") or {}).get("report_preview"):
        lines.append(f"Report preview:\n\n> {(results['analyze']['report_preview'])}\n")
    lines.append(f"### T5 Pages\n```json\n{json.dumps(results.get('pages'), ensure_ascii=False, indent=2)}\n```\n")
    lines.append(f"### Journal\n```json\n{json.dumps(results.get('journal'), ensure_ascii=False, indent=2)[:1500]}\n```\n")

    gaps = [r for r in slo_rows if not r["pass"]]
    lines += ["", "## Gaps (failed SLOs)", ""]
    if not gaps:
        lines.append("All SLOs passed.")
    else:
        for g in gaps:
            lines.append(f"- **{g['metric']}**: target `{g['target']}`, actual `{g['actual']}`")

    if prev:
        lines += ["", "## Before / After Comparison", ""]
        lines.append("| Metric | Before | After | Δ |")
        lines.append("|--------|--------|-------|---|")
        prev_analyze = (prev.get("analyze") or {})
        cur_analyze = (results.get("analyze") or {})
        for key, label_m in [
            ("first_tool_s", "First tool (s)"),
            ("first_message_s", "First message (s)"),
            ("elapsed_s", "Total analyze (s)"),
            ("tool_count", "Tool events"),
            ("message_chars", "Report chars"),
            ("ls_count", "ls count"),
            ("grep_count", "grep count"),
        ]:
            b = prev_analyze.get(key)
            a_v = cur_analyze.get(key)
            delta = ""
            if isinstance(b, (int, float)) and isinstance(a_v, (int, float)):
                delta = round(a_v - b, 3)
            lines.append(f"| {label_m} | {b} | {a_v} | {delta} |")
        prev_pass = prev.get("slo_pass")
        lines.append(f"| SLO pass | {prev_pass} | {passed}/{total} | |")

    lines += ["", "## Raw JSON", "", "```json", json.dumps(results, ensure_ascii=False, indent=2)[:50000], "```", ""]
    return "\n".join(lines)


def main() -> int:
    import urllib3

    urllib3.disable_warnings(urllib3.exceptions.InsecureRequestWarning)

    ap = argparse.ArgumentParser()
    ap.add_argument("--base-url", default=os.environ.get("E2E_BASE_URL", BASE_DEFAULT))
    ap.add_argument(
        "--report",
        default="/home/chip-source/artifacts/e2e-pin2pin-pipeline-report.md",
    )
    ap.add_argument("--label", default="run")
    ap.add_argument("--json-out", default="")
    ap.add_argument("--prev-json", default="", help="Previous run JSON for before/after section")
    args = ap.parse_args()
    base = args.base_url.rstrip("/")

    results: Dict[str, Any] = {
        "base_url": base,
        "label": args.label,
        "started_at": datetime.now(timezone.utc).isoformat(),
    }

    session = make_session()

    # T1
    print("[T1] login...", flush=True)
    results["login"] = login(session, base)
    if not results["login"]["ok"]:
        print("LOGIN FAILED", results["login"], flush=True)
        # continue anyway to capture page checks

    # T2 concurrent upload
    print("[T2] prepare + upload...", flush=True)
    srcs = pick_source_pdfs()
    copies = [copy_as_e2e(srcs[0], "a"), copy_as_e2e(srcs[1], "b")]
    results["source_pdfs"] = [str(p) for p in copies]

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as ex:
        futs = [ex.submit(upload_one, session_clone(session), base, p) for p in copies]
        uploads = [f.result() for f in futs]
    results["uploads"] = uploads
    file_names = [u["file_name"] for u in uploads]

    print("[T2] poll parse...", flush=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as ex:
        futs = [
            ex.submit(poll_parse, session_clone(session), base, fn, SLO_PARSE_READY_S + 30)
            for fn in file_names
        ]
        parses = [f.result() for f in futs]
    results["parses"] = parses
    results["file_names"] = file_names

    # T3 markdown
    print("[T3] markdown...", flush=True)
    results["markdowns"] = [get_markdown(session, base, fn) for fn in file_names]

    # T4 analyze
    print("[T4] analyze stream...", flush=True)
    stamp = int(time.time())
    parts = ["E2E-CHIP-A-%s" % stamp, "E2E-CHIP-B-%s" % stamp]
    results["analyze"] = analyze_stream(session, base, file_names, parts)
    results["chip_part_numbers"] = parts

    # T5 pages
    print("[T5] pages...", flush=True)
    results["pages"] = check_pages(session, base)
    results["journal"] = check_journal_via()

    slo_rows = score_slos(results)
    results["slo_rows"] = slo_rows
    results["slo_pass"] = f"{sum(1 for r in slo_rows if r['pass'])}/{len(slo_rows)}"
    results["finished_at"] = datetime.now(timezone.utc).isoformat()

    prev = None
    if args.prev_json and Path(args.prev_json).is_file():
        prev = json.loads(Path(args.prev_json).read_text(encoding="utf-8"))

    report = render_report(args.label, results, slo_rows, prev)
    report_path = Path(args.report)
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(report, encoding="utf-8")

    json_path = Path(args.json_out) if args.json_out else report_path.with_suffix(".json")
    json_path.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"Report: {report_path}", flush=True)
    print(f"JSON:   {json_path}", flush=True)
    print(f"SLO:    {results['slo_pass']}", flush=True)
    return 0 if all(r["pass"] for r in slo_rows) else 1


if __name__ == "__main__":
    sys.exit(main())
