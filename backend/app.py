from __future__ import annotations

import json
import os
import re
import threading
from collections import Counter
from datetime import datetime, timezone

from flask import Flask, abort, jsonify, render_template, request

import db
from analyzer import DEFAULT_MODEL, analyze_report
from auth import (
    api_key_status,
    portal_auth_status,
    require_api_key,
    require_portal_auth,
)

PORT = int(os.environ.get("PORT", "8080"))
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "received")
ANALYZE_ON_UPLOAD = os.environ.get("ANALYZE_ON_UPLOAD", "true").lower() != "false"
os.makedirs(OUT_DIR, exist_ok=True)

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 8 * 1024 * 1024  # headroom for an attached screenshot


# --------------------------------------------------------------------------- #
# Helpers
# --------------------------------------------------------------------------- #
def _now() -> str:
    return datetime.now(timezone.utc).isoformat()


def _report_from_request() -> dict:
    report = request.get_json(silent=True)
    if not isinstance(report, dict):
        raise ValueError("body must be a JSON object")
    return report


def _friendly_title(report: dict) -> str:
    ctx = report.get("context") or {}
    screen = ctx.get("currentScreen")
    if report.get("triggerType") == "CRASH":
        exc = report.get("exceptionType") or "Crash"
        short = exc.rsplit(".", 1)[-1]
        return f"{short} in {screen}" if screen else short
    desc = (report.get("userDescription") or "").strip()
    if desc:
        return desc if len(desc) <= 70 else desc[:67] + "…"
    return f"Manual report in {screen}" if screen else "Manual report"


_FRAME_RE = re.compile(r"at\s+([\w$.]+)\.([\w$<>]+)\(([^)]*)\)")


def _crash_location(report: dict) -> dict | None:
    trace = report.get("stackTrace") or ""
    frames = _FRAME_RE.findall(trace)
    if not frames:
        return None
    pkg = ((report.get("context") or {}).get("app") or {}).get("packageName") or ""
    chosen = next((f for f in frames if pkg and f[0].startswith(pkg)), frames[0])
    cls, method, location = chosen
    return {
        "class": cls,
        "short_class": cls.rsplit(".", 1)[-1],
        "method": method,
        "location": location,
        "in_app": bool(pkg and cls.startswith(pkg)),
    }


def _dashboard_stats(docs: list[dict]) -> dict:
    crashes = manual = diagnosed = 0
    by_day: dict[str, dict[str, int]] = {}
    exc, device, osver, screen = Counter(), Counter(), Counter(), Counter()
    devices: set[str] = set()

    for d in docs:
        rep = d.get("report") or {}
        ctx = rep.get("context") or {}
        dev = ctx.get("device") or {}
        is_crash = rep.get("triggerType") == "CRASH"
        crashes += is_crash
        manual += not is_crash
        if d.get("analysis"):
            diagnosed += 1

        day = (d.get("received_at") or "")[:10]
        if day:
            bucket = by_day.setdefault(day, {"crash": 0, "manual": 0})
            bucket["crash" if is_crash else "manual"] += 1

        if is_crash and rep.get("exceptionType"):
            exc[rep["exceptionType"].rsplit(".", 1)[-1]] += 1
        model = " ".join(x for x in (dev.get("manufacturer"), dev.get("model")) if x)
        if model:
            device[model] += 1
            devices.add(model)
        if dev.get("osVersion"):
            osver[f"Android {dev['osVersion']}"] += 1
        if ctx.get("currentScreen"):
            screen[ctx["currentScreen"]] += 1

    days = sorted(by_day)
    total = len(docs)

    def top(counter: Counter, n: int = 6) -> dict:
        items = counter.most_common(n)
        return {"labels": [k for k, _ in items], "values": [v for _, v in items]}

    return {
        "total": total,
        "crashes": crashes,
        "manual": manual,
        "diagnosed": diagnosed,
        "diagnosed_pct": round(diagnosed / total * 100) if total else 0,
        "unique_devices": len(devices),
        "timeline": {
            "labels": days,
            "crash": [by_day[d]["crash"] for d in days],
            "manual": [by_day[d]["manual"] for d in days],
        },
        "top_exceptions": top(exc),
        "devices": top(device),
        "os": top(osver),
        "screens": top(screen),
    }


def _record_path(report: dict) -> str:
    report_id = str(report.get("id") or "unknown")
    trigger_type = str(report.get("triggerType") or "unknown")
    safe_id = re.sub(r"[^A-Za-z0-9_-]", "_", report_id)
    return os.path.join(OUT_DIR, f"{trigger_type}_{safe_id}.json")


def _write_record(path: str, record: dict) -> None:
    with open(path, "w", encoding="utf-8") as f:
        json.dump(record, f, indent=2, ensure_ascii=False)


def _read_record(path: str) -> dict:
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f)


def _analyze_in_background(report: dict, path: str, model: str) -> None:
    report_id = str(report.get("id") or "unknown")
    try:
        result = analyze_report(report, model=model)
        analysis = {**result, "analyzed_at": _now()}
        record = _read_record(path)
        record["analysis"] = analysis
        record["analysis_error"] = None
        _write_record(path, record)
        _safe_db(lambda: db.set_analysis(report_id, analysis=analysis))
        tokens = (result.get("usage") or {}).get("total_tokens")
        app.logger.info("bg   analyzed %s  (%s)", report_id, f"{tokens} tokens" if tokens else "ok")
    except Exception as exc:
        try:
            record = _read_record(path)
            record["analysis_error"] = str(exc)
            _write_record(path, record)
        except Exception:
            pass
        _safe_db(lambda: db.set_analysis(report_id, error=str(exc)))
        app.logger.info("bg   analysis failed for %s: %s", report_id, exc)


