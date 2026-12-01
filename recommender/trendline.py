"""추세선 채널 → 매수권/매도권 판정 (종목 일봉·주봉 + 지수 일봉·주봉).

사용자가 차트에 긋는 방식을 그대로 옮겼습니다 (가격 축은 선형, 모든 선은 같은 기울기).
  1) 지지선: '과거 최저가'와 '최근 최저가'를 잇는 선
     - 과거 최저가: 최근 저점까지 이은 선이 중간 가격을 뚫지 않는 가장 오래된 저점
  2) 평행선: 과거 최저가 바로 앞(주봉 8주 / 일봉 20일)의 최고가를 지나는 같은 기울기 선
     → 지지선 ~ 평행선 = 기본 채널
  3) 과거 → 현재로 진행하며 선을 관리
     - 규칙1: 가격이 지지선 아래로 내려가도 반등(저점 확정) 전에는 선을 바꾸지 않고 기울기 그대로 연장.
              반등하면 과거 최저가 ↔ 반등 저점으로 다시 긋기
     - 규칙2: 종가와 저가가 모두 맨 위 선 위로 올라간 뒤 꺾여 내려오면(고점 확정) 같은 기울기 선을 그 고점에 하나 더 긋기
       → 추가된 선은 위에서부터 1차, 2차, … 매수·매도 기준선
  4) 판정 (마지막 봉 기준)
     - 매수권: 바로 아래 추세선을 '넘기 시작' (최근 3주 / 5일 안에 그 선 아래 종가 → 지금은 위).
               종가가 이미 맨 위 선 위면 제외. 종목은 추세선 각도(최근 120봉 정사각형 차트 기준)가 30도 초과일 때만
               지지선 → 매수권, 평행선 → 평행선 매수권, i차 선 → i차 매수권
     - 매도권: 종가가 지지선 아래 / i차 매도권: i차 선을 종가로 깨고 아직 반등 없음
     - 그 외: 채널 안 · 평행선 위 · i차 선 위 · 채널 위
"""
from __future__ import annotations

from dataclasses import dataclass

import numpy as np
import pandas as pd

# 매수권 = 바로 아래 추세선을 '넘기 시작'한 경우 (최근 cross 봉 안에 그 선 아래 종가 → 지금은 위)
STATUS_IN = "매수권"             # 지지선을 넘기 시작
STATUS_IN_UPPER = "평행선 매수권"  # 평행선을 넘기 시작
STATUS_INSIDE = "채널 안"         # 지지선 ~ 평행선 사이 (돌파 아님)
STATUS_ON_UPPER = "평행선 위"     # 평행선 ~ 맨 아래 추가선 사이 (돌파 아님)
STATUS_TOUCH = STATUS_INSIDE     # (이전 이름 호환)
STATUS_SELL = "매도권"           # 종가가 지지선 아래
STATUS_BELOW = STATUS_SELL       # (이전 이름 호환)
STATUS_ABOVE = "채널 위"          # 맨 위 선보다 위


def tier_label(kind: str, tier: int) -> str:
    """i차 선 판정 이름: kind = 'buy'(i차 선을 넘기 시작) | 'sell'(i차 선 이탈, 반등 없음) | 'on'(i차 선 위)"""
    return f"{tier}차 " + {"buy": "매수권", "sell": "매도권", "on": "선 위"}[kind]


def is_buy_status(s: str | None) -> bool:
    return s is not None and s.endswith("매수권")


def is_sell_status(s: str | None) -> bool:
    return s is not None and (s == STATUS_SELL or s.endswith("차 매도권"))


