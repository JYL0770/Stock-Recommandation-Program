"""추천 엔진 테스트 (데모 데이터 / 합성 시계열 사용)"""
import numpy as np
import pandas as pd
import pytest

from recommender import (
    STRATEGIES, Filters, attach_meta, compute_features, latest_snapshot,
    make_demo_data, recommend, run_backtest,
)


def _series(ticker, closes, volume=1e6):
    n = len(closes)
    c = np.asarray(closes, dtype=float)
    return pd.DataFrame({
        "ticker": ticker, "date": pd.bdate_range("2023-01-02", periods=n),
        "open": c, "high": c * 1.01, "low": c * 0.99, "close": c, "volume": volume,
        "amount": c * volume / 1e6,
    })


@pytest.fixture(scope="module")
def demo():
    daily, meta = make_demo_data(n_stocks=30, n_days=400)
    feats = compute_features(daily)
    return feats, attach_meta(latest_snapshot(feats), meta)


def test_indicators_on_known_series():
    up = _series("UP", np.linspace(100, 300, 300))
    f = latest_snapshot(compute_features(up)).iloc[0]
    assert f["ma_align"] == 1.0
    assert f["rsi14"] == pytest.approx(100)
    assert f["ret_20"] == pytest.approx(300 / up["close"].iloc[-21] - 1)
    assert f["high_52w"] == pytest.approx(300 / 303)
    assert f["mdd_120"] == pytest.approx(0)


def test_no_lookahead():
    """과거 시점 지표는 이후 데이터가 바뀌어도 동일해야 함"""
    base = _series("A", 100 + np.cumsum(np.random.default_rng(0).normal(0, 1, 300)))
    changed = base.copy()
    changed.loc[250:, "close"] *= 2
    a = compute_features(base).iloc[249]
    b = compute_features(changed).iloc[249]
    pd.testing.assert_series_equal(a, b, check_names=False)


def test_trend_strategy_prefers_uptrend():
    rng = np.random.default_rng(1)
    noise = lambda: rng.normal(0, 0.3, 300)  # noqa: E731
    daily = pd.concat([
        _series("UP", np.linspace(100, 200, 300) + noise()),
        _series("FLAT", 150 + noise()),
        _series("DOWN", np.linspace(200, 100, 300) + noise()),
    ])
    snap = latest_snapshot(compute_features(daily))
    top = recommend(snap, STRATEGIES["추세추종"].weights, Filters(min_amount=0, min_price=0), top_n=3)
    assert top["ticker"].tolist() == ["UP", "FLAT", "DOWN"]
    assert top["reasons"].iloc[0]


def test_filters(demo):
    _, snap = demo
    f = Filters(min_amount=0, max_rsi=60, above_ma120=True, markets=["KOSPI"])
    top = recommend(snap, STRATEGIES["균형형"].weights, f, top_n=100)
    assert (top["rsi14"] <= 60).all() and (top["dist_ma120"] > 0).all()
    assert set(top["market"]) <= {"KOSPI"}


@pytest.mark.parametrize("name", list(STRATEGIES))
def test_all_strategies_run(demo, name):
    _, snap = demo
    top = recommend(snap, STRATEGIES[name].weights, Filters(min_amount=0, min_days=250), top_n=5)
    assert len(top) == 5
    assert top["score"].is_monotonic_decreasing
    assert top["score"].between(0, 100).all()


def test_backtest(demo):
    feats, _ = demo
    res = run_backtest(feats, STRATEGIES["균형형"].weights, Filters(min_amount=0), top_n=5)
    assert not res.periods.empty
    assert res.equity.iloc[0].tolist() == [1.0, 1.0]
    assert set(res.stats) >= {"전략 CAGR", "벤치마크 CAGR", "전략 MDD"}


# ---------------------------------------------------------------- 주봉 추세선 채널
from recommender.trendline import STATUS_IN, STATUS_INSIDE, STATUS_SELL, fit_channel, weekly  # noqa: E402


