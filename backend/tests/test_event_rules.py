from datetime import date
from types import SimpleNamespace

from app.services.event_rules import classify_due, effective_due_date, project_event, repeat_label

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


def _anniv(**kw):
    base = dict(
        calendar_type="solar",
        lunar_month=None,
        lunar_day=None,
        lunar_is_leap=False,
        repeat_unit="year",
        repeat_interval=1,
        repeat_mode="fixed_schedule",
        anchor_month=5,
        anchor_day=21,
        next_due_date=date(2026, 5, 21),
        archived=False,
        lead_days=7,
    )
    base.update(kw)
    return SimpleNamespace(**base)


def test_yearly_fixed_anniversary_rolls_to_next_occurrence():
    ev = _anniv()
    assert effective_due_date(ev, TODAY) == date(2027, 5, 21)
    proj = project_event(ev, TODAY)
    assert proj.status == "later" and proj.days_until > 0
    # 到了周年当天就是 today，不会显示逾期
    proj_on = project_event(ev, date(2027, 5, 21))
    assert proj_on.status == "today" and proj_on.days_until == 0
    # 每 2 年的纪念日按间隔滚动
    ev2 = _anniv(repeat_interval=2, next_due_date=date(2024, 5, 21))
    assert effective_due_date(ev2, TODAY) == date(2028, 5, 21)
    # 归档后不再滚动
    assert effective_due_date(_anniv(archived=True), TODAY) == date(2026, 5, 21)


def test_yearly_after_completion_still_overdue():
    ev = _anniv(repeat_mode="after_completion", next_due_date=date(2026, 5, 21))
    assert effective_due_date(ev, TODAY) == date(2026, 5, 21)
    assert project_event(ev, TODAY).status == "overdue"