@dataclass(frozen=True)
class ChannelParams:
    lookback: int = 156       # 과거 최저가를 찾는 최근 봉 수 (주봉 3년)
    recent: int = 8           # 처음 선을 정할 때 '최근 최저가'를 찾는 범위
    prior: int = 8            # 과거 최저가 직전 최고가를 찾는 범위
    min_span: int = 26        # 과거 최저가 ~ 최근 최저가 최소 간격
    confirm: int = 3          # 저점·고점 확정: 이후 n봉 동안 더 낮은(높은) 값이 없으면 확정
    cross: int = 3            # 매수권: 최근 n봉 안에 바로 아래 선보다 낮은 종가가 있었고 지금은 그 선 위
    view: int = 120           # 기울기(각도) 계산: 최근 n봉을 정사각형 차트에 띄웠을 때의 각도
    tol_rel: float = 0.03     # 지지선이 가격을 '뚫는지' 판단 허용폭: 선 값의 3%
    tol_chart: float = 0.02   #   또는 차트 높이의 2% 중 큰 값
    bars_per_year: int = 52
    pullback: int = 26        # '최근 고점' 기준 기간


WEEKLY = ChannelParams()
DAILY = ChannelParams(lookback=250, recent=20, prior=20, min_span=60, confirm=5, cross=5, bars_per_year=252, pullback=120)


def weekly(daily: pd.DataFrame) -> pd.DataFrame:
    """한 종목 일봉 → 주봉 (월요일 시작 주, date=그 주 마지막 거래일)"""
    d = daily.sort_values("date")
    week = d["date"] - pd.to_timedelta(d["date"].dt.weekday, unit="D")
    g = d.groupby(week.values, sort=True)
    return pd.DataFrame({
        "date": g["date"].last().values,
        "open": g["open"].first().values,
        "high": g["high"].max().values,
        "low": g["low"].min().values,
        "close": g["close"].last().values,
    })


def _past_low(low, high, n, start, p):
    """과거 최저가 / 처음 최근 최저가 / 직전 최고가 인덱스"""
    chart_tol = p.tol_chart * (high[start:].max() - low[start:].min())
    r0 = n - p.recent + int(np.argmin(low[n - p.recent:]))
    for i in range(start, r0 - p.min_span + 1):
        if low[i] >= low[r0]:
            continue
        if i > 0 and low[i] > low[i - 1]:
            continue
        if i < n - 1 and low[i] > low[i + 1]:
            continue
        slope = (low[r0] - low[i]) / (r0 - i)
        line = low[i] + slope * (np.arange(i, r0 + 1) - i)
        tol = np.maximum(p.tol_rel * line, chart_tol)
        if (low[i:r0 + 1] < line - tol).any():
            continue
        h0 = max(0, i - p.prior)
        if h0 == i:
            return None
        return i, h0 + int(np.argmax(high[h0:i]))
    return None


