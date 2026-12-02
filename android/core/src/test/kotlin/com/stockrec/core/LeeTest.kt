package com.stockrec.core

import com.stockrec.core.lee.LeeCandidate
import com.stockrec.core.lee.LeeGrade
import com.stockrec.core.lee.LeeScanSummary
import com.stockrec.core.lee.Rebound
import org.junit.Assume.assumeTrue
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 주식추천_LEE: 급락 후 바닥 반등 초입 */
class LeeTest {
    private fun res(name: String) = javaClass.getResource("/parity/$name")!!.readText()

    /** 상승 → 45% 급락 → 바닥 → 반등 */
    private fun crashRebound(reboundDays: Int = 8): List<Bar> {
        val closes = mutableListOf<Double>()
        var p = 100.0
        repeat(150) { i -> p *= 1.003 + 0.004 * kotlin.math.sin(i / 5.0); closes += p }
        val top = p
        repeat(40) { i -> p = top * (1 - 0.45 * (i + 1) / 40.0) + 0.6 * kotlin.math.sin(i.toDouble()); closes += p }
        repeat(reboundDays) { p *= 1.02; closes += p }
        val d0 = LocalDate.of(2025, 1, 1)
        return closes.mapIndexed { i, c -> Bar(d0.plusDays(i.toLong()), c * 0.995, c * 1.01, c * 0.99, c, 1000.0) }
    }

    @Test
    fun crashThenReboundIsBuySetup() {
        val r = assertNotNull(Rebound.evaluate(StockSeries(StockInfo("T"), crashRebound())))
        for (c in r.setup) assertTrue(c.ok, "${c.label}: ${c.detail}")
        assertTrue(r.drop > 0.40, "하락 ${r.drop}")
        assertTrue(r.rebound in 0.10..0.25, "반등 ${r.rebound}")
        assertTrue(r.ind.macdOsc.last() > 0, "MACD 오실레이터 ${r.ind.macdOsc.last()}")
        assertTrue(r.ind.stochOsc.last() > 0, "스토캐스틱 오실레이터 ${r.ind.stochOsc.last()}")
        assertTrue(r.grade == LeeGrade.STRONG_BUY || r.grade == LeeGrade.BUY || r.grade == LeeGrade.WATCH, r.grade.name)
    }

    @Test
    fun stillFallingIsNotBuy() {
        // 반등 전 (오늘이 최저가)
        val bars = crashRebound(0)
        val r = assertNotNull(Rebound.evaluate(StockSeries(StockInfo("T"), bars)))
        assertTrue(!r.setupOk)
        assertTrue(!r.grade.isBuy)
    }

    @Test
    fun steadyUptrendIsNotBuy() {
        val d0 = LocalDate.of(2025, 1, 1)
        val bars = (0 until 300).map { i -> val c = 100 * Math.pow(1.002, i.toDouble()); Bar(d0.plusDays(i.toLong()), c, c * 1.01, c * 0.99, c, 1.0) }
        val r = assertNotNull(Rebound.evaluate(StockSeries(StockInfo("U"), bars)))
        assertEquals(LeeGrade.HOLD, r.grade)
    }

    @Test
    fun realLgElectronics() {
        // LG전자 실제 시세 (~2026-11-27): 10/07 고점 238,000 → 11/23 바닥 120,000 → 반등
        val rows = res("real_daily.csv").trim().lines().drop(1).map { it.split(',') }.filter { it[0] == "066570" }
        val bars = rows.map { Bar(LocalDate.parse(it[2]), it[3].toDouble(), it[4].toDouble(), it[5].toDouble(), it[6].toDouble(), 0.0) }
        val r = assertNotNull(Rebound.evaluate(StockSeries(StockInfo("066570", "LG전자", "KOSPI"), bars)))
        println("LEE|LG|${r.date}|${r.grade}|하락 ${r.drop}|반등 ${r.rebound}|" +
            (r.setup + r.signals).joinToString("|") { "${if (it.ok) "O" else "X"} ${it.label}: ${it.detail}" })
        assertEquals(238000.0, r.peak)
        assertEquals(LocalDate.of(2026, 11, 23), r.bars[r.troughIdx].date)
        assertTrue(r.setupOk, r.reason())
        assertTrue(r.ind.macdOsc[r.t] > 0 && r.ind.stochOsc[r.t] > 0)
    }

    @Test
    fun jsonRoundTrip() {
        val s = LeeScanSummary("KR", "2026-12-02T08:00:00Z", "2026-12-02", 10, 9, mapOf("setup" to 2),
            listOf(LeeCandidate("000270", "기아", "KOSPI", 98100.0, "BUY", 3, 0.443, 0.17, "2026-11-23")),
            listOf(StockInfo("000270", "기아", "KOSPI")))
        val back = LeeScanSummary.fromJson(s.toJson())
        assertEquals(s.candidates.single().copy(drop = 0.443, rebound = 0.17), back.candidates.single())
        assertEquals(s.symbols, back.symbols)
        assertEquals(2, back.counts["setup"])
    }

