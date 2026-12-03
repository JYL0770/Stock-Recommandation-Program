package com.stockrec.core.lee

import com.stockrec.core.Bar
import com.stockrec.core.InvestorDay
import java.text.DecimalFormat

/**
 * 조건검색 (사용자 제공 조건식): B and C and D and (E or F) and G and H — 국내 일봉 기준
 *  B: [일] 0봉전 이격도(20) 1봉 연속상승          → 오늘 이격도 > 어제 이격도
 *  C: [일] 0봉전 이격도(20) 95 상향돌파            → 어제 이격도 < 95 ≤ 오늘 이격도
 *  D: 주가범위: 0일전 종가 1,000 이상 99,999,999 이하
 *  E: 0봉전 10일 중 5일 외국인 순매수 발생 (최소 1주)
 *  F: 0봉전 10일 중 5일 기관 순매수 발생 (최소 1주)
 *  G: [일] 거래대금(백만원) 50,000 이상 1,000,000 이하 (500억 ~ 1조원)
 *  H: [일] 거래량 1,000,000 이상 999,999,999 이하
 * 이격도(20) = 종가 / 20일 이동평균 × 100
 */
object ConditionSearch {
    const val FORMULA = "B and C and D and (E or F) and G and H"
    private val n0 = DecimalFormat("#,##0")
    private val n1 = DecimalFormat("#,##0.0")

    /** 이격도(20) */
    fun disparity(bars: List<Bar>, t: Int): Double {
        if (t < 19) return Double.NaN
        var s = 0.0
        for (i in t - 19..t) s += bars[i].close
        return bars[t].close / (s / 20) * 100
    }

    /** 거래대금(백만원): 네이버 일봉에 거래대금이 없으면 종가 × 거래량 으로 근사 */
    fun amountMillion(b: Bar) = if (!b.amount.isNaN() && b.amount > 0) b.amount else b.close * b.volume / 1e6

    /** 가격 조건 B·C·D·G·H (수급 데이터 없이 판정 가능 — 스캔에서 먼저 거름) */
    fun priceChecks(bars: List<Bar>, t: Int): List<LeeCheck> {
        val d0 = disparity(bars, t)
        val d1 = if (t >= 1) disparity(bars, t - 1) else Double.NaN
        val b = bars[t]
        val amt = amountMillion(b)
        return listOf(
            LeeCheck("B", "B. 이격도(20) 상승", d0 > d1, "어제 ${n1.format(d1)} → 오늘 ${n1.format(d0)}"),
            LeeCheck("C", "C. 이격도(20) 95 상향돌파", d1 < 95 && d0 >= 95, "어제 ${n1.format(d1)} → 오늘 ${n1.format(d0)}"),
            LeeCheck("D", "D. 종가 1,000원 이상", b.close in 1000.0..99_999_999.0, "종가 ${n0.format(b.close)}원"),
            LeeCheck("G", "G. 거래대금 500억~1조원", amt in 50_000.0..1_000_000.0, "거래대금 약 ${n0.format(amt / 100)}억원"),
            LeeCheck("H", "H. 거래량 100만주 이상", b.volume in 1_000_000.0..999_999_999.0, "거래량 ${n0.format(b.volume)}주"),
        )
    }

    /** 수급 조건 E·F: 판정일 이전 최근 10일 중 순매수(1주 이상)인 날이 5일 이상 */
    fun flowChecks(bars: List<Bar>, t: Int, investor: List<InvestorDay>?): List<LeeCheck> {
        if (investor == null || investor.isEmpty()) {
            return listOf(
                LeeCheck("E", "E. 외국인 10일 중 5일 순매수", false, "수급 데이터 없음"),
                LeeCheck("F", "F. 기관 10일 중 5일 순매수", false, "수급 데이터 없음"),
            )
        }
        val last10 = investor.filter { !it.date.isAfter(bars[t].date) }.sortedByDescending { it.date }.take(10)
        val fDays = last10.count { it.foreign >= 1 }
        val oDays = last10.count { it.organ >= 1 }
        return listOf(
            LeeCheck("E", "E. 외국인 10일 중 5일 순매수", last10.size >= 5 && fDays >= 5, "최근 ${last10.size}일 중 ${fDays}일 순매수"),
            LeeCheck("F", "F. 기관 10일 중 5일 순매수", last10.size >= 5 && oDays >= 5, "최근 ${last10.size}일 중 ${oDays}일 순매수"),
        )
    }

    /** 순서대로 B, C, D, E, F, G, H */
    fun checks(bars: List<Bar>, t: Int, investor: List<InvestorDay>?): List<LeeCheck> {
        val p = priceChecks(bars, t).associateBy { it.key }
        val f = flowChecks(bars, t, investor).associateBy { it.key }
        return listOf("B", "C", "D", "E", "F", "G", "H").map { (p[it] ?: f[it])!! }
    }

    /** B and C and D and (E or F) and G and H */
    fun ok(checks: List<LeeCheck>): Boolean {
        val m = checks.associate { it.key to it.ok }
        if (m.isEmpty()) return false
        return m["B"] == true && m["C"] == true && m["D"] == true && (m["E"] == true || m["F"] == true) && m["G"] == true && m["H"] == true
    }

    /** 수급 데이터를 받아볼 가치가 있는지 (B·C·D·G·H 모두 충족) */
    fun pricePass(bars: List<Bar>, t: Int = bars.lastIndex) = t >= 20 && priceChecks(bars, t).all { it.ok }
}
