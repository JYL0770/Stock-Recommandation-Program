package com.stockrec.core.lee

import com.stockrec.core.Bar
import com.stockrec.core.Indicators
import com.stockrec.core.InvestorDay
import com.stockrec.core.StockInfo
import com.stockrec.core.StockSeries
import kotlin.math.abs

/*
 * 주식추천_LEE 알고리즘: "급락 후 바닥 반등 초입"
 *
 * 기아·LG전자·엑스게이트·주성엔지니어링·두산에너빌리티·미래에셋증권 일봉 차트의 공통점:
 *  1. 최근 몇 달 안의 고점에서 30% 이상 급락
 *  2. 최근(약 5주 안)에 바닥(최저가)을 찍음
 *  3. 바닥에서 반등을 시작했지만 아직 고점보다 한참 아래 (초입)
 *  4. 보조지표가 동시에 상승 전환 — 스토캐스틱 오실레이터(12,26,9) 양전환, MACD 오실레이터(12,26,9) 양전환,
 *     CCI(9)가 시그널(9) 위, 스토캐스틱 매수 신호(화살표)
 */

/** 판정 등급 */
enum class LeeGrade(val label: String, val rank: Int) {
    STRONG_BUY("강 매수", 0),
    BUY("매수", 1),
    WATCH("관심", 2),
    HOLD("관망", 3),
    SELL("매도", 4),
    STRONG_SELL("강 매도", 5);

    val isBuy get() = this == STRONG_BUY || this == BUY
    val isSell get() = this == SELL || this == STRONG_SELL
}

data class LeeParams(
    /** 고점을 찾는 기간 (바닥 이전 N봉) */
    val peakLookback: Int = 100,
    /** 바닥을 찾는 최근 기간 */
    val troughWindow: Int = 25,
    /** 고점 대비 최소 하락률 */
    val minDrop: Double = 0.30,
    /** 바닥 대비 반등률 범위 */
    val minRebound: Double = 0.05,
    val maxRebound: Double = 0.50,
    /** 현재가가 고점의 몇 % 이하여야 '초입'인지 */
    val maxOfPeak: Double = 0.80,
    /** 지표 상승 확인: N봉 전보다 높아야 함 */
    val riseBars: Int = 2,
    /** 스토캐스틱 매수 신호(화살표)를 최근 몇 봉 안에서 찾을지 */
    val arrowWindow: Int = 10,
)

/** 차트·판정에 쓰는 지표 묶음 (모두 bars 와 같은 길이) */
class LeeIndicators(val bars: List<Bar>) {
    val n = bars.size
    val close = DoubleArray(n) { bars[it].close }
    private val high = DoubleArray(n) { bars[it].high }
    private val low = DoubleArray(n) { bars[it].low }

    val ma20 = Indicators.rollingMean(close, 20, 20)
    val ma60 = Indicators.rollingMean(close, 60, 60)
    val ma200 = Indicators.rollingMean(close, 200, 200)

    /** Fast %K(12) */
    val fastK: DoubleArray = run {
        val hh = Indicators.rollingMax(high, 12, 12)
        val ll = Indicators.rollingMin(low, 12, 12)
        DoubleArray(n) {
            val w = hh[it] - ll[it]
            when { w.isNaN() -> Double.NaN; w <= 0 -> 50.0; else -> (close[it] - ll[it]) / w * 100 }
        }
    }

    /** Slow %K(12,5) / %D(5) — 스토캐스틱 매수 신호(화살표)용 */
    val slowK = Indicators.rollingMean(fastK, 5, 5)
    val slowD = Indicators.rollingMean(slowK, 5, 5)

    /** 스토캐스틱 오실레이터(12,26,9): %K 의 MACD 방식 오실레이터 */
    val stochOsc: DoubleArray = macdHist(fastK)

    /** MACD 오실레이터(12,26,9) = MACD − 시그널 */
    val macdOsc: DoubleArray = macdHist(close)

    /** CCI(9)와 시그널(9) */
    val cci: DoubleArray = run {
        val tp = DoubleArray(n) { (high[it] + low[it] + close[it]) / 3 }
        val ma = Indicators.rollingMean(tp, 9, 9)
        DoubleArray(n) { i ->
            if (ma[i].isNaN()) Double.NaN else {
                var md = 0.0
                for (j in i - 8..i) md += abs(tp[j] - ma[i])
                md /= 9
                if (md == 0.0) 0.0 else (tp[i] - ma[i]) / (0.015 * md)
            }
        }
    }
    val cciSignal = Indicators.rollingMean(cci, 9, 9)

    /** 스토캐스틱 매수 신호: Slow %K 가 %D 를 아래에서 위로 (과매도 쪽, %K < 50) */
    val buyArrow = BooleanArray(n) { i ->
        i > 0 && slowK[i] > slowD[i] && slowK[i - 1] <= slowD[i - 1] && slowK[i] < 50
    }

