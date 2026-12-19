from __future__ import annotations

import base64
import hashlib
import hmac
import time

import httpx


def gen_sign(secret: str, timestamp: str) -> str:
    string_to_sign = f"{timestamp}\n{secret}"
    hmac_code = hmac.new(string_to_sign.encode("utf-8"), digestmod=hashlib.sha256).digest()
    return base64.b64encode(hmac_code).decode("utf-8")


def build_card(title: str, sections: list[dict], *, template: str = "blue", public_url: str = "") -> dict:
    elements: list[dict] = []
    for section in sections:
        name = section.get("name", "")
        lines = section.get("lines") or []
        if not lines:
            continue
        body = "**" + name + "**\n" + "\n".join(lines)
        elements.append({"tag": "div", "text": {"tag": "lark_md", "content": body}})
        elements.append({"tag": "hr"})
    if not sections:
        elements.append({"tag": "div", "text": {"tag": "lark_md", "content": "今天没有需要提醒的事项。"}})
    if public_url:
        elements.append(
            {
                "tag": "action",
                "actions": [
                    {
                        "tag": "button",
                        "text": {"tag": "plain_text", "content": "打开人生时间线"},
                        "type": "primary",
                        "url": public_url,
                    }
                ],
            }
        )
    return {
        "msg_type": "interactive",
        "card": {
            "config": {"wide_screen_mode": True},
            "header": {"title": {"tag": "plain_text", "content": title}, "template": template},
            "elements": elements,
        },
    }


def send_webhook(webhook_url: str, payload: dict, secret: str = "", *, timeout: float = 10.0) -> dict:
    url = webhook_url.strip()
    body = dict(payload)
    if secret:
        ts = str(int(time.time()))
        body["timestamp"] = ts
        body["sign"] = gen_sign(secret, ts)
    resp = httpx.post(url, json=body, timeout=timeout)
    resp.raise_for_status()
    try:
        data = resp.json()
    except Exception:
        data = {"raw": resp.text[:500]}
    code = data.get("code", data.get("StatusCode", 0))
    if code not in (0, None):
        raise RuntimeError(f"飞书返回错误 code={code} msg={data.get('msg') or data.get('StatusMessage') or data}")
    return data
