package com.stockrec.core

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

/**
 * 추세선 채널 (Python recommender/trendline.py 와 동일). 가격 축은 선형, 모든 선은 같은 기울기.
 *  1) 지지선: 과거 최저가 ↔ 최근 최저가
 *     (과거 최저가 = 최근 저점까지 이은 선이 중간 가격을 뚫지 않는 가장 오래된 저점)
 *  2) 기본 평행선: 과거 최저가 직전(주봉 8주 / 일봉 20일)의 최고가를 지나는 선
 *  3) 과거 → 현재로 진행하며 관리
 *     - 규칙1: 지지선 아래로 내려가도 반등(저점 확정) 전에는 기울기 그대로 연장, 반등하면 과거 최저가 ↔ 반등 저점으로 다시 긋기
 *     - 규칙2: 종가·저가가 모두 맨 위 선 위로 올라간 뒤 꺾이면(고점 확정) 같은 기울기 선을 그 고점에 추가 → 위에서부터 1차, 2차, … 선
 *  4) 판정(마지막 봉): 바로 아래 선을 넘기 시작(최근 3주/5일 안에 그 선 아래 종가 → 지금은 위) → 매수권
 *     (지지선 → 매수권, 평행선 → 평행선 매수권, i차 선 → i차 매수권),
 *     종가가 지지선 아래 → 매도권, i차 선을 깨고 아직 반등 없음 → i차 매도권
 */
enum class ChannelStatus(val label: String, val isBuy: Boolean = false, val isSell: Boolean = false) {
    /** 지지선을 넘기 시작 */
    IN("매수권", isBuy = true),
    /** 평행선을 넘기 시작 */
    IN_UPPER("평행선 매수권", isBuy = true),
    /** 지지선 ~ 평행선 사이 (넘기 시작한 것 아님) */
    INSIDE("채널 안"),
    /** 평행선 ~ 맨 아래 추가선 사이 (넘기 시작한 것 아님) */
    ON_UPPER("평행선 위"),
    SELL("매도권", isSell = true),
    ABOVE("채널 위"),
    /** i차 선을 넘기 시작 */
    TIER_BUY("매수권", isBuy = true),
    /** i차 선을 깨고 반등 없음 */
    TIER_SELL("매도권", isSell = true),
    /** i차 선 위 (넘기 시작한 것 아님) */
    TIER_ON("선 위"),
}

data class ChannelParams(
    val lookback: Int = 156,     // 과거 최저가를 찾는 최근 봉 수
    val recent: Int = 8,         // 처음 '최근 최저가'를 찾는 범위
    val prior: Int = 8,          // 과거 최저가 직전 최고가를 찾는 범위
    val minSpan: Int = 26,       // 과거 최저가 ~ 최근 최저가 최소 간격
    val confirm: Int = 3,        // 저점·고점 확정: 이후 n봉 동안 더 낮은(높은) 값 없음
    val cross: Int = 3,          // 매수권: 최근 n봉 안에 바로 아래 선보다 낮은 종가 → 지금은 그 선 위
    val view: Int = 120,         // 기울기(각도): 최근 n봉을 정사각형 차트에 띄웠을 때의 각도
    val tolRel: Double = 0.03,
    val tolChart: Double = 0.02,
    val barsPerYear: Int = 52,
    val pullback: Int = 26,
) {
    companion object {
        val WEEKLY = ChannelParams()
        val DAILY = ChannelParams(lookback = 250, recent = 20, prior = 20, minSpan = 60, confirm = 5, cross = 5, barsPerYear = 252, pullback = 120)
    }
}

