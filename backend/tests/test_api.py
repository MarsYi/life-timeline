import io
import json
from datetime import date, timedelta

from PIL import Image

from app.services.login_guard import login_guard
from app.timeutil import today_local

CSRF = {"X-Requested-With": "life-timeline"}
BIRTHDAY = "00000000-0000-4000-8000-000000000001"
DOC = "00000000-0000-4000-8000-000000000002"
CAR = "00000000-0000-4000-8000-000000000003"
APPLIANCE = "00000000-0000-4000-8000-000000000007"


def png_bytes(color=(200, 30, 30), size=(64, 48)):
    buf = io.BytesIO()
    Image.new("RGB", size, color).save(buf, format="PNG")
    return buf.getvalue()


def test_auth_csrf_and_rate_limit(client):
    r = client.post("/api/auth/login", json={"password": "test-pass-123"})
    assert r.status_code == 403
    r = client.get("/api/events")
    assert r.status_code == 401
    login_guard.clear()
    for i in range(4):
        r = client.post("/api/auth/login", json={"password": "wrong"}, headers=CSRF)
        assert r.status_code == 401
    # 第 5 次失败：该 IP 进入永久黑名单
    r = client.post("/api/auth/login", json={"password": "wrong"}, headers=CSRF)
    assert r.status_code == 403 and "黑名单" in r.json()["detail"]
    # 黑名单生效：正确密码、其它接口、静态资源一律 403
    r = client.post("/api/auth/login", json={"password": "test-pass-123"}, headers=CSRF)
    assert r.status_code == 403
    assert client.get("/api/events").status_code == 403
    assert client.get("/").status_code == 403
    # 解封后恢复正常
    from app.db import SessionLocal
    from app.services.login_guard import unblacklist_ip
    db = SessionLocal()
    try:
        assert unblacklist_ip(db, "testclient") is True
    finally:
        db.close()
    login_guard.clear()
    r = client.post("/api/auth/login", json={"password": "test-pass-123"}, headers=CSRF)
    assert r.status_code == 200
    assert "lt_session" in r.cookies or r.cookies.get("lt_session")
    assert client.get("/api/auth/me").json()["user"]["username"] == "admin"
    # 安全响应头
    r = client.get("/")
    assert r.headers["X-Content-Type-Options"] == "nosniff"
    assert r.headers["X-Frame-Options"] == "DENY"
    assert "default-src 'self'" in r.headers["Content-Security-Policy"]
    # 默认不开放接口文档（未注册 /docs、/openapi.json 路由）
    from app.main import app as _app
    assert _app.docs_url is None and _app.openapi_url is None


def test_client_ip_trusted_proxy():
    from app.security import get_client_ip

    class _Req:
        def __init__(self, peer, xff=""):
            self.client = type("C", (), {"host": peer})()
            self.headers = {"x-forwarded-for": xff}

    # 来自公网直连：忽略伪造的 X-Forwarded-For
    assert get_client_ip(_Req("203.0.113.9", "1.2.3.4")) == "203.0.113.9"
    # 来自可信代理（Docker 内网）：取 XFF 最右侧第一个非可信地址
    assert get_client_ip(_Req("172.18.0.2", "1.2.3.4")) == "1.2.3.4"
    assert get_client_ip(_Req("172.18.0.2", "6.6.6.6, 198.51.100.7, 172.18.0.2")) == "198.51.100.7"


def test_health_ok(client):
    r = client.get("/api/health")
    assert r.status_code == 200 and r.json()["db"] == "ok"


