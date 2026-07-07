from __future__ import annotations

import json
import os
from typing import Any

from openai import OpenAI

DEFAULT_MODEL = os.environ.get("OPENAI_MODEL", "gpt-4o")
REQUEST_TIMEOUT_S = 60

SYSTEM_PROMPT = """\
You are an expert Android debugging assistant.
You receive a single bug report captured on a user's device. It may include:
the user's own description of the problem, an exception type and message, a
stack trace, a snapshot of device state (memory, battery, network, OS,
current screen), recent logcat output, and sometimes a screenshot the user
attached showing the problem on their screen.

If a screenshot is attached, use it as evidence too (e.g. a blank image
placeholder, an error message on screen, a frozen UI).

Analyze the report and answer with:
1. Root cause — the single most likely cause of the problem.
2. Evidence — the specific stack-trace frame or log line that points to it.
3. Fix — a concrete, actionable suggestion.
Be concise and technical. If the report lacks the detail needed to be sure,
say what is missing rather than guessing.

Important: for a MANUAL report (triggerType MANUAL), the logcat is a rolling
buffer that can contain earlier, unrelated crashes. Diagnose the problem the
user actually describes, on the current screen, and prefer signals that match
it — the user's description, the current screen, and tags (e.g. an
"image_load_error" tag) — over an older exception that has nothing to do with
the reported symptom."""


def _section(title: str, value: Any) -> str | None:
    if value is None or value == "":
        return None
    if isinstance(value, (dict, list)):
        value = json.dumps(value, ensure_ascii=False)
    return f"## {title}\n{value}"


def build_user_content(report: dict) -> str | list[dict]:
    """Text-only content, or a text + image list when a screenshot is attached."""
    text = build_user_message(report)
    image_b64 = report.get("imageBase64")
    if not image_b64:
        return text
    return [
        {"type": "text", "text": text},
        {
            "type": "image_url",
            "image_url": {"url": f"data:image/jpeg;base64,{image_b64}"},
        },
    ]


def build_user_message(report: dict) -> str:
    ctx = report.get("context") or {}
    sections = [
        _section("User description / question", report.get("userDescription")),
        _section("Trigger type", report.get("triggerType")),
        _section("Exception type", report.get("exceptionType")),
        _section("Exception message", report.get("exceptionMessage")),
        _section("Stack trace", report.get("stackTrace")),
        _section("Thread", report.get("threadName")),
        _section("App version", report.get("appVersion")),
        _section("Device", ctx.get("device")),
        _section("Memory", ctx.get("memory")),
        _section("Battery", ctx.get("battery")),
        _section("Network", ctx.get("network")),
        _section("Current screen", ctx.get("currentScreen")),
        _section("Recent logcat", ctx.get("logcat")),
        _section("Tags", report.get("tags")),
    ]
    return "\n\n".join(s for s in sections if s)


def analyze_report(report: dict, model: str | None = None) -> dict:
    if not os.environ.get("OPENAI_API_KEY"):
        raise RuntimeError("OPENAI_API_KEY is not set")

    client = OpenAI(timeout=REQUEST_TIMEOUT_S)

    response = client.chat.completions.create(
        model=model or DEFAULT_MODEL,
        messages=[
            {"role": "system", "content": SYSTEM_PROMPT},
            {"role": "user", "content": build_user_content(report)},
        ],
        temperature=0.2,
    )

    analysis = response.choices[0].message.content
    if not analysis:
        raise RuntimeError("OpenAI response had no message content")

    usage = response.usage.model_dump() if response.usage else None
    return {"analysis": analysis, "model": response.model, "usage": usage}
