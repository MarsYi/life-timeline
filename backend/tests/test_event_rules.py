from datetime import date

from app.services.event_rules import classify_due, repeat_label

TODAY = date(2026, 12, 19)


def test_classify_due_buckets_follow_per_event_lead_days():
    assert classify_due(TODAY.replace(day=18), archived=False, lead_days=7, today=TODAY).bucket == "overdue"
    assert classify_due(TODAY, archived=False, lead_days=7, today=TODAY).bucket == "today"
    assert classify_due(date(2026, 12, 22), archived=False, lead_days=7, today=TODAY).status == "upcoming"
    # 同一到期日在不同 lead_days 下，一个属于即将到期，一个属于未到期
    later = classify_due(date(2026, 12, 26), archived=False, lead_days=5, today=TODAY)
    soon = classify_due(date(2026, 12, 26), archived=False, lead_days=7, today=TODAY)
    assert later.status == "later" and later.bucket is None
    assert soon.status == "upcoming" and soon.bucket == "upcoming"
    assert classify_due(date(2026, 12, 20), archived=False, lead_days=0, today=TODAY).status == "later"


def test_classify_due_archived_is_completed():
    proj = classify_due(TODAY.replace(day=1), archived=True, lead_days=7, today=TODAY)
    assert proj.status == "completed" and proj.days_until is None and proj.bucket is None


def test_repeat_label_variants():
    assert repeat_label("solar", "none", 1, "fixed_schedule") == "不重复"
    assert repeat_label("solar", "day", 1, "fixed_schedule") == "每天（固定日期）"
    assert repeat_label("solar", "day", 3, "after_completion") == "每 3 天（完成后推进）"
    assert repeat_label("solar", "month", 6, "after_completion") == "每 6 个月（完成后推进）"
    assert repeat_label("solar", "year", 1, "fixed_schedule") == "每年（固定日期）"
    assert repeat_label("lunar", "year", 1, "fixed_schedule") == "每年农历"