def _safe_db(fn):
    try:
        return fn()
    except Exception as exc:
        app.logger.warning("mongo unavailable: %s", exc)
        return None


# --------------------------------------------------------------------------- #
# API routes (SDK)
# --------------------------------------------------------------------------- #
@app.post("/reports")
@require_api_key
def receive_report():
    try:
        report = _report_from_request()
    except ValueError as exc:
        app.logger.info("400  rejected malformed report (%s)", exc)
        return jsonify(error="invalid json"), 400

    received_at = _now()
    path = _record_path(report)
    _write_record(path, {
        "report": report,
        "received_at": received_at,
        "analysis": None,
        "analysis_error": None,
    })
    _safe_db(lambda: db.upsert_report(report, received_at))

    report_id = str(report.get("id") or "unknown")
    trigger_type = str(report.get("triggerType") or "unknown")
    app.logger.info("200  stored %s report %s", trigger_type, report_id)

    if ANALYZE_ON_UPLOAD and os.environ.get("OPENAI_API_KEY"):
        model = os.environ.get("OPENAI_MODEL", DEFAULT_MODEL)
        threading.Thread(
            target=_analyze_in_background, args=(report, path, model), daemon=True
        ).start()

    return jsonify(status="stored", id=report_id), 200


@app.post("/analyze")
@require_api_key
def analyze():
    try:
        report = _report_from_request()
    except ValueError as exc:
        app.logger.info("400  rejected malformed analyze request (%s)", exc)
        return jsonify(error="invalid json"), 400

    if not os.environ.get("OPENAI_API_KEY"):
        app.logger.info("500  /analyze called but OPENAI_API_KEY is not set")
        return jsonify(error="OPENAI_API_KEY is not set on the server"), 500

    report_id = str(report.get("id") or "unknown")
    model = os.environ.get("OPENAI_MODEL", DEFAULT_MODEL)
    app.logger.info("...  analyzing report %s with %s", report_id, model)
    try:
        result = analyze_report(report, model=model)
    except Exception as exc:
        app.logger.info("502  analysis failed for %s: %s", report_id, exc)
        return jsonify(error=str(exc)), 502

    tokens = (result.get("usage") or {}).get("total_tokens")
    app.logger.info("200  analyzed report %s  (%s)", report_id, f"{tokens} tokens" if tokens else "ok")
    return jsonify(id=report_id, **result), 200


# --------------------------------------------------------------------------- #
# Portal routes (browser)
# --------------------------------------------------------------------------- #
@app.get("/")
@require_portal_auth
def portal_index():
    db_error = None
    reports: list[dict] = []
    try:
        for d in db.list_reports():
            rep = d.get("report") or {}
            ctx = rep.get("context") or {}
            reports.append({
                "id": d.get("_id"),
                "title": _friendly_title(rep),
                "trigger_type": rep.get("triggerType") or d.get("trigger_type"),
                "exception_type": rep.get("exceptionType"),
                "exception_message": rep.get("exceptionMessage"),
                "user_description": rep.get("userDescription"),
                "current_screen": ctx.get("currentScreen"),
                "received_at": d.get("received_at"),
                "has_analysis": bool(d.get("analysis")),
                "has_error": bool(d.get("analysis_error")),
            })
    except Exception as exc:
        db_error = str(exc)
    return render_template("index.html", reports=reports, db_error=db_error)


@app.get("/reports/<report_id>")
@require_portal_auth
def portal_detail(report_id):
    try:
        doc = db.get_report(report_id)
    except Exception as exc:
        return render_template("index.html", reports=[], db_error=str(exc))
    if not doc:
        abort(404)

    report = doc.get("report") or {}
    analysis = doc.get("analysis")
    return render_template(
        "detail.html",
        report_id=report_id,
        title=_friendly_title(report),
        report=report,
        crash_location=_crash_location(report),
        received_at=doc.get("received_at"),
        analysis=analysis,
        analysis_error=doc.get("analysis_error"),
    )


@app.get("/dashboard")
@require_portal_auth
def portal_dashboard():
    db_error = None
    stats = None
    try:
        stats = _dashboard_stats(db.list_reports())
    except Exception as exc:
        db_error = str(exc)
    return render_template("dashboard.html", stats=stats, db_error=db_error)


if __name__ == "__main__":
    key_set = bool(os.environ.get("OPENAI_API_KEY"))
    model = os.environ.get("OPENAI_MODEL", DEFAULT_MODEL)
    try:
        db.ping()
        db.ensure_indexes()
        mongo_status = f"connected ({db.MONGODB_URI} / {db.MONGODB_DB})"
    except Exception as exc:
        mongo_status = f"UNREACHABLE ({db.MONGODB_URI}) — uploads still work, portal will warn"
        app.logger.warning("MongoDB not reachable at startup: %s", exc)

    print(f"AI Debugger backend + portal on http://0.0.0.0:{PORT}")
    print(f"  Portal (browser)      http://localhost:{PORT}/")
    print(f"  POST reports to       http://localhost:{PORT}/reports")
    print(f"  Analyze a report at   http://localhost:{PORT}/analyze")
    print(f"  From the emulator use http://10.0.2.2:{PORT}/...")
    print(f"  Stored records go to  {OUT_DIR}")
    print(f"  MongoDB:              {mongo_status}")
    print(f"  OpenAI analysis:      {'enabled (' + model + ')' if key_set else 'disabled (set OPENAI_API_KEY)'}")
    print(f"  Auto-analyze uploads: {'on' if (ANALYZE_ON_UPLOAD and key_set) else 'off'}")
    print(f"  API-key auth:         {api_key_status()}")
    print(f"  Portal login:         {portal_auth_status()}")
    app.run(host="0.0.0.0", port=PORT)
