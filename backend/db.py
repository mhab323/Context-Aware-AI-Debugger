
from __future__ import annotations

import os
from typing import Optional

from pymongo import DESCENDING, MongoClient

MONGODB_URI = os.environ.get("MONGODB_URI", "mongodb://localhost:27017")
MONGODB_DB = os.environ.get("MONGODB_DB", "ai_debugger")

_client: MongoClient = MongoClient(MONGODB_URI, serverSelectionTimeoutMS=3000)
_reports = _client[MONGODB_DB]["reports"]


def ping() -> None:
    _client.admin.command("ping")


def ensure_indexes() -> None:
    _reports.create_index([("received_at", DESCENDING)])


def upsert_report(report: dict, received_at: str) -> None:
    report_id = str(report.get("id") or "unknown")
    _reports.update_one(
        {"_id": report_id},
        {
            "$set": {
                "trigger_type": report.get("triggerType"),
                "received_at": received_at,
                "report": report,
            },
            "$setOnInsert": {"analysis": None, "analysis_error": None},
        },
        upsert=True,
    )


def set_analysis(
    report_id: str,
    analysis: Optional[dict] = None,
    error: Optional[str] = None,
) -> None:
    if analysis is not None:
        _reports.update_one(
            {"_id": report_id},
            {"$set": {"analysis": analysis, "analysis_error": None}},
        )
    else:
        _reports.update_one(
            {"_id": report_id},
            {"$set": {"analysis_error": error}},
        )


def list_reports() -> list[dict]:
    return list(_reports.find().sort("received_at", DESCENDING))


def get_report(report_id: str) -> Optional[dict]:
    return _reports.find_one({"_id": report_id})
