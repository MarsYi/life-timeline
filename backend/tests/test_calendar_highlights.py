from datetime import date

from app.services.calendar_highlights import (
    _computed_festivals,
    upcoming_solar_terms,
    weekend_info,
)

TODAY = date(2026, 12, 21)  # 周一


def test_weekend_countdown_from_monday():
    info = weekend_info(TODAY)
    assert info["days_until"] == 5
    assert info["start_date"] == "2026-12-26"
    assert info["end_date"] == "2026-12-27"
    assert info["is_weekend"] is False


def test_weekend_state_on_saturday_and_sunday():
    sat = weekend_info(date(2026, 12, 26))
    assert sat["is_weekend"] is True and sat["days_until"] == 0
    assert sat["start_date"] == "2026-12-26"
    sun = weekend_info(date(2026, 12, 27))
    assert sun["is_weekend"] is True and sun["weekday"] == "周日"


def test_next_solar_terms():
    terms = upcoming_solar_terms(TODAY)
    assert terms[0]["name"] == "冬至"
    assert terms[0]["date"] == "2026-12-22"
    assert terms[0]["days_until"] == 1
    assert terms[1]["name"] == "小寒"
    assert terms[1]["date"] == "2027-01-05"
    assert len(terms) == 3


def test_curated_festivals_only_future_and_sorted():
    festivals = _computed_festivals(TODAY)
    dates = [item["date"] for item in festivals]
    assert dates == sorted(dates)
    assert all(d >= TODAY.isoformat() for d in dates)
    names = {item["name"]: item["date"] for item in festivals}
    assert names["元旦"] == "2027-01-01"
    assert names["腊八节"] == "2027-01-15"
    assert names["除夕"] == "2027-02-05"
    assert names["春节"] == "2027-02-06"
