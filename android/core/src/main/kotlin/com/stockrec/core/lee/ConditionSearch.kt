package com.stockrec.core.lee

import com.stockrec.core.Bar
import com.stockrec.core.InvestorDay
import java.text.DecimalFormat
import kotlin.math.roundToLong

/**
 * 조건검색식 A~H (사용자 제공) — 국내 일봉 기준
 *  A: [일] 0봉전 이격도(20) 0 이상 95 이하            (상한 조절 가능)
 *  B: [일] 0봉전 이격도(20) 1봉 연속상승              → 오늘 이격도 > 어제 이격도
 *  C: [일] 0봉전 이격도(20) 95 상향돌파                → 어제 < 95 ≤ 오늘 (기준 조절 가능)
 *  D: 주가범위: 0일전 종가 1,000 이상 99,999,999 이하
 *  E: 0봉전 10일 중 5일 외국인 순매수 발생 (최소 1주)  (일수 조절 가능, OR 그룹)
 *  F: 0봉전 10일 중 5일 기관 순매수 발생 (최소 1주)    (일수 조절 가능, OR 그룹)
 *  G: [일] 거래대금(백만원) 50,000 이상 1,000,000 이하 (하한 조절 가능)
 *  H: [일] 거래량 1,000,000 이상 999,999,999 이하      (하한 조절 가능)
 * 결합식: A and B and C and D and (E or F) and G and H — 각 조건은 켜고 끌 수 있음 (꺼진 조건은 통과로 간주)
 * 이격도(20) = 종가 / 20일 이동평균 × 100 (소수 둘째 자리 반올림, HTS 표시값 기준)
 */
object ConditionSearch {
    val KEYS = listOf("A", "B", "C", "D", "E", "F", "G", "H")
    const val G_MAX = 1_000_000.0
    const val H_MAX = 999_999_999.0
    private val n0 = DecimalFormat("#,##0")
    private val n2 = DecimalFormat("0.00")

    /** 조절 가능한 조건식 설정 (기본값 = 사용자 원본 조건식) */
    data class Params(
        val enabled: Set<String> = KEYS.toSet(),
        val aMax: Double = 95.0,
        val cCross: Double = 95.0,
        val eDays: Int = 5,
        val fDays: Int = 5,
        val gMin: Double = 50_000.0,
        val hMin: Double = 1_000_000.0,
    ) {
        fun on(k: String) = k in enabled

        /** 현재 켜진 조건으로 만든 결합식 (예: A and B and C and D and (E or F) and G and H) */
        fun formula(): String {
            val t = mutableListOf<String>()
            listOf("A", "B", "C", "D").filter(::on).forEach { t += it }
            when {
                on("E") && on("F") -> t += "(E or F)"
                on("E") -> t += "E"
                on("F") -> t += "F"
            }
            listOf("G", "H").filter(::on).forEach { t += it }
            return t.joinToString(" and ").ifEmpty { "(조건 없음)" }
        }

        /** A 상한 ≤ C 돌파 기준이면 '정확히 기준값에 안착한' 종목만 남는 함정 */
        val acConflict get() = on("A") && on("C") && aMax <= cCross

        fun encode() = listOf(KEYS.filter(::on).joinToString(""), aMax, cCross, eDays, fDays, gMin, hMin).joinToString(";")

        companion object {
            val STEP = mapOf("A" to 0.5, "C" to 0.5, "E" to 1.0, "F" to 1.0, "G" to 10_000.0, "H" to 200_000.0)
            val RANGE = mapOf("A" to 90.0..105.0, "C" to 90.0..100.0, "E" to 1.0..10.0, "F" to 1.0..10.0,
                "G" to 10_000.0..500_000.0, "H" to 200_000.0..5_000_000.0)

            fun decode(s: String?): Params {
                val p = s?.split(';', ':') ?: return Params()
                if (p.size < 7) return Params()
                val d = Params()
                return runCatching {
                    Params(p[0].map { it.toString() }.filter { it in KEYS }.toSet(), p[1].toDouble(), p[2].toDouble(),
                        p[3].toInt(), p[4].toInt(), p[5].toDouble(), p[6].toDouble())
                }.getOrDefault(d)
            }
        }

        fun value(k: String): Double = when (k) {
            "A" -> aMax; "C" -> cCross; "E" -> eDays.toDouble(); "F" -> fDays.toDouble(); "G" -> gMin; "H" -> hMin; else -> Double.NaN
        }

        /** 조절 버튼(±) 한 번 */
        fun step(k: String, dir: Int): Params {
            val st = STEP[k] ?: return this
            val r = RANGE[k] ?: return this
            val nv = Math.round((value(k) + st * dir) * 10) / 10.0
            if (nv < r.start || nv > r.endInclusive) return this
            return when (k) {
                "A" -> copy(aMax = nv); "C" -> copy(cCross = nv); "E" -> copy(eDays = nv.toInt()); "F" -> copy(fDays = nv.toInt())
                "G" -> copy(gMin = nv); "H" -> copy(hMin = nv); else -> this
            }
        }

        fun toggle(k: String) = copy(enabled = if (on(k)) enabled - k else enabled + k)
    }

