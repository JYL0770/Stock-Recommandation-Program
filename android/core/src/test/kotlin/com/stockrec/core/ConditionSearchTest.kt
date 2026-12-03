package com.stockrec.core

import com.stockrec.core.lee.ConditionSearch
import com.stockrec.core.lee.Rebound
import org.junit.Assume.assumeTrue
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 조건검색: A and B and C and D and (E or F) and G and H */
class ConditionSearchTest {
    private val d0 = LocalDate.of(2026, 10, 1)

    /** 10000원 근처 횡보 → 하락 (이격도 95 미만) → 마지막 날 반등 (이격도 95 상향돌파) */
    private fun bars(lastClose: Double, volume: Double = 6_000_000.0): List<Bar> {
        val closes = MutableList(30) { 10000.0 } + List(5) { 9000.0 - it * 100 } + listOf(lastClose)
        return closes.mapIndexed { i, c -> Bar(d0.plusDays(i.toLong()), c, c * 1.01, c * 0.99, c, volume) }
    }

    private fun investor(foreignDays: Int, organDays: Int, last: LocalDate) =
        (0 until 10).map { InvestorDay(last.minusDays(it.toLong()), if (it < foreignDays) 100 else -100, if (it < organDays) 5 else 0) }

    private fun ev(b: List<Bar>, inv: List<InvestorDay>?, p: ConditionSearch.Params = ConditionSearch.Params()) =
        ConditionSearch.evaluate(ConditionSearch.snap("X", "X", "KOSPI", b, b.lastIndex, inv), p)

    @Test
    fun allConditionsMet() {
        // 9176원: 이격도 95.00 에 정확히 안착 → A(≤95) 와 C(95 상향돌파) 동시 충족
        val b = bars(9176.0)
        val e = ev(b, investor(6, 0, b.last().date))
        assertEquals(95.0, e.snap.d0)
        assertTrue(e.snap.d1 < 95, "어제 ${e.snap.d1}")
        assertEquals(ConditionSearch.KEYS, e.checks.map { it.key })
        assertTrue(e.matched, e.checks.joinToString { "${it.key}=${it.ok} ${it.detail}" })
        assertEquals("A and B and C and D and (E or F) and G and H", e.params.formula())
        assertTrue(e.params.acConflict)
        // 외국인 대신 기관만 5일 이상 → E or F 로 충족
        assertTrue(ev(b, investor(2, 5, b.last().date)).matched)
    }

    @Test
    fun conditionAAndParams() {
        // 9300원: 이격도 96.2 로 강하게 돌파 → A 하나만 탈락
        val b = bars(9300.0)
        val e = ev(b, investor(6, 6, b.last().date))
        assertTrue(e.snap.d0 > 96, "${e.snap.d0}")
        assertFalse(e.matched); assertFalse(e.ok("A")); assertTrue(e.onlyAFailed)
        val p = ConditionSearch.Params()
        // A 해제 / A 상한 96.5 완화 → 포착
        assertTrue(ConditionSearch.evaluate(e.snap, p.toggle("A")).matched)
        val relaxed = (1..3).fold(p) { acc, _ -> acc.step("A", 1) }
        assertEquals(96.5, relaxed.aMax)
        assertTrue(ConditionSearch.evaluate(e.snap, relaxed).matched)
        assertFalse(relaxed.acConflict)
        // 설정 저장/복원
        assertEquals(relaxed, ConditionSearch.Params.decode(relaxed.encode()))
        assertEquals(p, ConditionSearch.Params.decode("깨진값"))
        // 범위 밖 조절은 무시
        assertEquals(10, (1..20).fold(p) { acc, _ -> acc.step("E", 1) }.eDays)
        // E·F 둘 다 끄면 수급 조건 없음
        val noFlow = p.toggle("A").toggle("E").toggle("F")
        assertEquals("B and C and D and G and H", noFlow.formula())
        assertTrue(ConditionSearch.evaluate(ev(b, null).snap, noFlow).matched)
        // Rebound 결과도 조건식 설정을 바꿔 다시 판정
        val r = Rebound.evaluate(StockSeries(StockInfo("Y", "Y", "KOSPI"), List(40) { b[0].copy(date = d0.minusDays(100L - it)) } + b),
            investor = investor(6, 6, b.last().date))!!
        assertFalse(r.condOk); assertTrue(r.withCond(p.toggle("A")).condOk)
    }

