package com.stockrec.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrendTest {
    private fun res(name: String) = javaClass.getResource("/parity/$name")!!.readText()

    @Test
    fun weeklyAggregation() {
        val days = listOf(  // 2025-11-24(월) ~ 11-28(금), 12-01(월)
            Bar(LocalDate.of(2025, 11, 24), 10.0, 12.0, 9.0, 11.0, 100.0),
            Bar(LocalDate.of(2025, 11, 26), 11.0, 15.0, 10.0, 14.0, 200.0),
            Bar(LocalDate.of(2025, 11, 28), 14.0, 14.5, 8.0, 13.0, 300.0),
            Bar(LocalDate.of(2025, 12, 1), 13.0, 13.0, 12.0, 12.5, 50.0),
        )
        val w = TrendChannel.weekly(days.shuffled())
        assertEquals(2, w.size)
        assertEquals(Bar(LocalDate.of(2025, 11, 28), 10.0, 15.0, 8.0, 13.0, 600.0, Double.NaN).toString(), w[0].toString())
        assertEquals(LocalDate.of(2025, 12, 1), w[1].date)
    }

    /** Python tests/test_recommender.py::_weekly_channel 과 같은 합성 주봉 */
    private fun weeklyChannel(end: ((Int, Double) -> Pair<Double, Double>?)? = null, n: Int = 130): List<Bar> =
        (0 until n).map { t ->
            var c: Double; var lo: Double; var hi: Double
            if (t < 20) {
                c = if (t >= 10) 125.0 - abs(t - 15) * 2 else 118.0
                lo = c - 3; hi = if (t == 15) 135.0 else c + 2
                if (t == 19) lo = 104.0
            } else {
                val line = 100.0 + 2 * (t - 20)
                val wave = 12 * (1 - abs((t % 10) - 5) / 5.0)
                c = line + 2 + wave
                lo = if (t % 10 == 0) line else c - 2
                hi = c + 3
            }
            if (end != null && t >= 20) end(t, 100.0 + 2 * (t - 20))?.let { (cc, ll) -> c = cc; lo = ll; hi = maxOf(cc, ll) + 3 }
            Bar(LocalDate.of(2023, 1, 6).plusWeeks(t.toLong()), c, hi, lo, c, 1.0)
        }

    @Test
    fun pullbackStaysInsideIsNotBuy() {
        val ch = assertNotNull(TrendChannel.fit(StockInfo("X"), weeklyChannel({ t, line -> if (t >= 122) (line + 3) to (line + 1) else null })))
        assertEquals(ChannelStatus.INSIDE, ch.status)                            // 넘기 시작한 게 아님
        assertEquals(LocalDate.of(2023, 1, 6).plusWeeks(20), ch.startDate)      // 과거 최저가
        assertTrue(abs(ch.slope - 2.0) < 1e-9)
        assertTrue(abs(ch.upper - ch.support - 45) < 1e-9)                       // 직전 최고가(135)를 지나는 평행선
        assertTrue(ch.extras.isEmpty())
    }

    @Test
    fun crossUpIsBuy() {
        val ch = assertNotNull(TrendChannel.fit(StockInfo("X"), weeklyChannel({ t, line ->
            when { t == 127 || t == 128 -> (line - 3) to (line - 5); t == 129 -> (line + 2) to (line - 4); t >= 122 -> (line + 3) to (line + 1); else -> null } })))
        assertEquals(ChannelStatus.IN, ch.status)
        assertEquals("매수권", ch.label)
        // 4주 전 이탈은 '넘기 시작' 아님
        val old = assertNotNull(TrendChannel.fit(StockInfo("X"), weeklyChannel({ t, line ->
            when { t == 125 -> (line - 3) to (line - 5); t >= 122 -> (line + 3) to (line + 1); else -> null } })))
        assertEquals(ChannelStatus.INSIDE, old.status)
    }

    @Test
    fun breakWithoutReboundKeepsLine() {
        val ch = assertNotNull(TrendChannel.fit(StockInfo("X"), weeklyChannel({ t, line ->
            if (t >= 125) (line - 10 - (t - 125) * 3) to (line - 12 - (t - 125) * 3) else null })))
        assertEquals(ChannelStatus.SELL, ch.status)
        assertTrue(abs(ch.slope - 2.0) < 1e-9)                                   // 반등 전 → 선 유지
    }

    @Test
    fun noChannelForDowntrend() {
        val weeks = (0 until 120).map { t ->
            val c = 500.0 - 2 * t + 10 * kotlin.math.sin(t / 3.0)
            Bar(LocalDate.of(2023, 1, 6).plusWeeks(t.toLong()), c, c + 3, c - 3, c, 1.0)
        }
        assertNull(TrendChannel.fit(StockInfo("Y"), weeks))
    }

    private fun checkChannel(what: String, ch: Channel?, e: kotlinx.serialization.json.JsonElement) {
        if (e is JsonNull) { assertNull(ch, what); return }
        val o = e.jsonObject
        assertNotNull(ch, what)
        assertEquals(o.getValue("status").jsonPrimitive.content, ch.label, what)
        assertEquals(o.getValue("tier").jsonPrimitive.int, ch.tier, what)
        val ex = o.getValue("extras").jsonArray.map { it.jsonPrimitive.double }
        assertEquals(ex.size, ch.extras.size, "$what 추가선 수")
        ex.zip(ch.extras).forEach { (e, k) -> assertTrue(abs(e - k) <= 1e-8 * maxOf(1.0, abs(e)), "$what 추가선 $e vs $k") }
        assertEquals(o.getValue("start_date").jsonPrimitive.content, ch.startDate.toString(), what)
        assertEquals(o.getValue("pivot2_date").jsonPrimitive.content, ch.pivot2Date.toString(), what)
        for ((k, v) in listOf("support" to ch.support, "upper" to ch.upper, "trend_per_year" to ch.trendPerYear, "angle" to ch.angle,
                "from_recent_high" to ch.fromRecentHigh)) {
            val ev = o.getValue(k).jsonPrimitive.double
            assertTrue(abs(v - ev) <= 1e-8 * maxOf(1.0, abs(ev)), "$what $k kotlin=$v python=$ev")
        }
    }

    @Test
    fun matchesPython() {
        val rows = res("trend_daily.csv").trim().lines().drop(1).map { it.split(',') }
        val markets = res("trend_meta.csv").trim().lines().drop(1).map { it.split(',') }.associate { it[0] to it[1] }
        val series = rows.groupBy { it[0] }.map { (t, r) ->
            StockSeries(StockInfo(t, t, markets.getValue(t)),
                r.map { Bar(LocalDate.parse(it[1]), it[2].toDouble(), it[3].toDouble(), it[4].toDouble(), it[5].toDouble(), it[6].toDouble()) })
        }
        val exp = Json.parseToJsonElement(res("expected_trend.json")).jsonObject

        val idx = listOf("KOSPI", "KOSDAQ").associateWith { m ->
            BuyZone.index(m, BuyZone.makeIndex(m, series.filter { it.info.market == m }))
        }
        for ((m, st) in idx) {
            val e = exp.getValue("index").jsonObject.getValue(m).jsonObject
            assertEquals(e.getValue("n").jsonPrimitive.int, st.series.bars.size)
            val lc = e.getValue("last_close").jsonPrimitive.double
            assertTrue(abs(st.series.bars.last().close - lc) < 1e-8 * lc, "$m 지수 종가")
            checkChannel("$m 지수 일봉", st.daily, e.getValue("daily"))
            checkChannel("$m 지수 주봉", st.weekly, e.getValue("weekly"))
        }

        val stocks = exp.getValue("stocks").jsonObject
        assertEquals(stocks.keys, series.map { it.info.ticker }.toSet())
        var daily = 0; var weekly = 0
        for (s in series) {
            val e = stocks.getValue(s.info.ticker).jsonObject
            val r = BuyZone.evaluate(s, idx.getValue(BuyZone.indexFor(s.info.market)))
            checkChannel("${s.info.ticker} 주봉", r.channels[Check.STOCK_WEEKLY], e.getValue("weekly"))
            checkChannel("${s.info.ticker} 일봉", r.channels[Check.STOCK_DAILY], e.getValue("daily"))
            assertEquals(e.getValue("n_ok").jsonPrimitive.int, r.nOk, s.info.ticker)
            assertEquals(e.getValue("buy").jsonPrimitive.content.toBoolean(), r.buy, s.info.ticker)
            assertEquals(e.getValue("verdict").jsonPrimitive.content, r.verdict.label, s.info.ticker)
            if (r.channels[Check.STOCK_DAILY] != null) daily++
            if (r.channels[Check.STOCK_WEEKLY] != null) weekly++
        }
        assertTrue(daily >= 5 && weekly >= 5, "일봉 $daily 주봉 $weekly")

        // 실제 시세 (2026-11-27): 차수 판정 포함
        val real = res("real_daily.csv").trim().lines().drop(1).map { it.split(',') }.groupBy { it[0] }
        val expReal = exp.getValue("real").jsonObject
        for ((t, r) in real) {
            val bars = r.map { Bar(LocalDate.parse(it[2]), it[3].toDouble(), it[4].toDouble(), it[5].toDouble(), it[6].toDouble(), 0.0) }
            val e = expReal.getValue(t).jsonObject
            checkChannel("$t 실제 일봉", TrendChannel.daily(StockInfo(t), bars), e.getValue("daily"))
            checkChannel("$t 실제 주봉", TrendChannel.weeklyChannel(StockInfo(t), bars), e.getValue("weekly"))
        }
        assertEquals("2차 매수권", TrendChannel.daily(StockInfo("340570"),
            real.getValue("340570").map { Bar(LocalDate.parse(it[2]), it[3].toDouble(), it[4].toDouble(), it[5].toDouble(), it[6].toDouble(), 0.0) })?.label)
        assertEquals("5차 매도권", TrendChannel.weeklyChannel(StockInfo("012450"),
            real.getValue("012450").map { Bar(LocalDate.parse(it[2]), it[3].toDouble(), it[4].toDouble(), it[5].toDouble(), it[6].toDouble(), 0.0) })?.label)
    }

    /** 실제 시장 스캔 (CI 에서 NETWORK_TESTS=1). 결과를 TREND| 로 출력 */
    @Test
    fun liveScan() {
        assumeTrue(System.getenv("NETWORK_TESTS") == "1")
        val client = NaverClient()
        val universe = listOf("KOSPI", "KOSDAQ").flatMap { m -> client.fetchTopByMarketCap(m, 300) }
            .ifEmpty { Universe.DEFAULT }
        val pool = Executors.newFixedThreadPool(8)
        val futures = universe.map { info ->
            pool.submit<StockSeries?> {
                runCatching { client.fetchDaily(info.ticker, 800) }.getOrNull()
                    ?.let { StockSeries(info.copy(name = it.info.name.takeIf { n -> n != info.ticker } ?: info.name), it.bars) }
            }
        }
        val series = futures.mapNotNull { it.get() }
        pool.shutdown(); pool.awaitTermination(1, TimeUnit.MINUTES)
        println("TREND|INFO|종목 ${universe.size}개 중 수신 ${series.size}개, 기준일 ${series.maxOf { it.bars.last().date }}")

        val idx = listOf("KOSPI", "KOSDAQ").associateWith { m -> BuyZone.index(m, client.fetchDaily(m, 800)) }
        for ((m, st) in idx) for ((lab, c) in listOf("일봉" to st.daily, "주봉" to st.weekly)) {
            println("TREND|INDEX|$m|$lab|" + (c?.let { "${it.label}|종가=${it.close}|지지=${"%.2f".format(it.support)}|평행선=${"%.2f".format(it.upper)}|추가선=${it.extras.size}" } ?: "추세선 없음"))
        }
        val results = BuyZone.sort(series.map { BuyZone.evaluate(it, idx.getValue(BuyZone.indexFor(it.info.market))) })
        println("TREND|INFO|매수권(4/4) ${results.count { it.buy }}개, 종목 일봉+주봉 충족 ${results.count { it.stockOk }}개, " +
            "종목 일봉 ${results.count { it.ok(Check.STOCK_DAILY) }}개, 종목 주봉 ${results.count { it.ok(Check.STOCK_WEEKLY) }}개")
        for (r in results.filter { it.stockOk || it.buy }) {
            val d = r.channels[Check.STOCK_DAILY]!!; val w = r.channels[Check.STOCK_WEEKLY]!!
            println(listOf("TREND", "ROW", if (r.buy) "매수권" else "지수미충족", r.info.ticker, r.info.name, r.info.market,
                r.close.toLong(), d.support.toLong(), d.upper.toLong(), w.support.toLong(), w.upper.toLong(), r.nOk).joinToString("|"))
        }
        assertTrue(series.size > 100)
    }

    private fun fmtN(x: Double) = if (x == Math.floor(x)) x.toLong().toString() else "%.2f".format(x)
}