    /**
     * 조건검색에 필요한 한 종목의 당일 값 (서버 스캔 결과에 그대로 실림).
     * foreign / organ: 최근 10영업일 순매수 여부 (오래된 날 → 최근 순, 길이 = 받은 일수), null 이면 수급 데이터 없음
     */
    data class Snap(
        val ticker: String, val name: String, val market: String,
        val date: String, val close: Double, val prevClose: Double,
        val d1: Double, val d0: Double, val amount: Double, val volume: Double,
        val foreign: List<Boolean>?, val organ: List<Boolean>?, val flowDates: List<String> = emptyList(),
    ) {
        val change get() = close - prevClose
        val changeRate get() = if (prevClose > 0) close / prevClose - 1 else Double.NaN
        val foreignDays get() = foreign?.count { it } ?: 0
        val organDays get() = organ?.count { it } ?: 0
    }

    /** 한 종목 판정 결과 */
    data class Eval(val snap: Snap, val params: Params, val checks: List<LeeCheck>, val matched: Boolean) {
        fun ok(k: String) = checks.firstOrNull { it.key == k }?.ok == true
        /** 켜진 조건 중 통과 개수 */
        val nPass get() = checks.count { params.on(it.key) && it.ok }
        val nOn get() = checks.count { params.on(it.key) }
        /** A 하나 때문에만 탈락 (95를 넘어 강하게 돌파) */
        val onlyAFailed get() = !matched && params.on("A") && !ok("A") && run {
            val m = checks.associate { it.key to (it.ok || !params.on(it.key)) }
            m["B"]!! && m["C"]!! && m["D"]!! && supply(params, ok("E"), ok("F")) && m["G"]!! && m["H"]!!
        }
    }

    /** 이격도(20) */
    fun disparity(bars: List<Bar>, t: Int): Double {
        if (t < 19) return Double.NaN
        var s = 0.0
        for (i in t - 19..t) s += bars[i].close
        return bars[t].close / (s / 20) * 100
    }

    /** 이격도(20) 전체 시계열 (차트용) */
    fun disparitySeries(bars: List<Bar>) = DoubleArray(bars.size) { disparity(bars, it) }

    /** HTS 표시값처럼 소수 둘째 자리 반올림 */
    fun r2(x: Double) = if (x.isNaN()) x else (x * 100).roundToLong() / 100.0

    /** 거래대금(백만원): 일봉에 거래대금이 없으면 종가 × 거래량 으로 근사 */
    fun amountMillion(b: Bar) = if (!b.amount.isNaN() && b.amount > 0) b.amount else b.close * b.volume / 1e6