    @Test
    fun failures() {
        val inv = { b: List<Bar> -> investor(6, 6, b.last().date) }
        val noA = ConditionSearch.Params().toggle("A")
        // 수급 둘 다 4일 → (E or F) 불충족
        bars(9176.0).let { assertFalse(ev(it, investor(4, 4, it.last().date)).matched) }
        // 이격도 95 미달 (C 불충족)
        bars(8700.0).let { assertFalse(ev(it, inv(it), noA).matched) }
        // 거래량 100만주 미만 (H) — 거래대금도 500억 미만 (G)
        bars(9176.0, 900_000.0).let { b ->
            val e = ev(b, inv(b))
            assertFalse(e.ok("H")); assertFalse(e.ok("G")); assertFalse(e.matched)
        }
        // 거래대금 약 110억: G 하한을 10,000백만(100억)으로 낮추면 통과
        bars(9176.0, 1_200_000.0).let { b ->
            val e = ev(b, inv(b))
            assertTrue(e.ok("H")); assertFalse(e.ok("G"))
            var p = ConditionSearch.Params()
            repeat(4) { p = p.step("G", -1) }
            assertEquals(10_000.0, p.gMin)
            assertTrue(ConditionSearch.evaluate(e.snap, p).matched, e.snap.toString())
        }
        // 수급 데이터 없음
        bars(9176.0).let { assertFalse(ev(it, null).matched) }
        // 거래대금 1조 초과 (G 상한)
        bars(9176.0, 200_000_000.0).let { assertFalse(ev(it, inv(it)).ok("G")) }
    }

    @Test
    fun scanJsonKeepsCondRows() {
        val b = bars(9176.0)
        val snap = ConditionSearch.snap("006800", "미래에셋증권", "KOSPI", b, b.lastIndex, investor(6, 3, b.last().date))
        val js = com.stockrec.core.lee.LeeScanSummary("KR", "now", "2026-11-05", 1, 1, emptyMap(), emptyList(), condRows = listOf(snap)).toJson()
        val back = com.stockrec.core.lee.LeeScanSummary.fromJson(js).condRows.single()
        assertEquals(snap.foreign, back.foreign); assertEquals(snap.organ, back.organ); assertEquals(snap.d0, back.d0)
        assertEquals(snap.flowDates, back.flowDates); assertEquals(snap.volume, back.volume)
        assertTrue(ConditionSearch.evaluate(back).matched)
    }

    @Test
    fun parseNaverTrend() {
        val text = """[{"itemCode":"005930","bizdate":"20261202","foreignerPureBuyQuant":"+1,255,230","organPureBuyQuant":"+73,179"},
            {"itemCode":"005930","bizdate":"20261201","foreignerPureBuyQuant":"+3,068,233","organPureBuyQuant":"-206,008"}]"""
        val d = NaverParser.parseTrend(text)
        assertEquals(listOf(InvestorDay(LocalDate.of(2026, 12, 2), 1_255_230, 73_179), InvestorDay(LocalDate.of(2026, 12, 1), 3_068_233, -206_008)), d)
        assertTrue(NaverParser.parseTrend("<html>").isEmpty())
    }

    @Test
    fun usStocksHaveNoCondition() {
        val b = bars(9300.0)
        val r = Rebound.evaluate(StockSeries(StockInfo("X", "X", "NASDAQ"), List(40) { b[0].copy(date = d0.minusDays(100L - it)) } + b))!!
        assertTrue(r.cond.isEmpty()); assertFalse(r.condOk)
        val b2 = bars(9176.0)
        val k = Rebound.evaluate(StockSeries(StockInfo("Y", "Y", "KOSPI"), List(40) { b2[0].copy(date = d0.minusDays(100L - it)) } + b2), investor = investor(6, 6, b2.last().date))!!
        assertTrue(k.condOk, k.cond.joinToString { "${it.key}=${it.ok}" })
    }

    /** 실시세 (CI, NETWORK_TESTS=1): 코스피·코스닥 시총 상위 각 500 중 조건검색 충족 종목 */
    @Test
    fun liveConditionSearch() {
        assumeTrue(System.getenv("NETWORK_TESTS") == "1")
        val naver = NaverClient()
        val inv = naver.fetchInvestorTrend("005930", 10)
        println("LEE|TREND|005930|" + inv.joinToString { "${it.date}:${it.foreign}/${it.organ}" })
        assertTrue(inv.size >= 5)
        val universe = listOf("KOSPI", "KOSDAQ").flatMap { naver.fetchTopByMarketCap(it, 500) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        val rs = universe.map { info -> pool.submit<com.stockrec.core.lee.LeeResult?> {
            runCatching {
                val s = StockSeries(info, naver.fetchDaily(info.ticker, 300).bars)
                val i = if (ConditionSearch.watch(s.bars)) naver.fetchInvestorTrend(info.ticker, 10) else null
                Rebound.evaluate(s, investor = i)
            }.getOrNull()
        } }.mapNotNull { it.get() }
        pool.shutdown()
        val noA = rs.count { r -> r.condEval?.let { ConditionSearch.evaluate(it.snap, it.params.toggle("A")).matched } == true }
        println("LEE|CONDCOUNT|분석 ${rs.size}|A 제외 충족 $noA|A~H 전체 충족 ${rs.count { it.condOk }}|" +
            "C(95 상향돌파) ${rs.count { r -> r.cond.any { it.key == "C" && it.ok } }}")
        for (r in rs.filter { it.condOk }) println("LEE|CONDROW|${r.info.ticker}|${r.info.name}|${r.grade.label}|유사도 ${r.score.toInt()}|" +
            r.cond.joinToString("|") { "${it.key}:${it.detail}" })
    }
}