def test_event_lifecycle(auth_client):
    c = auth_client
    today = today_local()
    # 一次性逾期事项
    r = c.post("/api/events", json={
        "title": "换身份证", "category_id": DOC, "next_due_date": (today - timedelta(days=2)).isoformat(),
        "repeat_unit": "none", "lead_days": 7,
    }, headers=CSRF)
    assert r.status_code == 201, r.text
    once = r.json()
    assert once["status"] == "overdue" and once["days_until"] == -2
    assert once["repeat_label"] == "不重复"
    r = c.post(f"/api/events/{once['id']}/complete", json={"note": "已办好"}, headers=CSRF)
    assert r.status_code == 200, r.text
    done = r.json()
    assert done["archived"] is True and done["status"] == "completed"
    assert len(done["logs"]) == 1 and done["logs"][0]["note"] == "已办好"

    # 固定年度事件
    due = today + timedelta(days=3)
    r = c.post("/api/events", json={
        "title": "爸爸生日", "category_id": BIRTHDAY, "next_due_date": due.isoformat(),
        "repeat_unit": "year", "repeat_interval": 1, "repeat_mode": "fixed_schedule", "lead_days": 7,
    }, headers=CSRF)
    assert r.status_code == 201, r.text
    annual = r.json()
    assert annual["status"] == "upcoming"
    assert annual["repeat_label"] == "每年（固定日期）"
    r = c.post(f"/api/events/{annual['id']}/complete", json={"done_on": due.isoformat()}, headers=CSRF)
    assert r.status_code == 200
    assert date.fromisoformat(r.json()["next_due_date"]) == date(due.year + 1, due.month, due.day)

    # 纪念日：录入的是最初发生的日期，自动滚到下一个周年日提醒，不显示逾期
    original = today - timedelta(days=200)
    rolled = date(original.year + 1, original.month, original.day)
    r = c.post("/api/events", json={
        "title": "结婚纪念日", "category_id": BIRTHDAY, "next_due_date": original.isoformat(),
        "repeat_unit": "year", "repeat_interval": 1, "repeat_mode": "fixed_schedule", "lead_days": 7,
    }, headers=CSRF)
    assert r.status_code == 201, r.text
    anniv = r.json()
    assert anniv["next_due_date"] == rolled.isoformat()
    assert anniv["status"] != "overdue" and anniv["days_until"] == (rolled - today).days

    # 完成后推进的月周期保养
    r = c.post("/api/events", json={
        "title": "汽车保养", "category_id": CAR, "next_due_date": today.isoformat(),
        "repeat_unit": "month", "repeat_interval": 6, "repeat_mode": "after_completion",
        "lead_days": 14, "note": "机油机滤",
    }, headers=CSRF)
    assert r.status_code == 201, r.text
    car = r.json()
    r = c.post(f"/api/events/{car['id']}/complete", json={"done_on": today.isoformat(), "note": "4S 店"}, headers=CSRF)
    assert r.status_code == 200
    next_due = date.fromisoformat(r.json()["next_due_date"])
    assert next_due > today and r.json()["archived"] is False


def test_record_event_mode(auth_client, monkeypatch):
    c = auth_client
    today = today_local()
    # 记录型事件：只需发生日期，自动忽略重复与提醒字段
    r = c.post("/api/events", json={
        "title": "更换净水器滤芯", "category_id": CAR, "mode": "record",
        "next_due_date": today.isoformat(),
        "repeat_unit": "year", "lead_days": 30, "calendar_type": "lunar",
        "lunar_month": 8, "lunar_day": 15,
    }, headers=CSRF)
    assert r.status_code == 201, r.text
    rec = r.json()
    assert rec["mode"] == "record"
    assert rec["status"] == "recorded" and rec["days_until"] is None
    assert rec["repeat_unit"] == "none" and rec["repeat_interval"] == 1
    assert rec["lead_days"] == 0
    assert rec["calendar_type"] == "solar" and rec["lunar_month"] is None

    past = (today - timedelta(days=5)).isoformat()
    r = c.post("/api/events", json={
        "title": "补牙记录", "category_id": DOC, "mode": "record", "next_due_date": past,
    }, headers=CSRF)
    assert r.status_code == 201 and r.json()["next_due_date"] == past

    # 发生日期不能晚于今天
    r = c.post("/api/events", json={
        "title": "未来记录", "category_id": DOC, "mode": "record",
        "next_due_date": (today + timedelta(days=1)).isoformat(),
    }, headers=CSRF)
    assert r.status_code == 422

    # 记录型事件不能完成归档
    assert c.post(f"/api/events/{rec['id']}/complete", json={}, headers=CSRF).status_code == 422

    # 更新保留 mode，且默认事件仍为 reminder
    r = c.put(f"/api/events/{rec['id']}", json={"note": "型号 RO-400"}, headers=CSRF)
    assert r.status_code == 200 and r.json()["mode"] == "record" and r.json()["lead_days"] == 0
    normal = c.post("/api/events", json={
        "title": "爸爸生日", "category_id": BIRTHDAY, "mode": "reminder",
        "next_due_date": (today + timedelta(days=3)).isoformat(),
        "repeat_unit": "year", "lead_days": 7,
    }, headers=CSRF).json()
    assert normal["mode"] == "reminder" and normal["lead_days"] == 7

    # 时间线可按模式拆分：默认返回全部，mode 过滤提醒/记录
    all_items = c.get("/api/timeline?page_size=100").json()["items"]
    reminder_items = c.get("/api/timeline?mode=reminder&page_size=100").json()["items"]
    record_items = c.get("/api/timeline?mode=record&page_size=100").json()["items"]
    assert any(i["id"] == rec["id"] and i["mode"] == "record" for i in all_items)
    assert all(i["mode"] == "reminder" for i in reminder_items)
    assert all(i["mode"] == "record" for i in record_items)
    assert any(i["id"] == rec["id"] for i in record_items)

    # 飞书每日汇总不包含记录型事件
    sent = []
    monkeypatch.setattr("app.services.digest.send_webhook", lambda url, payload, secret="": sent.append(payload) or {"code": 0})
    assert c.put("/api/settings/notify", json={"webhook_url": "https://example.test/hook", "enabled": True}, headers=CSRF).status_code == 200
    r = c.post("/api/notifications/digest/run", headers=CSRF)
    assert r.status_code == 200
    assert "更换净水器滤芯" not in json.dumps(sent, ensure_ascii=False)
    assert "补牙记录" not in json.dumps(sent, ensure_ascii=False)