data class Channel(
    val info: StockInfo,
    val status: ChannelStatus,
    /** i차 선 판정일 때 차수 (기본 채널이면 0) */
    val tier: Int,
    val close: Double,
    /** 지지선 현재 값 */
    val support: Double,
    /** 기본 평행선 현재 값 */
    val upper: Double,
    /** 추가선 현재 값 (위에서부터 1차, 2차, …) */
    val extras: List<Double>,
    /** 과거 최저가 날짜 */
    val startDate: LocalDate,
    /** 최근 최저가 날짜 */
    val pivot2Date: LocalDate,
    val trendPerYear: Double,
    /** 추세선 각도(도): 최근 120봉을 정사각형 차트에 띄웠을 때 (세로축 = 그 기간 최저가~최고가) */
    val angle: Double,
    val recentHigh: Double,
    val fromRecentHigh: Double,
    /** 차트용: 봉, support(t) = startLow + slope*(t-a), 선 = support + offsets[i] (오름차순, [0]=기본 평행선) */
    val bars: List<Bar>,
    val a: Int,
    val r: Int,
    val slope: Double,
    val startLow: Double,
    val offsets: List<Double>,
    /** 선이 그려지기 시작하는 봉 (직전 최고가·과거 최저가 중 앞쪽) */
    val firstIdx: Int,
) {
    val label: String get() = if (tier > 0) "${tier}차 ${status.label}" else status.label
    val position: Double get() = (close - support) / (upper - support)
    fun supportAt(t: Int) = if (t < firstIdx) Double.NaN else startLow + slope * (t - a)
    fun upperAt(t: Int) = supportAt(t) + offsets[0]
    /** 위에서부터 j차 선 (1부터) */
    fun tierAt(j: Int, t: Int) = supportAt(t) + offsets.drop(1).sortedDescending()[j - 1]
    val ok get() = status.isBuy
    val sell get() = status.isSell
}

object TrendChannel {
    /** 일봉 → 주봉 (월요일 시작 주, date = 그 주 마지막 거래일) */
    fun weekly(bars: List<Bar>): List<Bar> =
        bars.sortedBy { it.date }
            .groupBy { it.date.with(DayOfWeek.MONDAY) }
            .toSortedMap()
            .values.map { w ->
                Bar(w.last().date, w.first().open, w.maxOf { it.high }, w.minOf { it.low }, w.last().close,
                    w.sumOf { it.volume }, Double.NaN)
            }

    private fun minOf(x: DoubleArray, from: Int, to: Int): Double { var m = Double.POSITIVE_INFINITY; for (i in from until to) if (x[i] < m) m = x[i]; return m }
    private fun maxOf(x: DoubleArray, from: Int, to: Int): Double { var m = Double.NEGATIVE_INFINITY; for (i in from until to) if (x[i] > m) m = x[i]; return m }
    private fun argMin(x: DoubleArray, from: Int, to: Int): Int { var b = from; for (i in from until to) if (x[i] < x[b]) b = i; return b }
    private fun argMax(x: DoubleArray, from: Int, to: Int): Int { var b = from; for (i in from until to) if (x[i] > x[b]) b = i; return b }

