from app.services.login_guard import LoginLimiter


def test_login_limiter_is_injectable():
    clock = [1000.0]
    limiter = LoginLimiter(window_seconds=60, max_failures=2, now_fn=lambda: clock[0])
    key = "login:203.0.113.7"
    assert limiter.retry_after(key) == 0
    limiter.record_failure(key)
    assert limiter.retry_after(key) == 0
    limiter.record_failure(key)
    assert limiter.retry_after(key) == 60
    clock[0] += 61
    assert limiter.retry_after(key) == 0
    limiter.record_failure(key)
    limiter.reset(key)
    assert limiter.retry_after(key) == 0