def test_appliance_purchased_on(auth_client):
    c = auth_client
    today = today_local()
    bought = today - timedelta(days=120)
    r = c.post("/api/events", json={
        "title": "空调质保", "category_id": APPLIANCE, "next_due_date": (today + timedelta(days=30)).isoformat(),
        "purchased_on": bought.isoformat(), "repeat_unit": "none", "lead_days": 30,
    }, headers=CSRF)
    assert r.status_code == 201, r.text
    ev = r.json()
    assert ev["purchased_on"] == bought.isoformat()
    assert c.get(f"/api/events/{ev['id']}").json()["purchased_on"] == bought.isoformat()
    timeline = c.get("/api/timeline?q=空调").json()
    assert timeline["items"][0]["purchased_on"] == bought.isoformat()

    # 未传该字段时保留原值；显式传 null 可清空
    r = c.put(f"/api/events/{ev['id']}", json={"note": "客厅柜机"}, headers=CSRF)
    assert r.status_code == 200 and r.json()["purchased_on"] == bought.isoformat()
    r = c.put(f"/api/events/{ev['id']}", json={"purchased_on": None}, headers=CSRF)
    assert r.status_code == 200 and r.json()["purchased_on"] is None


def test_lunar_event_and_calendar(auth_client):
    c = auth_client
    r = c.post("/api/events", json={
        "title": "妈妈农历生日", "category_id": BIRTHDAY, "calendar_type": "lunar",
        "lunar_month": 8, "lunar_day": 15, "lunar_is_leap": False,
        "repeat_unit": "year", "repeat_interval": 1, "repeat_mode": "fixed_schedule", "lead_days": 7,
    }, headers=CSRF)
    assert r.status_code == 201, r.text
    ev = r.json()
    assert ev["lunar_label"] == "农历八月十五"
    assert ev["repeat_label"] == "每年农历"
    first_due = date.fromisoformat(ev["next_due_date"])
    assert first_due >= today_local()
    r = c.post(f"/api/events/{ev['id']}/complete", json={"done_on": first_due.isoformat()}, headers=CSRF)
    assert r.status_code == 200
    second_due = date.fromisoformat(r.json()["next_due_date"])
    assert second_due > first_due and abs((second_due - first_due).days - 354) < 40

    # 农历事件不允许非法组合
    r = c.post("/api/events", json={
        "title": "非法农历", "category_id": BIRTHDAY, "calendar_type": "lunar",
        "lunar_month": 8, "lunar_day": 15, "repeat_unit": "none",
    }, headers=CSRF)
    assert r.status_code == 422

    r = c.get(f"/api/calendar?year={second_due.year}&month={second_due.month}")
    assert r.status_code == 200
    days = {d["date"]: d for d in r.json()["days"]}
    assert any(e["id"] == ev["id"] for e in days[second_due.isoformat()]["events"])