    fun fit(info: StockInfo, allBars: List<Bar>, p: ChannelParams = ChannelParams.WEEKLY): Channel? {
        val w = allBars.takeLast(p.lookback + p.prior)
        val n = w.size
        val start = maxOf(0, n - p.lookback)
        if (n - start < p.minSpan + p.recent) return null
        val low = DoubleArray(n) { w[it].low }
        val high = DoubleArray(n) { w[it].high }
        val close = DoubleArray(n) { w[it].close }

        // ---- 과거 최저가 · 직전 최고가
        val chartTol = p.tolChart * (maxOf(high, start, n) - minOf(low, start, n))
        val r0 = argMin(low, n - p.recent, n)
        var a = -1
        var hi = -1
        for (i in start..(r0 - p.minSpan)) {
            if (low[i] >= low[r0]) continue
            if (i > 0 && low[i] > low[i - 1]) continue
            if (i < n - 1 && low[i] > low[i + 1]) continue
            val s0 = (low[r0] - low[i]) / (r0 - i)
            if ((i..r0).any { t -> (low[i] + s0 * (t - i)).let { line -> low[t] < line - maxOf(p.tolRel * line, chartTol) } }) continue
            val h0 = maxOf(0, i - p.prior)
            if (h0 == i) return null
            a = i; hi = argMax(high, h0, i)
            break
        }
        if (a < 0) return null
        val k = p.confirm
        fun pivLow(q: Int, t: Int) = q > a && low[q] <= minOf(low, maxOf(a, q - k), q) && low[q] <= minOf(low, q + 1, t + 1)
        fun pivHigh(q: Int, t: Int) = q > a && high[q] >= maxOf(high, maxOf(a, q - k), q) && high[q] >= maxOf(high, q + 1, t + 1)

        // ---- 과거 → 현재 진행
        val anchors = mutableListOf(hi to high[hi])
        var r = -1
        var slope = Double.NaN
        var broken = false
        var aboveAt = -1   // 마지막 선 추가 이후, 종가·저가가 모두 맨 위 선 위로 처음 올라간 봉
        for (t in a + 1 until n) {
            val q = t - k
            val pl = pivLow(q, t)
            val ph = pivHigh(q, t)
            if (slope.isNaN()) {                                  // 첫 지지선
                if (pl && q - a >= p.minSpan && low[q] > low[a]) { r = q; slope = (low[r] - low[a]) / (r - a) }
                continue
            }
            if (low[t] < low[a] + slope * (t - a)) broken = true   // 규칙1: 지지선 아래 → 연장만
            if (pl && broken && q > r) {                          // 규칙1: 반등 → 다시 긋기
                if (low[q] <= low[a]) return null
                r = q; slope = (low[r] - low[a]) / (r - a); broken = false
            }
            val lt = low[a] + slope * (t - a)
            if (aboveAt < 0 && low[t] > anchors.maxOf { (i, h) -> lt + h - (low[a] + slope * (i - a)) }) aboveAt = t
            if (ph && q > r && aboveAt in 0..q) {                 // 규칙2: 봉 전체가 맨 위 선을 넘은 뒤 꺾임 → 선 추가
                val lq = low[a] + slope * (q - a)
                val top = anchors.maxOf { (i, h) -> lq + h - (low[a] + slope * (i - a)) }
                if (high[q] > top) { anchors += q to high[q]; aboveAt = -1 }
            }
        }
        if (slope.isNaN()) return null

        fun L(t: Int) = low[a] + slope * (t - a)
        val tNow = n - 1
        val offsets = anchors.map { (i, h) -> h - L(i) }.sorted()
        val sup = L(tNow)
        val upper = sup + offsets[0]
        val extraOffsets = offsets.drop(1).sortedDescending()
        val extras = extraOffsets.map { sup + it }
        val c = close[n - 1]
        val lo = low[n - 1]

        fun brokeWithoutRebound(off: Double): Boolean {
            var tb = -1
            for (t in n - 1 downTo a + 1) {
                if (close[t] < L(t) + off && close[t - 1] >= L(t - 1) + off) { tb = t; break }
            }
            if (tb < 0) return false
            for (q in tb until n - k) {
                if (low[q] <= minOf(low, maxOf(0, q - k), q) && low[q] <= minOf(low, q + 1, q + k + 1)) return false
            }
            return true
        }

        /** 바로 아래 선을 넘기 시작: 최근 cross 봉(마지막 봉 제외) 안에 그 선 아래 종가 (지금 종가는 위) */
        fun crossedUp(off: Double) = (maxOf(a + 1, n - 1 - p.cross) until n - 1).any { t -> close[t] < L(t) + off }

        var tier = 0
        val status = when {
            c < sup -> ChannelStatus.SELL
            c < upper -> if (crossedUp(0.0)) ChannelStatus.IN else ChannelStatus.INSIDE
            extras.isEmpty() || c >= extras[0] -> ChannelStatus.ABOVE      // 종가가 이미 맨 위 선 위 → 매수권 아님
            else -> {
                val j = (1..extras.size).first { j -> c >= (if (j < extras.size) extras[j] else upper) }
                val lowerOff = if (j < extras.size) extraOffsets[j] else offsets[0]
                when {
                    crossedUp(lowerOff) -> if (j < extras.size) { tier = j + 1; ChannelStatus.TIER_BUY } else ChannelStatus.IN_UPPER
                    brokeWithoutRebound(extraOffsets[j - 1]) -> { tier = j; ChannelStatus.TIER_SELL }
                    j < extras.size -> { tier = j + 1; ChannelStatus.TIER_ON }
                    else -> ChannelStatus.ON_UPPER
                }
            }
        }
        var recentHigh = Double.NEGATIVE_INFINITY
        for (t in maxOf(0, n - p.pullback) until n) recentHigh = maxOf(recentHigh, close[t])
        val v = minOf(p.view, n)
        val angle = Math.toDegrees(kotlin.math.atan(slope * v / (maxOf(high, n - v, n) - minOf(low, n - v, n))))
        return Channel(
            info, status, tier, c, sup, upper, extras, w[a].date, w[r].date, slope * p.barsPerYear / sup,
            angle, recentHigh, c / recentHigh - 1, w, a, r, slope, low[a], offsets,
            firstIdx = minOf(a, anchors.minOf { it.first }),
        )
    }