    /** 일봉 + 수급 → 판정 입력값 */
    fun snap(ticker: String, name: String, market: String, bars: List<Bar>, t: Int, investor: List<InvestorDay>?): Snap {
        val b = bars[t]
        val last10 = investor?.takeIf { it.isNotEmpty() }
            ?.filter { !it.date.isAfter(b.date) }?.sortedByDescending { it.date }?.take(10)?.reversed()
        return Snap(
            ticker, name, market, b.date.toString(), b.close, if (t >= 1) bars[t - 1].close else Double.NaN,
            r2(if (t >= 1) disparity(bars, t - 1) else Double.NaN), r2(disparity(bars, t)), amountMillion(b), b.volume,
            last10?.map { it.foreign >= 1 }, last10?.map { it.organ >= 1 }, last10?.map { it.date.toString() } ?: emptyList(),
        )
    }

    private fun supply(p: Params, e: Boolean, f: Boolean) = when {
        p.on("E") && p.on("F") -> e || f
        p.on("E") -> e
        p.on("F") -> f
        else -> true
    }

    fun evaluate(s: Snap, p: Params = Params()): Eval {
        val a = fmtD(s.d0)
        val hasFlow = s.foreign != null
        val checks = listOf(
            LeeCheck("A", "A. 이격도(20) 0 이상 ${fmtP(p.aMax)} 이하", s.d0 >= 0 && s.d0 <= p.aMax, "오늘 이격도 $a"),
            LeeCheck("B", "B. 이격도(20) 1봉 연속상승", s.d0 > s.d1, "어제 ${fmtD(s.d1)} → 오늘 $a"),
            LeeCheck("C", "C. 이격도(20) ${fmtP(p.cCross)} 상향돌파", s.d1 < p.cCross && s.d0 >= p.cCross, "어제 ${fmtD(s.d1)} → 오늘 $a"),
            LeeCheck("D", "D. 종가 1,000 ~ 99,999,999원", s.close in 1000.0..99_999_999.0, "종가 ${n0.format(s.close)}원"),
            LeeCheck("E", "E. 외국인 10일 중 ${p.eDays}일 순매수", hasFlow && s.foreignDays >= p.eDays,
                if (hasFlow) "최근 ${s.foreign!!.size}일 중 ${s.foreignDays}일 순매수" else "수급 데이터 없음"),
            LeeCheck("F", "F. 기관 10일 중 ${p.fDays}일 순매수", hasFlow && s.organDays >= p.fDays,
                if (hasFlow) "최근 ${s.organ!!.size}일 중 ${s.organDays}일 순매수" else "수급 데이터 없음"),
            LeeCheck("G", "G. 거래대금 ${n0.format(p.gMin)} ~ 1,000,000백만", s.amount >= p.gMin && s.amount <= G_MAX,
                "거래대금 약 ${n0.format(s.amount / 100)}억 (${n0.format(s.amount)}백만)"),
            LeeCheck("H", "H. 거래량 ${n0.format(p.hMin)}주 이상", s.volume >= p.hMin && s.volume <= H_MAX, "거래량 ${n0.format(s.volume)}주"),
        )
        val m = checks.associate { it.key to (it.ok || !p.on(it.key)) }
        val matched = m["A"]!! && m["B"]!! && m["C"]!! && m["D"]!! &&
            supply(p, checks[4].ok, checks[5].ok) && m["G"]!! && m["H"]!!
        return Eval(s, p, checks, matched)
    }

    /**
     * 서버 스캔에서 조건검색 감시 대상에 넣을지: 조절 범위의 가장 느슨한 값(거래대금 100억 이상 또는 거래량 20만주 이상)으로 거름.
     * 이 종목들만 외국인·기관 수급을 받음
     */
    fun watch(bars: List<Bar>, t: Int = bars.lastIndex): Boolean {
        if (t < 20) return false
        val b = bars[t]
        val d0 = disparity(bars, t)
        return b.close >= 1000 && d0 in 80.0..115.0 &&
            (amountMillion(b) >= Params.RANGE["G"]!!.start || b.volume >= Params.RANGE["H"]!!.start)
    }

    private fun fmtD(x: Double) = if (x.isNaN()) "-" else n2.format(x)
    private fun fmtP(x: Double) = if (x == Math.floor(x)) x.toLong().toString() else x.toString()
}