def test_timeline_search_and_attachments(auth_client):
    c = auth_client
    today = today_local()
    ev = c.post("/api/events", json={"title": "交车险", "category_id": DOC, "next_due_date": (today + timedelta(days=1)).isoformat(), "repeat_unit": "none"}, headers=CSRF).json()
    r = c.post(f"/api/events/{ev['id']}/attachments", files=[("files", ("a.png", png_bytes(), "image/png"))], headers=CSRF)
    assert r.status_code == 201, r.text
    att = r.json()["items"][0]
    assert att["event_id"] == ev["id"] and att["thumb_url"].startswith("/api/attachments/")
    data = c.get("/api/timeline?q=车险&page=1&page_size=20").json()
    assert data["total"] == 1 and data["items"][0]["id"] == ev["id"]
    assert data["items"][0]["attachment_count"] == 1
    assert data["items"][0]["repeat_label"] == "不重复"
    assert data["items"][0]["cover_thumb_url"] == att["thumb_url"]
    # /events 与 /timeline 使用同一套搜索字段（含分类名）
    events_search = c.get("/api/events?q=证件").json()
    assert any(e["id"] == ev["id"] for e in events_search["items"])
    detail = c.get(f"/api/events/{ev['id']}").json()
    assert detail["attachment_count"] == 1 and detail["attachments"][0]["id"] == att["id"]


def test_attachments_validation_and_images(auth_client, monkeypatch):
    c = auth_client
    today = today_local()
    ev = c.post("/api/events", json={"title": "保养", "category_id": CAR, "next_due_date": today.isoformat(), "repeat_unit": "month", "repeat_interval": 6, "repeat_mode": "after_completion"}, headers=CSRF).json()
    bad = c.post(f"/api/events/{ev['id']}/attachments", files=[("files", ("x.png", b"not an image", "image/png"))], headers=CSRF)
    assert bad.status_code == 422
    # 单张超过 20MB 上限 -> 413
    monkeypatch.setattr("app.services.thumbnails.MAX_IMAGE_BYTES", 10)
    too_big = c.post(f"/api/events/{ev['id']}/attachments", files=[("files", ("big.png", png_bytes(), "image/png"))], headers=CSRF)
    assert too_big.status_code == 413
    monkeypatch.undo()
    # 附件张数不设上限
    twelve = [("files", (f"{i}.png", png_bytes(), "image/png")) for i in range(12)]
    r = c.post(f"/api/events/{ev['id']}/attachments", files=twelve, headers=CSRF)
    assert r.status_code == 201, r.text
    assert len(r.json()["items"]) == 12
    att = r.json()["items"][0]
    r = c.get(att["thumb_url"])
    assert r.status_code == 200 and r.headers["content-type"].startswith("image/jpeg")
    etag = r.headers["etag"]
    r2 = c.get(att["thumb_url"], headers={"If-None-Match": etag})
    assert r2.status_code == 304
    r3 = c.get(att["original_url"])
    assert r3.status_code == 200 and r3.headers["content-type"].startswith("image/png")
    # 追加图片
    r = c.post(f"/api/events/{ev['id']}/attachments", files=[("files", ("c.png", png_bytes((9, 9, 9)), "image/png"))], headers=CSRF)
    assert r.status_code == 201
    second = r.json()["items"][0]
    detail = c.get(f"/api/events/{ev['id']}").json()
    assert detail["attachment_count"] == 13
    # 删除单张附件：立即进入附件回收站，活跃地址 404
    r = c.delete(f"/api/events/{ev['id']}/attachments/{second['id']}", headers=CSRF)
    assert r.status_code == 200 and r.json()["trashed"] is True
    assert c.get(second["original_url"]).status_code == 404
    assert c.get(f"/api/events/{ev['id']}").json()["attachment_count"] == 12
    trash = c.get("/api/attachments/trash").json()
    assert trash["total"] == 1
    item = trash["items"][0]
    assert item["id"] == second["id"] and item["event_deleted"] is False
    assert item["event_title"] == "保养" and item["days_left"] == trash["retention_days"]
    # 回收站里可预览原图、下载
    assert c.get(item["thumb_url"]).status_code == 200
    orig = c.get(item["original_url"])
    assert orig.status_code == 200 and orig.headers["content-type"].startswith("image/png")
    dl = c.get(item["download_url"])
    assert dl.status_code == 200 and "attachment" in dl.headers["content-disposition"]
    # 恢复到原事件：ID 不变，重新出现在事件中
    r = c.post(f"/api/attachments/trash/{second['id']}/restore", json={}, headers=CSRF)
    assert r.status_code == 200, r.text
    assert r.json()["event_id"] == ev["id"] and r.json()["attachment"]["id"] == second["id"]
    assert c.get(f"/api/events/{ev['id']}").json()["attachment_count"] == 13
    assert c.get(second["original_url"]).status_code == 200
    assert c.get("/api/attachments/trash").json()["total"] == 0
    # 未登录访问图片与回收站 401
    c.post("/api/auth/logout", headers=CSRF)
    assert c.get(att["original_url"]).status_code == 401
    assert c.get("/api/attachments/trash").status_code == 401


