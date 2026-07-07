from __future__ import annotations

import hmac
import os
from functools import wraps

from flask import Response, jsonify, request


# --------------------------------------------------------------------------- #
# API keys — SDK → backend (Bearer token)
# --------------------------------------------------------------------------- #
def _load_api_keys() -> set[str]:
    raw = os.environ.get("API_KEYS", "")
    return {k.strip() for k in raw.split(",") if k.strip()}


API_KEYS: set[str] = _load_api_keys()
API_KEYS_DEFAULTED = not API_KEYS
if API_KEYS_DEFAULTED:
    API_KEYS = {"demo-api-key-123"}


def _bearer_token(header: str) -> str:
    return header[7:].strip() if header[:7].lower() == "bearer " else ""


def _valid_api_key(presented: str) -> bool:
    return any(hmac.compare_digest(presented, key) for key in API_KEYS)


def require_api_key(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        token = _bearer_token(request.headers.get("Authorization", ""))
        if not token or not _valid_api_key(token):
            return jsonify(error="unauthorized: missing or invalid API key"), 401
        return fn(*args, **kwargs)
    return wrapper


# --------------------------------------------------------------------------- #
# Portal — developer's browser (HTTP Basic auth)
# --------------------------------------------------------------------------- #
PORTAL_USER = os.environ.get("PORTAL_USER", "admin")
PORTAL_PASSWORD = os.environ.get("PORTAL_PASSWORD")
PORTAL_AUTH_ENABLED = bool(PORTAL_PASSWORD)


def _portal_credentials_ok(auth) -> bool:
    if auth is None:
        return False
    user_ok = hmac.compare_digest(auth.username or "", PORTAL_USER)
    pass_ok = hmac.compare_digest(auth.password or "", PORTAL_PASSWORD or "")
    return user_ok and pass_ok


def require_portal_auth(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        if not PORTAL_AUTH_ENABLED:
            return fn(*args, **kwargs)
        if not _portal_credentials_ok(request.authorization):
            return Response(
                "Authentication required.",
                401,
                {"WWW-Authenticate": 'Basic realm="AI Debugger Portal"'},
            )
        return fn(*args, **kwargs)
    return wrapper


def api_key_status() -> str:
    n = len(API_KEYS)
    if API_KEYS_DEFAULTED:
        return f"default demo key only — set API_KEYS to override ({n} key)"
    return f"enabled ({n} key{'s' if n != 1 else ''} from API_KEYS)"


def portal_auth_status() -> str:
    if PORTAL_AUTH_ENABLED:
        return f"enabled (user '{PORTAL_USER}')"
    return "open — set PORTAL_PASSWORD to require a login"