def _weekly_channel(end=None, n=130):
    """합성 주봉: t=15 고점(135) → t=20 과거 최저가(100) → 저점이 100+2(t-20) 선을 타는 지그재그 상승.
    end(t, line) 가 (close, low) 를 주면 마지막 구간을 덮어씀"""
    rows = []
    for t in range(n):
        if t < 20:
            c = 125 - abs(t - 15) * 2 if t >= 10 else 118
            lo, hi = c - 3, (135 if t == 15 else c + 2)
            if t == 19:
                lo = 104
        else:
            line = 100 + 2 * (t - 20)
            wave = 12 * (1 - abs((t % 10) - 5) / 5)
            c = line + 2 + wave
            lo = line if t % 10 == 0 else c - 2
            hi = c + 3
        if end is not None and t >= 20:
            r = end(t, 100 + 2 * (t - 20))
            if r is not None:
                c, lo = r
                hi = max(c, lo) + 3
        rows.append({"date": pd.Timestamp("2023-01-06") + pd.Timedelta(weeks=t),
                     "open": c, "high": hi, "low": lo, "close": c})
    return pd.DataFrame(rows)


def test_trend_channel_pullback_into_channel():
    # 지지선 위에 머무름 (아래로 내려간 적 없음) → 넘기 시작한 게 아니므로 '채널 안'
    ch = fit_channel(_weekly_channel(lambda t, line: (line + 3, line + 1) if t >= 122 else None))
    assert ch["status"] == STATUS_INSIDE
    assert ch["start_date"] == pd.Timestamp("2023-01-06") + pd.Timedelta(weeks=20)   # 과거 최저가
    assert abs(ch["trend_per_year"] * ch["support"] / 52 - 2) < 1e-9                    # 기울기 2
    assert abs(ch["upper"] - ch["support"] - 45) < 1e-9                                 # 직전 최고가 135 지나는 평행선
    assert ch["extras"] == []


def test_trend_channel_break_without_rebound_keeps_line():
    # 마지막 5봉: 지지선 아래로 계속 하락 (반등 없음) → 선 유지, 매도권
    ch = fit_channel(_weekly_channel(lambda t, line: (line - 10 - (t - 125) * 3, line - 12 - (t - 125) * 3) if t >= 125 else None))
    assert ch["status"] == STATUS_SELL
    assert abs(ch["trend_per_year"] * ch["support"] / 52 - 2) < 1e-9


def test_trend_channel_cross_up_is_buy():
    # t=127~128 종가가 지지선 아래 → t=129 종가가 다시 지지선 위 = 지지선을 넘기 시작 → 매수권
    def end(t, line):
        if t in (127, 128):
            return line - 3, line - 5
        if t == 129:
            return line + 2, line - 4
        return (line + 3, line + 1) if t >= 122 else None
    assert fit_channel(_weekly_channel(end))["status"] == STATUS_IN


def test_trend_channel_old_dip_is_not_buy():
    # 지지선 아래 종가가 4주 전 (cross=3주 밖) → 매수권 아님
    def end(t, line):
        if t == 125:
            return line - 3, line - 5
        return (line + 3, line + 1) if t >= 122 else None
    assert fit_channel(_weekly_channel(end))["status"] == STATUS_INSIDE

def test_real_charts_tier_verdicts():
    """실제 시세(2026-11-27)로 차수 판정 확인 — 차트로 눈으로 검증한 결과"""
    from pathlib import Path
    from recommender.trendline import channels_of
    real = pd.read_csv(Path(__file__).parents[1] / "android/core/src/test/resources/parity/real_daily.csv",
                       dtype={"ticker": str}, parse_dates=["date"])
    got = {}
    for t, g in real.groupby("ticker"):
        d, w = channels_of(g)
        got[t] = (d and d["status"], w and w["status"])
    assert got["000660"] == ("매도권", "매도권")          # SK하이닉스: 지지선 이탈 후 반등 없음
    assert got["012450"][1] == "5차 매도권"                # 한화에어로스페이스 주봉
    assert got["015760"][1] == "4차 매도권"                # 한국전력 주봉
    assert got["340570"][0] == "2차 매수권"                # 티앤엘 일봉: 2차 선을 넘기 시작
    assert got["028050"][1] == "채널 위"                   # 삼성E&A 주봉: 꼬리만 넘은 고점 → 선 추가 없음