def fit_channel(bars: pd.DataFrame, p: ChannelParams = WEEKLY) -> dict | None:
    """봉(일봉 또는 주봉) → 채널 정보 dict (추세선이 없으면 None)"""
    w = bars.sort_values("date").tail(p.lookback + p.prior).reset_index(drop=True)
    n = len(w)
    start = max(0, n - p.lookback)
    if n - start < p.min_span + p.recent:
        return None
    low = w["low"].to_numpy(float)
    high = w["high"].to_numpy(float)
    close = w["close"].to_numpy(float)
    found = _past_low(low, high, n, start, p)
    if found is None:
        return None
    a, hi = found
    k = p.confirm

    def piv_low(q, t):
        return q > a and low[q] <= low[max(a, q - k):q].min() and low[q] <= low[q + 1:t + 1].min()

    def piv_high(q, t):
        return q > a and high[q] >= high[max(a, q - k):q].max() and high[q] >= high[q + 1:t + 1].max()

    anchors = [(hi, high[hi])]
    r = None
    slope = None
    broken = False
    above_at = None      # 마지막 선 추가 이후, 종가·저가가 모두 맨 위 선 위로 처음 올라간 봉
    for t in range(a + 1, n):
        q = t - k
        pl = piv_low(q, t)
        ph = piv_high(q, t)
        if slope is None:                       # 첫 지지선: 과거 최저가 다음 첫 확정 저점
            if pl and q - a >= p.min_span and low[q] > low[a]:
                r = q
                slope = (low[r] - low[a]) / (r - a)
            continue
        if low[t] < low[a] + slope * (t - a):  # 규칙1: 지지선 아래 → 반등 전까지 연장만
            broken = True
        if pl and broken and q > r:             # 규칙1: 반등 → 다시 긋기
            if low[q] <= low[a]:
                return None                     # 과거 최저가까지 무너짐 → 추세 끝
            r = q
            slope = (low[r] - low[a]) / (r - a)
            broken = False
        lt = low[a] + slope * (t - a)
        if above_at is None and low[t] > max(lt + h - (low[a] + slope * (i - a)) for i, h in anchors):
            above_at = t                        # 종가·저가 모두 맨 위 선 위 (저가 > 선 ⇒ 종가 > 선)
        if ph and q > r and above_at is not None and above_at <= q:   # 규칙2: 봉 전체가 맨 위 선을 넘은 뒤 꺾임 → 선 추가
            lq = low[a] + slope * (q - a)
            top = max(lq + h - (low[a] + slope * (i - a)) for i, h in anchors)
            if high[q] > top:
                anchors.append((q, high[q]))
                above_at = None
    if slope is None:
        return None

    def L(t):
        return low[a] + slope * (t - a)

    t_now = n - 1
    offsets = sorted(h - L(i) for i, h in anchors)        # 오름차순: [기본 평행선, 추가선…]
    sup = L(t_now)
    upper = sup + offsets[0]
    extras = [sup + o for o in sorted(offsets[1:], reverse=True)]   # 위에서부터 1차, 2차, …
    extra_offsets = sorted(offsets[1:], reverse=True)
    c, lo = close[-1], low[-1]

    def broke_without_rebound(off):
        """가장 최근에 이 선을 종가로 깨고 내려온 뒤 아직 반등(저점 확정) 없음?"""
        tb = None
        for t in range(n - 1, a, -1):
            if close[t] < L(t) + off and close[t - 1] >= L(t - 1) + off:
                tb = t
                break
        if tb is None:
            return False
        for q in range(tb, n - k):
            if low[q] <= low[max(0, q - k):q].min() and low[q] <= low[q + 1:q + k + 1].min():
                return False
        return True

    def crossed_up(off):
        """바로 아래 선을 넘기 시작: 최근 cross 봉(마지막 봉 제외) 안에 그 선 아래 종가가 있었음 (지금 종가는 위)"""
        return any(close[t] < L(t) + off for t in range(max(a + 1, n - 1 - p.cross), n - 1))

    # 바로 아래 선 찾기: 오름차순 [지지선(0), 평행선, 추가선 n차 … 1차]
    tier = 0
    if c < sup:
        status = STATUS_SELL
    elif c < upper:                                        # 지지선 ~ 평행선
        status = STATUS_IN if crossed_up(0.0) else STATUS_INSIDE
    elif not extras or c >= extras[0]:
        status = STATUS_ABOVE                              # 종가가 이미 맨 위 선 위 → 매수권 아님
    else:
        # c 가 들어 있는 구간: lower(j) <= c < extras[j-1]
        j = next(j for j in range(1, len(extras) + 1) if c >= (extras[j] if j < len(extras) else upper))
        lower_off = extra_offsets[j] if j < len(extras) else offsets[0]
        if crossed_up(lower_off):                          # 바로 아래 선을 넘기 시작 → 매수권
            if j < len(extras):
                status, tier = tier_label("buy", j + 1), j + 1
            else:
                status = STATUS_IN_UPPER
        elif broke_without_rebound(extra_offsets[j - 1]):  # 위 선을 깨고 반등 없음 → 매도권
            status, tier = tier_label("sell", j), j
        elif j < len(extras):
            status, tier = tier_label("on", j + 1), j + 1
        else:
            status = STATUS_ON_UPPER
    recent_high = close[-p.pullback:].max()
    v = min(p.view, n)
    angle = float(np.degrees(np.arctan(slope * v / (high[-v:].max() - low[-v:].min()))))
    return {
        "status": status,
        "tier": tier,
        "angle": angle,                                 # 최근 120봉 정사각형 차트에서의 추세선 각도(도)
        "close": c,
        "support": sup,                                 # 지지선
        "upper": upper,                                 # 기본 평행선
        "extras": extras,                               # 추가선 (위에서부터 1차, 2차, …)
        "start_date": w["date"].iloc[a],                # 과거 최저가 날짜
        "pivot2_date": w["date"].iloc[r],               # 최근 최저가 날짜
        "trend_per_year": slope * p.bars_per_year / sup,
        "recent_high": recent_high,
        "from_recent_high": c / recent_high - 1,
        # 차트용: support(t) = start_low + slope*(t-a)  (t = 봉 인덱스)
        "_a": a, "_r": r, "_slope": slope, "_start_low": low[a], "_offsets": offsets, "_anchors": anchors, "_bars": w,
    }