def test_delete_event_moves_attachments_to_trash(auth_client):
    c = auth_client
    today = today_local()
    ev = c.post("/api/events", json={"title": "年检", "category_id": CAR, "next_due_date": today.isoformat(), "repeat_unit": "none"}, headers=CSRF).json()
    other = c.post("/api/events", json={"title": "其他事项", "category_id": CAR, "next_due_date": today.isoformat(), "repeat_unit": "none"}, headers=CSRF).json()
    att = c.post(f"/api/events/{ev['id']}/attachments", files=[("files", ("a.png", png_bytes(), "image/png"))], headers=CSRF).json()["items"][0]
    assert c.delete(f"/api/events/{ev['id']}", headers=CSRF).status_code == 200
    assert c.get(f"/api/events/{ev['id']}").status_code == 404
    assert c.get(att["original_url"]).status_code == 404
    trash = c.get("/api/attachments/trash").json()
    item = next(i for i in trash["items"] if i["id"] == att["id"])
    assert item["event_deleted"] is True and item["event_title"] == "年检"
    # 原事件已删除：不指定目标事件恢复会失败并提示
    r = c.post(f"/api/attachments/trash/{att['id']}/restore", json={}, headers=CSRF)
    assert r.status_code == 404
    # 改挂到另一个未删除的事件
    r = c.post(f"/api/attachments/trash/{att['id']}/restore", json={"event_id": other["id"]}, headers=CSRF)
    assert r.status_code == 200 and r.json()["event_id"] == other["id"]
    assert c.get(f"/api/events/{other['id']}").json()["attachment_count"] == 1
    assert c.get(att["original_url"]).status_code == 200


def test_trash_cap_purge_and_sweep(auth_client, monkeypatch):
    c = auth_client
    today = today_local()
    from app.config import settings
    from app.db import SessionLocal
    from app.models import Event, EventAttachment
    from app.services.attachment_trash import sweep_attachments
    from app.timeutil import now_local

    ev = c.post("/api/events", json={"title": "票据事件", "category_id": DOC, "next_due_date": today.isoformat(), "repeat_unit": "none"}, headers=CSRF).json()
    atts = c.post(
        f"/api/events/{ev['id']}/attachments",
        files=[("files", (f"{i}.png", png_bytes((i * 20, 30, 30)), "image/png")) for i in range(3)],
        headers=CSRF,
    ).json()["items"]
    # 回收站上限 2 张：删第 3 张时，最早进入回收站的那张被静默物理清理
    monkeypatch.setattr(settings, "trash_max_items", 2)
    for a in atts:
        assert c.delete(f"/api/events/{ev['id']}/attachments/{a['id']}", headers=CSRF).status_code == 200
    trash = c.get("/api/attachments/trash").json()
    assert trash["total"] == 2 and trash["max_items"] == 2
    ids = {i["id"] for i in trash["items"]}
    assert atts[0]["id"] not in ids and atts[1]["id"] in ids and atts[2]["id"] in ids
    assert c.get(f"/api/attachments/trash/{atts[0]['id']}/download").status_code == 404

    # 每日兜底扫描：清过期（> 30 天）+ 把所属事件已删除的遗漏附件补进回收站
    ev2 = c.post("/api/events", json={"title": "孤儿事件", "category_id": DOC, "next_due_date": today.isoformat(), "repeat_unit": "none"}, headers=CSRF).json()
    att2 = c.post(f"/api/events/{ev2['id']}/attachments", files=[("files", ("b.png", png_bytes(), "image/png"))], headers=CSRF).json()["items"][0]
    db = SessionLocal()
    try:
        row = db.get(EventAttachment, atts[1]["id"])
        row.deleted_at = now_local() - timedelta(days=31)
        # 模拟事件被软删除但附件没来得及转回收站（例如历史数据/异常中断）
        db.get(Event, ev2["id"]).deleted_at = now_local()
        db.commit()
        res = sweep_attachments(db)
    finally:
        db.close()
    assert res["expired_purged"] >= 1 and res["orphans_trashed"] >= 1
    trash = c.get("/api/attachments/trash").json()
    ids = {i["id"] for i in trash["items"]}
    assert atts[1]["id"] not in ids and att2["id"] in ids
    # 单个彻底删除
    assert c.delete(f"/api/attachments/trash/{att2['id']}", headers=CSRF).status_code == 200
    assert c.get(f"/api/attachments/trash/{att2['id']}/download").status_code == 404
    # 清空回收站
    r = c.delete("/api/attachments/trash", headers=CSRF)
    assert r.status_code == 200 and r.json()["purged"] >= 1
    assert c.get("/api/attachments/trash").json()["total"] == 0