    /** 일봉 → 일봉 채널 / 주봉 채널 */
    fun daily(info: StockInfo, bars: List<Bar>): Channel? = fit(info, bars.sortedBy { it.date }, ChannelParams.DAILY)

    fun weeklyChannel(info: StockInfo, bars: List<Bar>): Channel? = fit(info, weekly(bars), ChannelParams.WEEKLY)
}

// ---------------------------------------------------------------------- 4개 차트 매수권 판정
enum class Check(val label: String) {
    STOCK_DAILY("종목 일봉"), STOCK_WEEKLY("종목 주봉"), INDEX_DAILY("지수 일봉"), INDEX_WEEKLY("지수 주봉")
}

/** 지수 하나의 일봉·주봉 채널 */
data class IndexState(val market: String, val series: StockSeries, val daily: Channel?, val weekly: Channel?) {
    val ok get() = daily?.ok == true && weekly?.ok == true
}

/**
 * 종합 판정
 *  강 매수권: 종목 일봉·주봉 + 지수 일봉·주봉 4개 모두 매수권 / 약 매수권: 종목 일봉·주봉 모두 매수권
 *  강 매도권: 4개 모두 매도권(종가·저가 지지선 아래)          / 약 매도권: 종목 일봉·주봉 모두 매도권
 */
enum class Verdict(val label: String, val isBuy: Boolean = false, val isSell: Boolean = false) {
    STRONG_BUY("강 매수권", isBuy = true),
    WEAK_BUY("약 매수권", isBuy = true),
    HOLD("관망"),
    WEAK_SELL("약 매도권", isSell = true),
    STRONG_SELL("강 매도권", isSell = true),
}

/** 종목 추세선 기울기 조건 */
enum class AngleMode(val label: String) { WEEKLY("주봉만"), BOTH("일봉·주봉 모두"), OFF("사용 안 함") }

data class AngleFilter(val minAngle: Double = 30.0, val mode: AngleMode = AngleMode.WEEKLY) {
    /** 지수 차트는 항상 통과 */
    fun pass(c: Check, ch: Channel?): Boolean = when {
        ch == null || mode == AngleMode.OFF -> true
        c == Check.STOCK_WEEKLY -> ch.angle > minAngle
        c == Check.STOCK_DAILY && mode == AngleMode.BOTH -> ch.angle > minAngle
        else -> true
    }
}

