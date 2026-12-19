from datetime import date
from types import SimpleNamespace

from app.services.recurrence import (
    add_months,
    advance_after_complete,
    next_fixed_due,
    occurrences_between,
)


def ev(**kw):
    base = dict(
        calendar_type="solar",
        lunar_month=None,
        lunar_day=None,
        lunar_is_leap=False,
        repeat_unit="year",
        repeat_interval=1,
        repeat_mode="fixed_schedule",
        anchor_month=None,
        anchor_day=None,
        next_due_date=date(2026, 1, 1),
        archived=False,
    )
    base.update(kw)
    return SimpleNamespace(**base)


def test_add_months_clamps():
    assert add_months(date(2026, 1, 31), 1, 31) == date(2026, 2, 28)
    assert add_months(date(2024, 1, 31), 1, 31) == date(2024, 2, 29)
    assert add_months(date(2026, 1, 31), 2, 31) == date(2026, 3, 31)


def test_after_completion_month_end():
    e = ev(repeat_unit="month", repeat_mode="after_completion")
    assert advance_after_complete(e, date(2026, 1, 31), date(2026, 1, 31)) == date(2026, 2, 28)
    assert advance_after_complete(e, date(2026, 1, 31), date(2026, 2, 5)) == date(2026, 3, 5)


def test_after_completion_leap_year():
    e = ev(repeat_unit="year", repeat_mode="after_completion")
    assert advance_after_complete(e, date(2024, 2, 29), date(2024, 2, 29)) == date(2025, 2, 28)
    e8 = ev(repeat_unit="year", repeat_mode="after_completion", repeat_interval=4)
    assert advance_after_complete(e8, date(2024, 2, 29), date(2024, 2, 29)) == date(2028, 2, 29)


def test_fixed_month_keeps_anchor():
    e = ev(repeat_unit="month", anchor_day=31, next_due_date=date(2026, 1, 31))
    nxt = advance_after_complete(e, date(2026, 1, 31), date(2026, 1, 31))
    assert nxt == date(2026, 2, 28)
    assert next_fixed_due(e, nxt, date(2026, 2, 28)) == date(2026, 3, 31)


def test_fixed_year_overdue_jumps_to_future():
    e = ev(repeat_unit="year", anchor_month=1, anchor_day=1, next_due_date=date(2025, 1, 1))
    assert advance_after_complete(e, date(2025, 1, 1), date(2026, 12, 19)) == date(2027, 1, 1)


def test_fixed_year_early_completion():
    e = ev(repeat_unit="year", anchor_month=12, anchor_day=31, next_due_date=date(2026, 12, 31))
    assert advance_after_complete(e, date(2026, 12, 31), date(2026, 12, 20)) == date(2027, 12, 31)


def test_fixed_feb29():
    e = ev(repeat_unit="year", anchor_month=2, anchor_day=29, next_due_date=date(2024, 2, 29))
    assert advance_after_complete(e, date(2024, 2, 29), date(2024, 2, 29)) == date(2025, 2, 28)


def test_once_archives():
    e = ev(repeat_unit="none")
    assert advance_after_complete(e, date(2026, 1, 1), date(2026, 1, 1)) is None


def test_occurrences_projection():
    e = ev(repeat_unit="month", anchor_day=31, next_due_date=date(2026, 1, 31))
    got = occurrences_between(e, date(2026, 3, 1), date(2026, 5, 31))
    assert [d for d, _real in got] == [date(2026, 3, 31), date(2026, 4, 30), date(2026, 5, 31)]
    assert all(real is False for _d, real in got)
    got2 = occurrences_between(e, date(2026, 1, 31), date(2026, 2, 28))
    assert got2 == [(date(2026, 1, 31), True), (date(2026, 2, 28), False)]
