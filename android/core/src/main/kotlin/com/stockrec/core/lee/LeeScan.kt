package com.stockrec.core.lee

import com.stockrec.core.NaverClient
import com.stockrec.core.StockInfo
import com.stockrec.core.StockSeries
import com.stockrec.core.UsUniverse
import com.stockrec.core.YahooClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 주식추천_LEE 전체 시장 스캔 후보 (관심 이상) */
data class LeeCandidate(
    val ticker: String, val name: String, val market: String, val close: Double,
    val grade: String, val nSignals: Int, val drop: Double, val rebound: Double, val troughDate: String,
    val score: Double = 0.0,
    /** 조건검색 (B and C and D and (E or F) and G and H) 충족 */
    val cond: Boolean = false,
)

data class LeeScanSummary(
    val region: String,
    val generatedAt: String,
    val asOf: String,
    val universe: Int,
    val analyzed: Int,
    val counts: Map<String, Int>,
    val candidates: List<LeeCandidate>,
    /** 종목 검색용 전체 목록 */
    val symbols: List<StockInfo> = emptyList(),
    /** 조건검색 A~H 감시 대상 (국내, 거래 활발한 종목): 앱이 조건식 설정대로 바로 판정 */
    val condRows: List<ConditionSearch.Snap> = emptyList(),
) {
    fun toJson(pretty: Boolean = true): String {
        fun o(vararg p: Pair<String, JsonElement>) = JsonObject(p.toMap())
        fun num(x: Double) = JsonPrimitive(if (x.isNaN()) 0.0 else Math.round(x * 10000) / 10000.0)
        val root = o(
            "app" to JsonPrimitive("주식추천_LEE"),
            "region" to JsonPrimitive(region), "generatedAt" to JsonPrimitive(generatedAt), "asOf" to JsonPrimitive(asOf),
            "universe" to JsonPrimitive(universe), "analyzed" to JsonPrimitive(analyzed),
            "counts" to JsonObject(counts.mapValues { JsonPrimitive(it.value) }),
            "candidates" to JsonArray(candidates.map {
                o("ticker" to JsonPrimitive(it.ticker), "name" to JsonPrimitive(it.name), "market" to JsonPrimitive(it.market),
                    "close" to JsonPrimitive(it.close), "grade" to JsonPrimitive(it.grade), "nSignals" to JsonPrimitive(it.nSignals),
                    "drop" to num(it.drop), "rebound" to num(it.rebound), "troughDate" to JsonPrimitive(it.troughDate), "score" to num(it.score), "cond" to JsonPrimitive(it.cond))
            }),
            "symbols" to JsonArray(symbols.map { JsonArray(listOf(JsonPrimitive(it.ticker), JsonPrimitive(it.name), JsonPrimitive(it.market))) }),
            "condRows" to JsonArray(condRows.map { c ->
                fun flags(l: List<Boolean>?) = JsonPrimitive(l?.joinToString("") { if (it) "1" else "0" } ?: "-")
                JsonArray(listOf(JsonPrimitive(c.ticker), JsonPrimitive(c.name), JsonPrimitive(c.market), JsonPrimitive(c.date),
                    num(c.close), num(c.prevClose), num(c.d1), num(c.d0), num(c.amount), num(c.volume),
                    flags(c.foreign), flags(c.organ), JsonPrimitive(c.flowDates.joinToString(","))))
            }),
        )
        return Json { prettyPrint = pretty }.encodeToString(JsonObject.serializer(), root)
    }

    companion object {
        fun fromJson(text: String): LeeScanSummary {
            val r = Json.parseToJsonElement(text) as JsonObject
            fun s(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.contentOrNull ?: ""
            fun i(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.intOrNull ?: 0
            fun d(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: Double.NaN
            return LeeScanSummary(
                s(r, "region"), s(r, "generatedAt"), s(r, "asOf"), i(r, "universe"), i(r, "analyzed"),
                (r["counts"] as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.intOrNull ?: 0 } ?: emptyMap(),
                (r["candidates"] as? JsonArray)?.mapNotNull { e ->
                    val o = e as? JsonObject ?: return@mapNotNull null
                    LeeCandidate(s(o, "ticker"), s(o, "name"), s(o, "market"), d(o, "close"), s(o, "grade"), i(o, "nSignals"),
                        d(o, "drop"), d(o, "rebound"), s(o, "troughDate"), d(o, "score"), (o["cond"] as? JsonPrimitive)?.contentOrNull == "true")
                } ?: emptyList(),
                (r["symbols"] as? JsonArray)?.mapNotNull { e ->
                    val a = e as? JsonArray ?: return@mapNotNull null
                    fun at(i: Int) = (a.getOrNull(i) as? JsonPrimitive)?.contentOrNull ?: ""
                    StockInfo(at(0), at(1), at(2)).takeIf { it.ticker.isNotEmpty() }
                } ?: emptyList(),
                (r["condRows"] as? JsonArray)?.mapNotNull { e ->
                    val a = e as? JsonArray ?: return@mapNotNull null
                    fun at(i: Int) = (a.getOrNull(i) as? JsonPrimitive)?.contentOrNull ?: ""
                    fun dn(i: Int) = at(i).toDoubleOrNull() ?: Double.NaN
                    fun flags(i: Int) = at(i).takeIf { it != "-" && it.isNotEmpty() }?.map { it == '1' }
                    runCatching {
                        ConditionSearch.Snap(at(0), at(1), at(2), at(3), dn(4), dn(5), dn(6), dn(7), dn(8), dn(9), flags(10), flags(11),
                            at(12).split(',').filter { it.isNotEmpty() })
                    }.getOrNull()?.takeIf { it.ticker.isNotEmpty() }
                } ?: emptyList(),
            )
        }
    }
}

object LeeScan {
    fun run(
        region: String,
        universe: List<StockInfo>,
        fetch: (String) -> StockSeries,
        threads: Int = 8,
        /** 국내: 조건검색 감시 대상(거래 활발)만 외국인·기관 순매수를 받아 조건검색 판정 */
        investor: ((String) -> List<com.stockrec.core.InvestorDay>)? = null,
        log: (String) -> Unit = ::println,
    ): LeeScanSummary {
        val pool = Executors.newFixedThreadPool(threads)
        val done = AtomicInteger()
        val nWatch = AtomicInteger()
        val nInvFail = AtomicInteger()
        val invErr = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val futures = universe.map { info ->
            pool.submit<LeeResult?> {
                val r = runCatching {
                    val s = fetch(info.ticker)
                    val merged = when {
                        region == "KR" -> StockSeries(info.copy(name = s.info.name.takeIf { it != info.ticker } ?: info.name), s.bars)
                        s.info.market == "US" -> StockSeries(s.info.copy(market = info.market), s.bars)
                        else -> s
                    }
                    val watch = investor != null && ConditionSearch.watch(merged.bars.sortedBy { it.date })
                    if (watch) nWatch.incrementAndGet()
                    // 수급: 일시적 실패·빈 응답이면 잠깐 쉬었다가 최대 4번
                    val inv = if (watch) {
                        var got: List<com.stockrec.core.InvestorDay>? = null
                        for (attempt in 0 until 4) {
                            val r = runCatching { investor!!(info.ticker) }
                            r.exceptionOrNull()?.let { e -> if (invErr.compareAndSet(null, e.message ?: e.toString())) log("수급 실패 예: ${info.ticker} $e") }
                            got = r.getOrNull()?.takeIf { it.isNotEmpty() }
                            if (got != null) break
                            Thread.sleep(400L * (attempt + 1) * (attempt + 1))
                        }
                        if (got == null) nInvFail.incrementAndGet()
                        got
                    } else null
                    Rebound.evaluate(merged, investor = inv)
                }.getOrNull()
                val n = done.incrementAndGet()
                if (n % 500 == 0) log("$region 진행 $n/${universe.size}")
                r
            }
        }
        val ok = futures.mapNotNull { it.get() }
        pool.shutdown(); pool.awaitTermination(1, TimeUnit.MINUTES)

        // 앱이 최신 시세로 다시 확인할 후보: 강 매수·매수 (관심은 개수만)
        val cands = Rebound.sort(ok.filter { it.grade.isBuy }).map {
            LeeCandidate(it.info.ticker, it.info.name, it.info.market, it.close, it.grade.name, it.nSignals, it.drop, it.rebound,
                it.bars[it.troughIdx].date.toString(), it.score, it.condOk)
        }
        return LeeScanSummary(
            region = region,
            generatedAt = Instant.now().toString(),
            asOf = ok.maxOfOrNull { it.date }?.toString() ?: "",
            universe = universe.size,
            analyzed = ok.size,
            counts = mapOf(
                "drop" to ok.count { it.setup[0].ok },
                "setup" to ok.count { it.setupOk },
                "strong" to ok.count { it.grade == LeeGrade.STRONG_BUY },
                "buy" to ok.count { it.grade == LeeGrade.BUY },
                "watch" to ok.count { it.grade == LeeGrade.WATCH },
                "cond" to ok.count { it.condOk },
                "condWatch" to ok.count { it.condEval?.snap?.foreign != null },
                "condWatchCand" to nWatch.get(),
                "condFlowFail" to nInvFail.get(),
                "condC" to ok.count { r -> r.condEval?.ok("C") == true },
                "condNoA" to ok.count { r -> r.condEval?.let { e -> ConditionSearch.evaluate(e.snap, e.params.toggle("A")).matched } == true },
            ),
            candidates = cands,
            condRows = ok.mapNotNull { r -> r.condEval?.snap?.takeIf { it.foreign != null } }
                .sortedWith(compareBy({ -(ConditionSearch.evaluate(it).nPass) }, { kotlin.math.abs(it.d0 - 95) })),
            symbols = run {
                val real = ok.associate { it.info.ticker to it.info }
                universe.map { u -> real[u.ticker]?.let { r -> u.copy(name = r.name, market = r.market) } ?: u }
            },
        )
    }
}

/** gradle :core:leeScan --args="KR out/lee_kr.json" */
fun main(args: Array<String>) {
    val region = args.getOrElse(0) { "KR" }.uppercase()
    val out = File(args.getOrElse(1) { "lee_${region.lowercase()}.json" })
    val t0 = System.currentTimeMillis()
    val summary = when (region) {
        "KR" -> {
            val naver = NaverClient()
            val universe = listOf("KOSPI", "KOSDAQ").flatMap { naver.fetchTopByMarketCap(it, 5000) }.distinctBy { it.ticker }
            println("KR 전체 ${universe.size}종목")
            LeeScan.run("KR", universe, { naver.fetchDaily(it, 400) }, investor = { naver.fetchInvestorTrend(it, 10) })
        }
        else -> {
            val yahoo = YahooClient()
            val universe = UsUniverse.all()
            println("US 전체 ${universe.size}종목")
            LeeScan.run("US", universe, { yahoo.fetchDaily(it, 600) }, threads = 6)
        }
    }
    out.absoluteFile.parentFile.mkdirs()
    out.writeText(summary.toJson())
    println("완료 ${(System.currentTimeMillis() - t0) / 1000}초: 분석 ${summary.analyzed}/${summary.universe}, 카운트 ${summary.counts}")
    for (c in summary.condRows) {
        val e = ConditionSearch.evaluate(c)
        val noA = ConditionSearch.evaluate(c, e.params.toggle("A"))
        if (e.matched || noA.matched) println("LEE|COND|${if (e.matched) "A~H" else "A제외"}|${c.ticker}|${c.name}|이격도 ${c.d1}→${c.d0}|외인${c.foreignDays}·기관${c.organDays}|대금${c.amount.toLong()}백만|거래량${c.volume.toLong()}")
    }
    for (c in summary.candidates.filter { it.grade != LeeGrade.WATCH.name }.take(80)) {
        println("LEE|${c.grade}|${c.ticker}|${c.name}|${c.market}|${c.close}|유사도${c.score.toInt()}|신호${c.nSignals}|하락${"%.1f".format(c.drop * 100)}|반등${"%.1f".format(c.rebound * 100)}|바닥${c.troughDate}")
    }
}