def channel_lines(ch: dict) -> pd.DataFrame:
    """차트용: 봉 + 지지선/기본 평행선/추가선 값"""
    w = ch["_bars"]
    t = np.arange(len(w))
    first = min([ch["_a"]] + [i for i, _ in ch["_anchors"]])
    sup = ch["_start_low"] + ch["_slope"] * (t - ch["_a"])
    out = w.copy()
    out["support"] = np.where(t >= first, sup, np.nan)
    out["upper"] = out["support"] + ch["_offsets"][0]
    for j, o in enumerate(sorted(ch["_offsets"][1:], reverse=True), 1):
        out[f"tier{j}"] = out["support"] + o
    return out


# ------------------------------------------------------------------ 4개 차트 매수권 판정
CHECKS = ("stock_daily", "stock_weekly", "index_daily", "index_weekly")
CHECK_LABELS = {"stock_daily": "종목 일봉", "stock_weekly": "종목 주봉",
                "index_daily": "지수 일봉", "index_weekly": "지수 주봉"}


def channels_of(daily: pd.DataFrame, width: float | None = None) -> tuple[dict | None, dict | None]:
    """일봉 → (일봉 채널, 주봉 채널). width 는 이전 버전 호환용 (사용 안 함)"""
    return fit_channel(daily, DAILY), fit_channel(weekly(daily), WEEKLY)


# 종합 판정
#  강 매수권: 종목 일봉·주봉 + 지수 일봉·주봉 4개 모두 매수권   / 약 매수권: 종목 일봉·주봉 모두 매수권
#  강 매도권: 4개 모두 매도권(종가·저가 지지선 아래)           / 약 매도권: 종목 일봉·주봉 모두 매도권
VERDICT_STRONG_BUY = "강 매수권"
VERDICT_WEAK_BUY = "약 매수권"
VERDICT_HOLD = "관망"
VERDICT_WEAK_SELL = "약 매도권"
VERDICT_STRONG_SELL = "강 매도권"


def passes(ch: dict | None) -> bool:
    """매수권 (기본 채널 매수권 또는 i차 매수권)"""
    return ch is not None and is_buy_status(ch["status"])


MIN_ANGLE = 30.0           # 종목 추세선 최소 각도(도)
ANGLE_ON = "weekly"        # 각도 조건을 볼 차트: "weekly" | "both" | "off"


def angle_ok(ch: dict | None, key: str, min_angle: float = MIN_ANGLE, angle_on: str = ANGLE_ON) -> bool:
    """종목 차트의 추세선 기울기 조건 (지수 차트는 항상 통과)"""
    if key.startswith("index") or angle_on == "off" or ch is None:
        return True
    if key == "stock_daily" and angle_on != "both":
        return True
    return ch["angle"] > min_angle