data class BuyZoneResult(
    val info: StockInfo,
    val close: Double,
    val channels: Map<Check, Channel?>,
    /** null 이면 기울기 조건 없음 (서버 전체 스캔 후보 수집용) */
    val angleFilter: AngleFilter? = AngleFilter(),
) {
    /** 매수권 + (종목 차트는) 기울기 조건 통과 */
    fun ok(c: Check) = channels[c]?.ok == true && (angleFilter?.pass(c, channels[c]) ?: true)
    /** 매수권 신호는 났지만 기울기가 모자라 제외됨 */
    fun angleRejected(c: Check) = channels[c]?.ok == true && !ok(c)
    val nOk get() = Check.entries.count(::ok)
    /** 4개 차트 모두 매수권 */
    val buy get() = nOk == 4
    /** 종목 일봉·주봉만 매수권 (지수 조건 제외) */
    val stockOk get() = ok(Check.STOCK_DAILY) && ok(Check.STOCK_WEEKLY)
    fun sell(c: Check) = channels[c]?.sell == true

    /** 종목 일봉·주봉 모두 매도권 */
    val stockSell get() = sell(Check.STOCK_DAILY) && sell(Check.STOCK_WEEKLY)

    val verdict: Verdict get() = when {
        buy -> Verdict.STRONG_BUY
        stockOk -> Verdict.WEAK_BUY
        Check.entries.all(::sell) -> Verdict.STRONG_SELL
        stockSell -> Verdict.WEAK_SELL
        else -> Verdict.HOLD
    }
}

object BuyZone {
    /** 국내 지수 */
    val KR_INDEXES = listOf("KOSPI" to "코스피", "KOSDAQ" to "코스닥")
    /** 미국 지수 (Yahoo 심볼) */
    val US_INDEXES = listOf("^GSPC" to "S&P 500", "^IXIC" to "나스닥 종합")

    /** 종목 시장 → 비교할 지수.
     *  국내: 코스닥 → 코스닥, 그 외 → 코스피 / 미국: 나스닥 상장 → 나스닥 종합, NYSE·OTC(핑크) 등 → S&P 500 */
    fun indexFor(market: String) = when (market) {
        "KOSDAQ" -> "KOSDAQ"
        "NASDAQ" -> "^IXIC"
        "NYSE", "OTC", "US" -> "^GSPC"
        else -> "KOSPI"
    }

    fun index(market: String, series: StockSeries, @Suppress("UNUSED_PARAMETER") width: Double = 0.10) = IndexState(
        market, series,
        TrendChannel.daily(series.info, series.bars),
        TrendChannel.weeklyChannel(series.info, series.bars),
    )

    fun evaluate(
        s: StockSeries,
        index: IndexState?,
        @Suppress("UNUSED_PARAMETER") width: Double = 0.10,
        angleFilter: AngleFilter? = AngleFilter(),
    ): BuyZoneResult = BuyZoneResult(
        s.info, s.bars.maxBy { it.date }.close,
        mapOf(
            Check.STOCK_DAILY to TrendChannel.daily(s.info, s.bars),
            Check.STOCK_WEEKLY to TrendChannel.weeklyChannel(s.info, s.bars),
            Check.INDEX_DAILY to index?.daily,
            Check.INDEX_WEEKLY to index?.weekly,
        ),
        angleFilter,
    )

    /** 매수권 → 충족 개수 → 주봉 접점 많은 순 */
    fun sort(list: List<BuyZoneResult>): List<BuyZoneResult> = list.sortedWith(
        compareByDescending<BuyZoneResult> { it.buy }.thenByDescending { it.nOk }
            .thenBy { it.info.ticker }
    )

    /** 데모용: 종목들의 동일가중 지수 (각 종목 첫 종가=1000 으로 맞춘 뒤 날짜별 평균) */
    fun makeIndex(name: String, series: List<StockSeries>): StockSeries {
        val sums = sortedMapOf<LocalDate, DoubleArray>()   // o,h,l,c,count
        for (s in series) {
            val sorted = s.bars.sortedBy { it.date }
            val base = sorted.first().close
            for (b in sorted) {
                val acc = sums.getOrPut(b.date) { DoubleArray(5) }
                acc[0] += b.open / base * 1000; acc[1] += b.high / base * 1000
                acc[2] += b.low / base * 1000; acc[3] += b.close / base * 1000; acc[4] += 1.0
            }
        }
        return StockSeries(StockInfo(name, name, "INDEX"), sums.map { (d, a) ->
            Bar(d, a[0] / a[4], a[1] / a[4], a[2] / a[4], a[3] / a[4], 0.0)
        })
    }
}
