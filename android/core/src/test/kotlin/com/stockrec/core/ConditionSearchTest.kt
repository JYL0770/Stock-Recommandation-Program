package com.stockrec.core

import com.stockrec.core.lee.ConditionSearch
import com.stockrec.core.lee.Rebound
import org.junit.Assume.assumeTrue
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 조건검색: B and C and D and (E or F) and G and H */
class ConditionSearchTest {
    private val d0 = LocalDate.of(2026, 10, 1)

    /** 10000원 근처 횡보 → 하락 (이격도 95 미만) → 마지막 날 반등 (이격도 95 상향돌파) */
    private fun bars(lastClose: Double, volume: Double = 6_000_000.0): List<Bar> {
        val closes = MutableList(30) { 10000.0 } + List(5) { 9000.0 - it * 100 } + listOf(lastClose)
        return closes.mapIndexed { i, c -> Bar(d0.plusDays(i.toLong()), c, c * 1.01, c * 0.99, c, volume) }
    }

    private fun investor(foreignDays: Int, organDays: Int, last: LocalDate) =
        (0 until 10).map { InvestorDay(last.minusDays(it.toLong()), if (it < foreignDays) 100 else -100, if (it < organDays) 5 else 0) }

    @Test
    fun allConditionsMet() {
        val b = bars(9300.0)
        val t = b.lastIndex
        val d1 = ConditionSearch.disparity(b, t - 1); val d0 = ConditionSearch.disparity(b, t)
        assertTrue(d1 < 95 && d0 >= 95, "이격도 $d1 → $d0")
        val c = ConditionSearch.checks(b, t, investor(6, 0, b.last().date))
        assertEquals(listOf("B", "C", "D", "E", "F", "G", "H"), c.map { it.key })
        assertTrue(ConditionSearch.ok(c), c.joinToString { "${it.key}=${it.ok} ${it.detail}" })
        // 외국인 대신 기관만 5일 이상 → E or F 로 충족
        assertTrue(ConditionSearch.ok(ConditionSearch.checks(b, t, investor(2, 5, b.last().date))))
    }

    @Test
    fun failures() {
        val inv = { b: List<Bar> -> investor(6, 6, b.last().date) }
        // 수급 둘 다 4일 → (E or F) 불충족
        bars(9300.0).let { assertFalse(ConditionSearch.ok(ConditionSearch.checks(it, it.lastIndex, investor(4, 4, it.last().date)))) }
        // 이격도 95 미달 (C 불충족)
        bars(8700.0).let { assertFalse(ConditionSearch.ok(ConditionSearch.checks(it, it.lastIndex, inv(it)))) }
        // 거래량 100만주 미만 (H) — 거래대금도 500억 미만 (G)
        bars(9300.0, 900_000.0).let { b ->
            val c = ConditionSearch.checks(b, b.lastIndex, inv(b))
            assertFalse(c.first { it.key == "H" }.ok); assertFalse(c.first { it.key == "G" }.ok); assertFalse(ConditionSearch.ok(c))
        }
        // 수급 데이터 없음
        bars(9300.0).let { assertFalse(ConditionSearch.ok(ConditionSearch.checks(it, it.lastIndex, null))) }
        // 거래대금 1조 초과 (G 상한)
        bars(9300.0, 200_000_000.0).let { assertFalse(ConditionSearch.checks(it, it.lastIndex, inv(it)).first { c -> c.key == "G" }.ok) }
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
        val k = Rebound.evaluate(StockSeries(StockInfo("Y", "Y", "KOSPI"), List(40) { b[0].copy(date = d0.minusDays(100L - it)) } + b), investor = investor(6, 6, b.last().date))!!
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
                val i = if (ConditionSearch.pricePass(s.bars)) naver.fetchInvestorTrend(info.ticker, 10) else null
                Rebound.evaluate(s, investor = i)
            }.getOrNull()
        } }.mapNotNull { it.get() }
        pool.shutdown()
        val price = rs.count { r -> r.cond.filter { it.key in setOf("B", "C", "D", "G", "H") }.all { it.ok } }
        println("LEE|CONDCOUNT|분석 ${rs.size}|가격조건(B·C·D·G·H) $price|전체 충족 ${rs.count { it.condOk }}|" +
            "C(95 상향돌파) ${rs.count { r -> r.cond.any { it.key == "C" && it.ok } }}")
        for (r in rs.filter { it.condOk }) println("LEE|CONDROW|${r.info.ticker}|${r.info.name}|${r.grade.label}|유사도 ${r.score.toInt()}|" +
            r.cond.joinToString("|") { "${it.key}:${it.detail}" })
    }
}