def evaluate(stock_daily: pd.DataFrame, index_channels: tuple[dict | None, dict | None],
             width: float | None = None, min_angle: float = MIN_ANGLE, angle_on: str = ANGLE_ON) -> dict:
    """종목 일봉 + (지수 일봉 채널, 지수 주봉 채널) → 4개 차트 판정.
    매수권은 종목 추세선 기울기가 min_angle 도를 넘어야 인정 (기본: 주봉 30도)"""
    sd, sw = channels_of(stock_daily, width)
    chs = {"stock_daily": sd, "stock_weekly": sw,
           "index_daily": index_channels[0], "index_weekly": index_channels[1]}
    ok = {k: passes(v) and angle_ok(v, k, min_angle, angle_on) for k, v in chs.items()}
    sell = {k: v is not None and is_sell_status(v["status"]) for k, v in chs.items()}
    stock_ok = ok["stock_daily"] and ok["stock_weekly"]
    stock_sell = sell["stock_daily"] and sell["stock_weekly"]
    if all(ok.values()):
        verdict = VERDICT_STRONG_BUY
    elif stock_ok:
        verdict = VERDICT_WEAK_BUY
    elif all(sell.values()):
        verdict = VERDICT_STRONG_SELL
    elif stock_sell:
        verdict = VERDICT_WEAK_SELL
    else:
        verdict = VERDICT_HOLD
    return {"channels": chs, "ok": ok, "sell": sell, "n_ok": sum(ok.values()), "buy": all(ok.values()),
            "stock_ok": stock_ok, "verdict": verdict}


def make_index(daily: pd.DataFrame, tickers) -> pd.DataFrame:
    """데모용: 종목들의 동일가중 지수 (시작=1000)"""
    d = daily[daily["ticker"].isin(list(tickers))]
    base = d.groupby("ticker")["close"].transform("first")
    norm = d[["open", "high", "low", "close"]].div(base, axis=0) * 1000
    norm["date"] = d["date"]
    return norm.groupby("date", as_index=False)[["open", "high", "low", "close"]].mean()


def load_index_daily(daily: pd.DataFrame, meta: pd.DataFrame | None, data_dir: str | None) -> dict[str, pd.DataFrame]:
    """지수 일봉. data_dir/index_KOSPI.parquet 등이 있으면 사용, 데모(data_dir=None)는 종목 동일가중 지수"""
    from pathlib import Path
    out = {}
    for m in ("KOSPI", "KOSDAQ"):
        if data_dir is not None:
            f = Path(data_dir) / f"index_{m}.parquet"
            if f.exists():
                out[m] = pd.read_parquet(f)
        elif meta is not None and "market" in meta:
            tickers = meta.loc[meta["market"] == m, "ticker"]
            if len(tickers):
                out[m] = make_index(daily, tickers)
    return out


def scan(daily: pd.DataFrame, meta: pd.DataFrame | None, index_daily: dict[str, pd.DataFrame],
         width: float | None = None, only_buy: bool = True) -> tuple[pd.DataFrame, dict]:
    """전체 종목 4개 차트 판정.

    index_daily: {"KOSPI": 지수 일봉, "KOSDAQ": ...}. 반환: (종목별 결과 표, 지수별 (일봉채널, 주봉채널))
    """
    idx = {m: channels_of(df, width) for m, df in index_daily.items()}
    market = meta.set_index("ticker")["market"].to_dict() if meta is not None and "market" in meta else {}
    names = meta.set_index("ticker")["name"].to_dict() if meta is not None and "name" in meta else {}
    rows = []
    for t, g in daily.groupby("ticker"):
        m = market.get(t, "KOSPI")
        ev = evaluate(g, idx.get(m, (None, None)), width)
        if only_buy and not ev["buy"]:
            continue
        sd, sw = ev["channels"]["stock_daily"], ev["channels"]["stock_weekly"]
        rows.append({
            "ticker": t, "name": names.get(t, t), "market": m, "buy": ev["buy"], "n_ok": ev["n_ok"],
            **{f"ok_{k}": v for k, v in ev["ok"].items()},
            "close": g.sort_values("date")["close"].iloc[-1],
            "verdict": ev["verdict"],
            "d_status": sd and sd["status"], "d_support": sd and sd["support"], "d_upper": sd and sd["upper"],
            "w_status": sw and sw["status"], "w_support": sw and sw["support"], "w_upper": sw and sw["upper"],
        })
    out = pd.DataFrame(rows)
    if not out.empty:
        out = out.sort_values(["buy", "n_ok"], ascending=False).reset_index(drop=True)
    return out, idx
