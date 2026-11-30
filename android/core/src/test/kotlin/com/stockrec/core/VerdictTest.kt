package com.stockrec.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class VerdictTest {
    private fun ch(s: ChannelStatus?) = s?.let {
        Channel(StockInfo("X"), it, 1.0, 1.0, 1.1, 0.0, 3, LocalDate.MIN, LocalDate.MIN, 0.2, 1.0, 0.0,
            listOf(Bar(LocalDate.MIN, 1.0, 1.0, 1.0, 1.0, 0.0)), 0, 0.0, 1.0, 0.1, emptyList())
    }

    private fun verdict(sd: ChannelStatus?, sw: ChannelStatus?, id: ChannelStatus?, iw: ChannelStatus?) =
        BuyZoneResult(StockInfo("X"), 1.0, mapOf(
            Check.STOCK_DAILY to ch(sd), Check.STOCK_WEEKLY to ch(sw), Check.INDEX_DAILY to ch(id), Check.INDEX_WEEKLY to ch(iw),
        )).verdict

    @Test
    fun fiveLevels() {
        val IN = ChannelStatus.IN; val SELL = ChannelStatus.SELL; val TOUCH = ChannelStatus.TOUCH
        assertEquals(Verdict.STRONG_BUY, verdict(IN, IN, IN, IN))
        assertEquals(Verdict.WEAK_BUY, verdict(IN, IN, null, SELL))
        assertEquals(Verdict.STRONG_SELL, verdict(SELL, SELL, SELL, SELL))
        assertEquals(Verdict.WEAK_SELL, verdict(SELL, SELL, IN, null))
        assertEquals(Verdict.HOLD, verdict(SELL, IN, SELL, SELL))     // 종목 일봉만 매도권
        assertEquals(Verdict.HOLD, verdict(IN, TOUCH, IN, IN))        // 주봉 걸침
        assertEquals(Verdict.HOLD, verdict(null, null, null, null))
    }
}
