from datetime import date

from app.services.lunar import (
    lunar_label,
    lunar_occurrences_between,
    lunar_to_solar,
    next_lunar_occurrence,
    solar_to_lunar,
)


def test_known_mid_autumn():
    assert lunar_to_solar(2024, 8, 15, False) == date(2024, 9, 17)
    assert solar_to_lunar(date(2024, 9, 17))["month"] == 8
    assert solar_to_lunar(date(2024, 9, 17))["day"] == 15


def test_leap_month_exists_and_fallback():
    # 2025 年有闰六月
    leap = lunar_to_solar(2025, 6, 15, True)
    normal = lunar_to_solar(2025, 6, 15, False)
    assert leap and normal and leap != normal
    # 2026 年无闰月，回退普通同月
    assert lunar_to_solar(2026, 6, 15, True) == lunar_to_solar(2026, 6, 15, False)


def test_lunar_day_30_falls_back_to_29():
    # 2025 年腊月只有 29 天
    d29 = lunar_to_solar(2025, 12, 29, False)
    d30 = lunar_to_solar(2025, 12, 30, False)
    assert d29 is not None and d29 == d30


def test_next_lunar_occurrence():
    assert next_lunar_occurrence(8, 15, False, date(2024, 9, 17)) == date(2024, 9, 17)
    assert next_lunar_occurrence(8, 15, False, date(2024, 9, 18)) == date(2025, 10, 6)
    assert next_lunar_occurrence(8, 15, False, date(2026, 12, 19)) == date(2027, 9, 15)


def test_lunar_occurrences_between():
    got = lunar_occurrences_between(8, 15, False, date(2025, 1, 1), date(2027, 12, 31))
    assert got == [date(2025, 10, 6), date(2026, 9, 25), date(2027, 9, 15)]
    assert lunar_label(8, 15) == "农历八月十五"
    assert lunar_label(6, 15, True) == "农历闰六月十五"
