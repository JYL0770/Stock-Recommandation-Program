package com.stockrec.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class VerdictTest {
    private fun ch(s: ChannelStatus?) = s?.let {
        Channel(StockInfo("X"), it, 0, 1.0, 1.0, 1.1, emptyList(), LocalDate.MIN, LocalDate.MIN, 0.2, 45.0, 1.0, 0.0,
            listOf(Bar(LocalDate.MIN, 1.0, 1.0, 1.0, 1.0, 0.0)), 0, 0, 0.0, 1.0, listOf(0.1), 0)
    }

    private fun verdict(sd: ChannelStatus?, sw: ChannelStatus?, id: ChannelStatus?, iw: ChannelStatus?) =
        BuyZoneResult(StockInfo("X"), 1.0, mapOf(
            Check.STOCK_DAILY to ch(sd), Check.STOCK_WEEKLY to ch(sw), Check.INDEX_DAILY to ch(id), Check.INDEX_WEEKLY to ch(iw),
        )).verdict

    @Test
    fun fiveLevels() {
        val IN = ChannelStatus.IN; val SELL = ChannelStatus.SELL; val TOUCH = ChannelStatus.INSIDE
        assertEquals(Verdict.STRONG_BUY, verdict(IN, IN, IN, IN))
        assertEquals(Verdict.WEAK_BUY, verdict(IN, IN, null, SELL))
        assertEquals(Verdict.STRONG_SELL, verdict(SELL, SELL, SELL, SELL))
        assertEquals(Verdict.WEAK_SELL, verdict(SELL, SELL, IN, null))
        assertEquals(Verdict.HOLD, verdict(SELL, IN, SELL, SELL))     // 종목 일봉만 매도권
        assertEquals(Verdict.HOLD, verdict(IN, TOUCH, IN, IN))        // 주봉 걸침
        assertEquals(Verdict.HOLD, verdict(null, null, null, null))
        // i차 매수권·매도권도 매수권·매도권으로 계산
        val TB = ChannelStatus.TIER_BUY; val TS = ChannelStatus.TIER_SELL
        assertEquals(Verdict.WEAK_BUY, verdict(TB, IN, null, null))
        assertEquals(Verdict.STRONG_SELL, verdict(TS, SELL, SELL, TS))
    }

    @Test
    fun angleFilter() {
        fun ch(angle: Double) = Channel(StockInfo("X"), ChannelStatus.IN, 0, 1.0, 1.0, 1.1, emptyList(), LocalDate.MIN, LocalDate.MIN,
            0.2, angle, 1.0, 0.0, listOf(Bar(LocalDate.MIN, 1.0, 1.0, 1.0, 1.0, 0.0)), 0, 0, 0.0, 1.0, listOf(0.1), 0)
        fun r(d: Double, w: Double, f: AngleFilter?) = BuyZoneResult(StockInfo("X"), 1.0,
            mapOf(Check.STOCK_DAILY to ch(d), Check.STOCK_WEEKLY to ch(w), Check.INDEX_DAILY to null, Check.INDEX_WEEKLY to null), f)
        assertEquals(Verdict.HOLD, r(5.0, 25.0, AngleFilter()).verdict)                       // 주봉 25도 → 제외
        assertEquals(Verdict.WEAK_BUY, r(5.0, 35.0, AngleFilter()).verdict)                   // 주봉 35도 → 통과
        assertEquals(Verdict.HOLD, r(5.0, 35.0, AngleFilter(mode = AngleMode.BOTH)).verdict) // 일봉 5도 → 제외
        assertEquals(Verdict.WEAK_BUY, r(5.0, 25.0, AngleFilter(20.0)).verdict)
        assertEquals(Verdict.WEAK_BUY, r(5.0, 25.0, null).verdict)                            // 서버 스캔: 조건 없음
        assertEquals(true, r(5.0, 25.0, AngleFilter()).angleRejected(Check.STOCK_WEEKLY))
    }
}