    /** 스토캐스틱 매도 신호: Slow %K 가 %D 를 위에서 아래로 (과매수 쪽, %K > 50) */
    val sellArrow = BooleanArray(n) { i ->
        i > 0 && slowK[i] < slowD[i] && slowK[i - 1] >= slowD[i - 1] && slowK[i] > 50
    }

    private fun macdHist(x: DoubleArray): DoubleArray {
        val e12 = Indicators.ewm(x, 2.0 / 13, 12)
        val e26 = Indicators.ewm(x, 2.0 / 27, 26)
        val m = DoubleArray(x.size) { e12[it] - e26[it] }
        val s = Indicators.ewm(m, 2.0 / 10, 9)
        return DoubleArray(x.size) { m[it] - s[it] }
    }
}

/** 개별 조건 */
data class LeeCheck(val key: String, val label: String, val ok: Boolean, val detail: String)

class LeeResult(
    val info: StockInfo,
    val ind: LeeIndicators,
    /** 판정 시점 (보통 마지막 봉) */
    val t: Int,
    val grade: LeeGrade,
    /** 급락·바닥·반등 조건 (매수 쪽) */
    val setup: List<LeeCheck>,
    /** 지표 상승 전환 신호 (매수 쪽) */
    val signals: List<LeeCheck>,
    /** 매도 쪽 조건·신호 (매도 판정일 때만 의미 있음) */
    val sellSetup: List<LeeCheck>,
    val sellSignals: List<LeeCheck>,
    val peak: Double, val peakIdx: Int,
    val trough: Double, val troughIdx: Int,
    /** 기준 6종목(기아·LG전자·엑스게이트·주성엔지니어링·두산에너빌리티·미래에셋증권)과 닮은 정도 0~100 */
    val score: Double = 0.0,
    val scoreParts: List<Pair<String, Double>> = emptyList(),
    /** 조건검색 A~H 판정 (국내만, 해외는 null) */
    val condEval: ConditionSearch.Eval? = null,
) {
    /** 조건검색 A~H 항목 (해외는 빈 목록) */
    val cond: List<LeeCheck> get() = condEval?.checks ?: emptyList()
    /** 조건검색식 (기본 A and B and C and D and (E or F) and G and H) 충족 */
    val condOk get() = condEval?.matched == true

    /** 조건식 설정이 바뀌었을 때 같은 시세로 다시 판정 */
    fun withCond(p: ConditionSearch.Params): LeeResult =
        if (condEval == null || condEval.params == p) this
        else LeeResult(info, ind, t, grade, setup, signals, sellSetup, sellSignals, peak, peakIdx, trough, troughIdx, score, scoreParts,
            ConditionSearch.evaluate(condEval.snap, p))

    val bars get() = ind.bars
    val close get() = ind.close[t]
    val date get() = bars[t].date
    /** 고점 대비 하락률 (바닥 기준, 양수) */
    val drop get() = 1 - trough / peak
    /** 바닥 대비 반등률 */
    val rebound get() = close / trough - 1
    /** 고점 대비 현재가 위치 */
    val fromPeak get() = close / peak - 1
    val setupOk get() = setup.all { it.ok }
    val nSignals get() = signals.count { it.ok }
    val daysFromTrough get() = t - troughIdx


    /** 판정 이유 한 줄 */
    fun reason(): String = when (grade) {
        LeeGrade.STRONG_BUY -> "고점 대비 ${pct(drop)} 급락 후 바닥에서 ${pct(rebound)} 반등, 보조지표 ${signals.size}개 모두 상승 전환 (유사도 ${score.toInt()}점)"
        LeeGrade.BUY -> "고점 대비 ${pct(drop)} 급락 후 ${pct(rebound)} 반등, 보조지표 $nSignals/${signals.size} 상승 전환 (" +
            signals.filterNot { it.ok }.joinToString(", ") { "${it.label} 미충족" } + ")"
        LeeGrade.WATCH -> "급락 후 반등 중이지만 " + if (nSignals < 3) "보조지표 상승 전환이 부족 ($nSignals/${signals.size})"
            else "기준 종목과의 유사도가 낮음 (${score.toInt()}점)"
        LeeGrade.SELL, LeeGrade.STRONG_SELL ->
            "최근 고점에서 꺾이며 보조지표 ${sellSignals.count { it.ok }}/${sellSignals.size} 하락 전환 (" +
                sellSignals.filter { it.ok }.joinToString(", ") { it.label } + ")"
        LeeGrade.HOLD -> setup.firstOrNull { !it.ok }?.let { "조건 미충족: ${it.label} (${it.detail})" } ?: "조건 미충족"
    }

    companion object {
        fun pct(x: Double) = if (x.isNaN()) "-" else "%.1f%%".format(x * 100)
    }
}