def test_categories(auth_client):
    c = auth_client
    items = c.get("/api/categories").json()["items"]
    assert len(items) == 10
    names = {item["name"] for item in items}
    assert {"证件", "药品", "家电数码", "健康医疗", "居家生活", "工作学习"} <= names
    r = c.post("/api/categories", json={"name": "保险"}, headers=CSRF)
    assert r.status_code == 201
    cid = r.json()["id"]
    assert c.put(f"/api/categories/{cid}", json={"name": "保单"}, headers=CSRF).json()["name"] == "保单"
    assert c.delete(f"/api/categories/{cid}", headers=CSRF).status_code == 200
    assert c.delete("/api/categories/00000000-0000-4000-8000-000000000001", headers=CSRF).status_code == 400


def test_digest_and_idempotency(auth_client, monkeypatch):
    c = auth_client
    sent = []
    monkeypatch.setattr("app.services.digest.send_webhook", lambda url, payload, secret="": sent.append((url, payload)) or {"code": 0})
    today = today_local()
    ev = c.post("/api/events", json={"title": "今天到期事项", "category_id": DOC, "next_due_date": today.isoformat(), "repeat_unit": "none", "lead_days": 7}, headers=CSRF).json()
    c.post("/api/events", json={"title": "五天后的保养", "category_id": CAR, "next_due_date": (today + timedelta(days=5)).isoformat(), "repeat_unit": "none", "lead_days": 7}, headers=CSRF)
    c.post("/api/events", json={"title": "逾期的证件", "category_id": DOC, "next_due_date": (today - timedelta(days=3)).isoformat(), "repeat_unit": "none", "lead_days": 7}, headers=CSRF)
    r = c.put("/api/settings/notify", json={"webhook_url": "https://example.test/hook", "secret": "sec-12345", "enabled": True, "holiday_remind_days": 7}, headers=CSRF)
    assert r.status_code == 200 and r.json()["webhook_configured"] is True
    assert "****" in r.json()["webhook_masked"] and "example.test/hook" not in r.json()["webhook_masked"]
    assert "sec-12345" not in json.dumps(r.json())
    r = c.post("/api/notifications/digest/run", headers=CSRF)
    assert r.status_code == 200 and r.json()["status"] == "success", r.text
    assert len(sent) == 1 and sent[0][0] == "https://example.test/hook"
    assert "今天到期" in json.dumps(sent[0][1], ensure_ascii=False)
    assert "已经逾期" not in json.dumps(sent[0][1], ensure_ascii=False)
    r = c.post("/api/notifications/digest/run", headers=CSRF)
    assert r.json()["status"] == "already_sent"
    assert len(sent) == 1
    logs = c.get("/api/notifications/logs").json()["items"]
    assert logs[0]["status"] == "success" and logs[0]["attempts"] == 1
    # 测试消息可重复发送
    r1 = c.post("/api/settings/notify/test", headers=CSRF)
    r2 = c.post("/api/settings/notify/test", headers=CSRF)
    assert r1.json()["ok"] and r2.json()["ok"]
    assert c.get(f"/api/events/{ev['id']}").json()["title"] == "今天到期事项"