    /** 사용자 스크린샷 6종목 (CI 에서 NETWORK_TESTS=1): 스크린샷 날짜와 최신 기준 판정 출력 */
    @Test
    fun liveSamples() {
        assumeTrue(System.getenv("NETWORK_TESTS") == "1")
        val naver = NaverClient()
        val samples = listOf(
            "000270" to "2026-12-02", "066570" to "2026-12-02", "356680" to "2026-11-27",
            "036930" to "2026-12-01", "034020" to "2026-11-27", "006800" to "2026-11-26",
        )
        var hit = 0
        for ((t, d) in samples) {
            val s = naver.fetchDaily(t, 400)
            val at = s.bars.indexOfLast { !it.date.isAfter(LocalDate.parse(d)) }
            for ((tag, idx) in listOf("screenshot" to at, "latest" to s.bars.lastIndex)) {
                val r = Rebound.evaluate(s, t0 = idx) ?: continue
                if (tag == "screenshot" && r.setupOk) hit++
                println("LEE|SAMPLE|$tag|$t|${s.info.name}|${r.date}|${r.grade.label}|종가 ${r.close}|고점 ${r.peak}(${r.bars[r.peakIdx].date})|" +
                    "바닥 ${r.trough}(${r.bars[r.troughIdx].date})|" + (r.setup + r.signals).joinToString("|") { "${if (it.ok) "O" else "X"} ${it.label}: ${it.detail}" } +
                    "|stochOsc ${"%.2f".format(r.ind.stochOsc[r.t])}|macdOsc ${"%.1f".format(r.ind.macdOsc[r.t])}|cci ${"%.1f".format(r.ind.cci[r.t])}")
            }
        }
        // 코스피·코스닥 시총 상위 각 500: 등급별 개수 + 후보별 특징 (기준 보정용)
        val universe = listOf("KOSPI", "KOSDAQ").flatMap { naver.fetchTopByMarketCap(it, 500) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        val rs = universe.map { info -> pool.submit<com.stockrec.core.lee.LeeResult?> {
            runCatching { Rebound.evaluate(StockSeries(info, naver.fetchDaily(info.ticker, 400).bars)) }.getOrNull() } }.mapNotNull { it.get() }
        pool.shutdown()
        println("LEE|COUNT|분석 ${rs.size}/${universe.size}|" + rs.groupingBy { it.grade }.eachCount())
        fun streak(a: DoubleArray, t: Int): Int { var k = 0; while (t - k >= 0 && a[t - k] > 0) k++; return k }
        println("LEEDUMP|ticker|name|grade|drop|rebound|dTrough|dPeak|c_ma20|c_ma60|c_ma200|arrowAge|stoch|stochStreak|macdPct|macdStreak|cci|cciSig|fromPeak|ret5|ret1")
        for (r in rs.filter { it.setupOk }) {
            val t = r.t; val i = r.ind
            val arrow = (t downTo maxOf(1, t - 30)).firstOrNull { i.buyArrow[it] }?.let { t - it } ?: 99
            println(listOf("LEEDUMP", r.info.ticker, r.info.name, r.grade.name, "%.3f".format(r.drop), "%.3f".format(r.rebound), r.daysFromTrough, t - r.peakIdx,
                "%.3f".format(r.close / i.ma20[t]), "%.3f".format(r.close / i.ma60[t]), "%.3f".format(r.close / i.ma200[t]), arrow,
                "%.2f".format(i.stochOsc[t]), streak(i.stochOsc, t), "%.3f".format(i.macdOsc[t] / r.close * 100), streak(i.macdOsc, t),
                "%.1f".format(i.cci[t]), "%.1f".format(i.cciSignal[t]), "%.3f".format(r.fromPeak),
                "%.3f".format(r.close / i.close[t - 5] - 1), "%.3f".format(r.close / i.close[t - 1] - 1)).joinToString("|"))
        }
        // 스크린샷 종목의 같은 특징 (스크린샷 날짜 기준)
        for ((tk, d) in samples) {
            val s = naver.fetchDaily(tk, 400)
            val r = Rebound.evaluate(s, t0 = s.bars.indexOfLast { !it.date.isAfter(LocalDate.parse(d)) }) ?: continue
            val t = r.t; val i = r.ind
            val arrow = (t downTo maxOf(1, t - 30)).firstOrNull { i.buyArrow[it] }?.let { t - it } ?: 99
            println(listOf("LEESAMPLE", tk, s.info.name, r.grade.name, "%.3f".format(r.drop), "%.3f".format(r.rebound), r.daysFromTrough, t - r.peakIdx,
                "%.3f".format(r.close / i.ma20[t]), "%.3f".format(r.close / i.ma60[t]), "%.3f".format(r.close / i.ma200[t]), arrow,
                "%.2f".format(i.stochOsc[t]), streak(i.stochOsc, t), "%.3f".format(i.macdOsc[t] / r.close * 100), streak(i.macdOsc, t),
                "%.1f".format(i.cci[t]), "%.1f".format(i.cciSignal[t]), "%.3f".format(r.fromPeak),
                "%.3f".format(r.close / i.close[t - 5] - 1), "%.3f".format(r.close / i.close[t - 1] - 1)).joinToString("|"))
        }
        assertTrue(hit >= 4, "스크린샷 종목 중 조건 충족 $hit/6")
    }
}