object Rebound {
    /** 등급 → 조건검색 충족 → 유사도 → 신호 수 → 하락폭 */
    fun sort(list: List<LeeResult>) = list.sortedWith(
        compareBy<LeeResult>({ it.grade.rank }, { if (it.condOk) 0 else 1 }, { -it.score }, { -it.nSignals }, { -it.drop }))

    private val US_MARKETS = setOf("NYSE", "NASDAQ", "OTC", "US", "AMEX")
    /** 국내 종목인지 (조건검색은 국내 수급 데이터가 있어야 함) */
    fun isKr(market: String) = market !in US_MARKETS

    /** 강 매수·매수에 필요한 최소 유사도 */
    const val STRONG_SCORE = 85.0
    const val BUY_SCORE = 70.0

    /** z0 에서 0 → a~b 구간 1 → z1 에서 0 인 사다리꼴 */
    private fun tri(x: Double, z0: Double, a: Double, b: Double, z1: Double): Double =
        if (x.isNaN()) 0.0 else minOf((x - z0) / (a - z0), (z1 - x) / (z1 - b)).coerceIn(0.0, 1.0)

    /** 종목 일봉 판정. t: 판정 시점 (기본 마지막 봉) */
    fun evaluate(
        s: StockSeries, p: LeeParams = LeeParams(), t0: Int? = null, investor: List<InvestorDay>? = null,
        cp: ConditionSearch.Params = ConditionSearch.Params(),
    ): LeeResult? {
        val bars = s.bars.sortedBy { it.date }
        if (bars.size < 60) return null
        val ind = LeeIndicators(bars)
        val t = (t0 ?: bars.lastIndex).coerceIn(0, bars.lastIndex)
        if (t < 40) return null
        val c = ind.close[t]

        // ---------------------------------------------------- 매수 쪽: 급락 → 바닥 → 반등 초입
        var tr = t
        for (i in maxOf(0, t - p.troughWindow + 1)..t) if (bars[i].low < bars[tr].low) tr = i
        val trough = bars[tr].low
        var pk = tr
        for (i in maxOf(0, tr - p.peakLookback)..tr) if (bars[i].high > bars[pk].high) pk = i
        val peak = bars[pk].high
        val drop = 1 - trough / peak
        val reb = c / trough - 1

        val setup = listOf(
            LeeCheck("drop", "고점 대비 ${pct(p.minDrop)} 이상 급락", drop >= p.minDrop,
                "고점 ${bars[pk].date} → 바닥 ${bars[tr].date}: ${pct(drop)} 하락"),
            LeeCheck("trough", "최근 ${p.troughWindow}봉 안에 바닥", tr < t,
                if (tr < t) "바닥 ${bars[tr].date} (${t - tr}봉 전)" else "오늘이 최저가 (아직 반등 전)"),
            LeeCheck("rebound", "바닥에서 ${pct(p.minRebound)}~${pct(p.maxRebound)} 반등", reb >= p.minRebound && reb <= p.maxRebound,
                "바닥 대비 ${pct(reb)}"),
            LeeCheck("early", "고점의 ${pct(p.maxOfPeak)} 이하 (반등 초입)", c <= peak * p.maxOfPeak,
                "현재가는 고점의 ${pct(c / peak)}"),
        )

        fun rising(x: DoubleArray) = t - p.riseBars >= 0 && x[t] > x[t - p.riseBars]
        val arrowAt = (t downTo maxOf(1, t - p.arrowWindow + 1)).firstOrNull { ind.buyArrow[it] }
        val signals = listOf(
            LeeCheck("stoch", "스토캐스틱 오실레이터 상승", ind.stochOsc[t] > 0 && rising(ind.stochOsc),
                "${f1(ind.stochOsc[t])} (${p.riseBars}봉 전 ${f1(ind.stochOsc.getOrNaN(t - p.riseBars))})"),
            LeeCheck("macd", "MACD 오실레이터 상승", ind.macdOsc[t] > 0 && rising(ind.macdOsc),
                "${f2(ind.macdOsc[t] / c * 100)}% (가격 대비)"),
            LeeCheck("cci", "CCI 시그널 위", ind.cci[t] > ind.cciSignal[t] && ind.cci[t] > -100,
                "CCI ${f1(ind.cci[t])} / 시그널 ${f1(ind.cciSignal[t])}"),
            LeeCheck("arrow", "스토캐스틱 매수 신호", arrowAt != null,
                arrowAt?.let { "${bars[it].date} (${t - it}봉 전)" } ?: "최근 ${p.arrowWindow}봉 안에 없음"),
        )

        // ---------------------------------------------------- 매도 쪽: 급등 → 고점 → 꺾임 (내 주식 평가용)
        var spk = t
        for (i in maxOf(0, t - p.troughWindow + 1)..t) if (bars[i].high > bars[spk].high) spk = i
        val speak = bars[spk].high
        var sbase = spk
        for (i in maxOf(0, spk - p.peakLookback)..spk) if (bars[i].low < bars[sbase].low) sbase = i
        val rise = speak / bars[sbase].low - 1
        val fall = 1 - c / speak
        val sellSetup = listOf(
            LeeCheck("rise", "저점 대비 ${pct(p.minDrop)} 이상 급등", rise >= p.minDrop, "저점 대비 ${pct(rise)} 상승"),
            LeeCheck("peak", "최근 ${p.troughWindow}봉 안에 고점", spk < t, "고점 ${bars[spk].date}"),
            LeeCheck("fall", "고점에서 5% 이상 하락", fall >= 0.05, "고점 대비 -${pct(fall)}"),
        )
        fun falling(x: DoubleArray) = t - p.riseBars >= 0 && x[t] < x[t - p.riseBars]
        val sellArrowAt = (t downTo maxOf(1, t - p.arrowWindow + 1)).firstOrNull { ind.sellArrow[it] }
        val sellSignals = listOf(
            LeeCheck("stoch", "스토캐스틱 오실레이터 하락", ind.stochOsc[t] < 0 && falling(ind.stochOsc), f1(ind.stochOsc[t])),
            LeeCheck("macd", "MACD 오실레이터 하락", ind.macdOsc[t] < 0 && falling(ind.macdOsc), "${f2(ind.macdOsc[t] / c * 100)}%"),
            LeeCheck("cci", "CCI 시그널 아래", ind.cci[t] < ind.cciSignal[t] && ind.cci[t] < 100,
                "CCI ${f1(ind.cci[t])} / 시그널 ${f1(ind.cciSignal[t])}"),
            LeeCheck("arrow", "스토캐스틱 매도 신호", sellArrowAt != null, sellArrowAt?.let { "${bars[it].date}" } ?: "없음"),
        )

        // ---------------------------------------------------- 기준 6종목과 닮은 정도 (스크린샷 시점 값 기준)
        //  하락 49~62%, 반등 14~33%, 60일선 아래(0.67~0.95배), 매수 신호 1~7봉 전, 스토캐스틱 오실레이터 1.7~7.5, CCI 40~151 & 시그널 위
        val arrowAge = (t downTo maxOf(1, t - 30)).firstOrNull { ind.buyArrow[it] }?.let { t - it } ?: 99
        val parts = listOf(
            "하락폭" to 20 * tri(drop, 0.30, 0.45, 0.62, 0.85),
            "반등폭" to 20 * tri(reb, 0.05, 0.13, 0.33, 0.50),
            "60일선 아래" to 15 * tri(c / ind.ma60[t], 0.50, 0.67, 0.96, 1.05),
            "매수 신호 신선도" to 15 * when { arrowAge <= 7 -> 1.0; arrowAge <= 10 -> 0.5; else -> 0.0 },
            "스토캐스틱 초입" to 15 * tri(ind.stochOsc[t], 0.0, 1.5, 8.0, 12.0),
            "CCI 상향" to 15 * if (ind.cci[t] > ind.cciSignal[t] && ind.cci[t] in 30.0..160.0) 1.0 else 0.0,
        )
        val score = parts.sumOf { it.second }

        val nSig = signals.count { it.ok }
        val nSell = sellSignals.count { it.ok }
        val grade = when {
            setup.all { it.ok } && nSig == signals.size && score >= STRONG_SCORE -> LeeGrade.STRONG_BUY
            setup.all { it.ok } && nSig >= 3 && score >= BUY_SCORE -> LeeGrade.BUY
            setup.all { it.ok } -> LeeGrade.WATCH
            sellSetup.all { it.ok } && nSell == sellSignals.size -> LeeGrade.STRONG_SELL
            sellSetup.all { it.ok } && nSell >= 3 -> LeeGrade.SELL
            else -> LeeGrade.HOLD
        }
        val cond = if (isKr(s.info.market) && t >= 20)
            ConditionSearch.evaluate(ConditionSearch.snap(s.info.ticker, s.info.name, s.info.market, bars, t, investor), cp) else null
        return LeeResult(s.info, ind, t, grade, setup, signals, sellSetup, sellSignals, peak, pk, trough, tr, score, parts, cond)
    }

    private fun pct(x: Double) = LeeResult.pct(x)
    private fun f1(x: Double) = if (x.isNaN()) "-" else "%.1f".format(x)
    private fun f2(x: Double) = if (x.isNaN()) "-" else "%.2f".format(x)
    private fun DoubleArray.getOrNaN(i: Int) = if (i in indices) this[i] else Double.NaN
}