def test_digest_failure_retries_on_next_trigger(auth_client, monkeypatch):
    """每次触发只尝试 1 次；失败后由 11:30 / 18:00 的触发再试；当天成功一次后不再发送。"""
    c = auth_client
    today = today_local()
    c.post("/api/events", json={"title": "今天到期事项", "category_id": DOC, "next_due_date": today.isoformat(), "repeat_unit": "none"}, headers=CSRF)
    assert c.put("/api/settings/notify", json={"webhook_url": "https://example.test/hook", "enabled": True}, headers=CSRF).status_code == 200
    calls: list[str] = []
    state = {"fail": True}

    def fake_send(url, payload, secret=""):
        calls.append(url)
        if state["fail"]:
            raise RuntimeError("feishu 500")
        return {"code": 0}

    monkeypatch.setattr("app.services.digest.send_webhook", fake_send)
    # 09:00 触发：失败，仅尝试 1 次
    r = c.post("/api/notifications/digest/run", headers=CSRF).json()
    assert r["status"] == "failed" and r["attempts"] == 1 and len(calls) == 1
    logs = c.get("/api/notifications/logs").json()["items"]
    assert logs[0]["status"] == "failed" and logs[0]["attempts"] == 1 and "feishu 500" in logs[0]["error"]
    # 11:30 再触发：仍失败，attempts 累计为 2
    r = c.post("/api/notifications/digest/run", headers=CSRF).json()
    assert r["status"] == "failed" and r["attempts"] == 2 and len(calls) == 2
    # 18:00 再触发：成功，attempts 累计为 3
    state["fail"] = False
    r = c.post("/api/notifications/digest/run", headers=CSRF).json()
    assert r["status"] == "success" and r["attempts"] == 3 and len(calls) == 3
    # 当天已成功后，再触发自动跳过
    r = c.post("/api/notifications/digest/run", headers=CSRF).json()
    assert r["status"] == "already_sent" and len(calls) == 3


def test_digest_skipped_day_not_resent(auth_client, monkeypatch):
    """09:00 无内容记为已跳过，之后新增当天事件也不在 11:30 / 18:00 补发。"""
    c = auth_client
    sent: list = []
    monkeypatch.setattr("app.services.digest.send_webhook", lambda url, payload, secret="": sent.append(payload) or {"code": 0})
    assert c.put("/api/settings/notify", json={"webhook_url": "https://example.test/hook", "enabled": True}, headers=CSRF).status_code == 200
    r = c.post("/api/notifications/digest/run", headers=CSRF).json()
    assert r["status"] == "skipped" and not sent
    c.post("/api/events", json={"title": "后来新增", "category_id": DOC, "next_due_date": today_local().isoformat(), "repeat_unit": "none"}, headers=CSRF)
    r = c.post("/api/notifications/digest/run", headers=CSRF).json()
    assert r["status"] == "already_skipped" and not sent
    logs = c.get("/api/notifications/logs").json()["items"]
    assert logs[0]["status"] == "skipped" and logs[0]["attempts"] == 0


def test_holiday_import_and_calendar(auth_client):
    c = auth_client
    today = today_local()
    year = today.year
    second = today - timedelta(days=1) if (today.month == 12 and today.day == 31) else today + timedelta(days=1)
    raw = {"year": year, "days": [
        {"name": "测试节", "date": today.isoformat(), "isOffDay": True},
        {"name": "测试节", "date": second.isoformat(), "isOffDay": True},
    ]}
    r = c.post("/api/holidays/import", json={"raw_json": json.dumps(raw, ensure_ascii=False)}, headers=CSRF)
    assert r.status_code == 200, r.text
    assert r.json()["results"][0]["count"] == 2
    items = c.get(f"/api/holidays?year={year}").json()["items"]
    assert len(items) == 2 and items[0]["name"] == "测试节"
    cal = c.get(f"/api/calendar?year={today.year}&month={today.month}").json()
    day = {d["date"]: d for d in cal["days"]}[today.isoformat()]
    assert day["holidays"][0]["is_off_day"] is True
    status = c.get("/api/holidays/status").json()
    assert status["logs"] and status["logs"][0]["status"] == "success"
    upcoming = c.get("/api/holidays/upcoming").json()
    assert 0 <= upcoming["weekend"]["days_until"] <= 5
    assert upcoming["solar_terms"] and upcoming["solar_terms"][0]["days_until"] >= 0
    assert upcoming["festivals"] and all(f["days_until"] >= 0 for f in upcoming["festivals"])
    r = c.post("/api/holidays/import", json={"raw_json": "not json"}, headers=CSRF)
    assert r.status_code == 422