def test_weekly_resample():
    d = _series("A", [10, 11, 12, 13, 14, 15, 16])  # 2023-01-02(월) ~ 01-10(화)
    w = weekly(d)
    assert len(w) == 2 and w["close"].tolist() == [14, 16] and w["open"].iloc[0] == 10


def test_buy_zone_requires_all_four():
    from recommender.trendline import evaluate
    good = _weekly_channel(lambda t, line: (line + 3, line + 1) if t >= 122 else None)
    ev = evaluate(_series("A", [1.0] * 10), (None, None))  # 데이터 부족 → 모두 미충족
    assert not ev["buy"] and ev["n_ok"] == 0
    assert fit_channel(good)["status"] == STATUS_INSIDE


def test_verdict_levels():
    from recommender.trendline import (VERDICT_HOLD, VERDICT_STRONG_BUY, VERDICT_STRONG_SELL, VERDICT_WEAK_BUY,
                                       VERDICT_WEAK_SELL, evaluate)
    import recommender.trendline as tl

    def ch(status, angle=45.0):
        return {"status": status, "angle": angle}
    orig = tl.channels_of
    try:
        for stock, idx, expected in [
            ((STATUS_IN, STATUS_IN), (STATUS_IN, STATUS_IN), VERDICT_STRONG_BUY),
            ((STATUS_IN, STATUS_IN), (None, STATUS_SELL), VERDICT_WEAK_BUY),
            ((STATUS_SELL, STATUS_SELL), (STATUS_SELL, STATUS_SELL), VERDICT_STRONG_SELL),
            ((STATUS_SELL, STATUS_SELL), (STATUS_IN, STATUS_IN), VERDICT_WEAK_SELL),
            ((STATUS_SELL, STATUS_IN), (STATUS_SELL, STATUS_SELL), VERDICT_HOLD),
        ]:
            tl.channels_of = lambda d, w=0.10, s=stock: tuple(ch(x) if x else None for x in s)
            ev = evaluate(None, tuple(ch(x) if x else None for x in idx))
            assert ev["verdict"] == expected, (stock, idx, ev["verdict"])
    finally:
        tl.channels_of = orig


def test_angle_filter_on_weekly():
    """종목 주봉 추세선이 30도 이하면 매수권으로 인정하지 않음 (기본: 주봉만 검사)"""
    import recommender.trendline as tl
    orig = tl.channels_of
    try:
        tl.channels_of = lambda d, w=None: ({"status": tl.STATUS_IN, "angle": 5.0}, {"status": tl.STATUS_IN, "angle": 25.0})
        assert tl.evaluate(None, (None, None))["verdict"] == tl.VERDICT_HOLD                 # 주봉 25도 → 제외
        assert tl.evaluate(None, (None, None), min_angle=20)["verdict"] == tl.VERDICT_WEAK_BUY
        assert tl.evaluate(None, (None, None), angle_on="off")["verdict"] == tl.VERDICT_WEAK_BUY
        tl.channels_of = lambda d, w=None: ({"status": tl.STATUS_IN, "angle": 5.0}, {"status": tl.STATUS_IN, "angle": 35.0})
        assert tl.evaluate(None, (None, None))["verdict"] == tl.VERDICT_WEAK_BUY             # 주봉 35도 → 통과
        assert tl.evaluate(None, (None, None), angle_on="both")["verdict"] == tl.VERDICT_HOLD  # 일봉 5도 → 제외
    finally:
        tl.channels_of = orig
