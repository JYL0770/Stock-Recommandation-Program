package com.stockrec.lee.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.stockrec.core.lee.ConditionSearch
import com.stockrec.core.lee.LeeCheck
import com.stockrec.core.lee.LeeResult
import java.time.format.DateTimeFormatter

private val Ma20 = Color(0xFFE0A800)
private val Ma60 = Color(0xFF2E9E44)
private val Ma200 = Color(0xFF1A3FA0)
private val CciColor = Color(0xFFF57C00)
private val CciSig = Color(0xFF8E44AD)

/** 종목 상세: 캔들 + 20·60·200일선 + 스토캐스틱 매수 신호, 스토캐스틱 오실레이터 / MACD 오실레이터 / CCI */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(r: LeeResult, contentPadding: PaddingValues, header: @Composable () -> Unit = {}) {
    var period by rememberSaveable { mutableIntStateOf(90) }
    val ind = r.ind
    val n = r.t + 1
    val from = maxOf(0, n - period)
    val m = r.info.market
    val bars = r.bars.subList(from, n)
    fun sl(a: DoubleArray) = a.copyOfRange(from, n)
    val fmt = DateTimeFormatter.ofPattern("yy.MM.dd")
    val xl = listOf(0, bars.size / 2, bars.size - 1).distinct().map { it to bars[it].date.format(fmt) }
    val markers = (from until n).mapNotNull { i ->
        when {
            ind.buyArrow[i] -> Marker(i - from, true, UpColor)
            ind.sellArrow[i] -> Marker(i - from, false, DownColor)
            else -> null
        }
    }
    val prev = if (r.t >= 1) ind.close[r.t - 1] else Double.NaN
    val ce = r.condEval
    val disp = remember(r) { ConditionSearch.disparitySeries(r.bars) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        header()
        Text("${r.info.ticker} · $m", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmtPrice(r.close, m), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            val ch = r.close / prev - 1
            Text("${fmtPct(ch, 2)} (전일 대비)", color = if (ch >= 0) UpColor else DownColor, modifier = Modifier.padding(bottom = 4.dp))
        }
        Text("${r.date} 기준", style = MaterialTheme.typography.labelSmall)

        SectionTitle("판정")
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradeBadge(r.grade)
            Spacer(Modifier.width(10.dp))
            Text("상승 전환 신호 ${r.nSignals}/${r.signals.size} · 유사도 ${r.score.toInt()}점", style = MaterialTheme.typography.bodyMedium)
        }
        Text(r.reason(), style = MaterialTheme.typography.bodySmall, color = gradeColor(r.grade), modifier = Modifier.padding(vertical = 6.dp))
        if (ce != null) {
            Text(if (ce.matched) "★ 조건검색 포착 (${ce.params.formula()})" else if (ce.onlyAFailed) "조건검색: A 하나만 초과 탈락" else "조건검색 미충족",
                color = if (ce.matched) CondColor else if (ce.onlyAFailed) WarnColor else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
            OxStrip(ce, Modifier.padding(vertical = 6.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LabeledValue("고점 ${r.bars[r.peakIdx].date.toString().substring(5)}", fmtPrice(r.peak, m))
            LabeledValue("바닥 ${r.bars[r.troughIdx].date.toString().substring(5)}", fmtPrice(r.trough, m))
            LabeledValue("하락 / 반등", "${fmtPct(-r.drop, 0)} / ${fmtPct(r.rebound, 0)}")
        }

        Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((p, label) in listOf(60 to "3개월", 90 to "4개월", 120 to "6개월", 250 to "1년")) {
                FilterChip(selected = period == p, onClick = { period = p }, label = { Text(label, maxLines = 1) })
            }
        }
        Legend(listOf("20일" to Ma20, "60일" to Ma60, "200일" to Ma200))
        Text("▲ 스토캐스틱 매수 신호  ▼ 매도 신호  ┄ 고점·바닥", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        CandleChart(
            bars,
            listOf(Series(sl(ind.ma200), Ma200, 1.8f), Series(sl(ind.ma60), Ma60, 1.6f), Series(sl(ind.ma20), Ma20, 1.3f)),
            markers,
            Modifier.fillMaxWidth().height(280.dp),
            hLines = listOf(r.peak to UpColor.copy(alpha = 0.6f), r.trough to DownColor.copy(alpha = 0.6f)),
            xLabels = xl,
            priceFmt = { fmtPrice(it, m) },
        )
        if (ce != null) {
            val cross = ce.params.cCross
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("이격도(20) · 기준선 ${fmtNum(cross, 1)}" + if (ce.params.on("A") && ce.params.aMax != cross) " · A 상한 ${fmtNum(ce.params.aMax, 1)}" else "",
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${fmtNum(ce.snap.d1, 2)} → ${fmtNum(ce.snap.d0, 2)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    color = if (ce.ok("C")) UpColor else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val ds = sl(disp)
            val dots = (1 until ds.size).filter { ConditionSearch.r2(ds[it - 1]) < cross && ConditionSearch.r2(ds[it]) >= cross }.map { it to UpColor }
            LinePanel(
                listOf(Series(ds, DispColor, 1.6f)), Modifier.fillMaxWidth().height(90.dp),
                hLines = listOf(cross) + (if (ce.params.on("A") && ce.params.aMax != cross) listOf(ce.params.aMax) else emptyList()),
                fmt = { fmtNum(it, 1) }, dots = dots,
            )
            Text("● 기준선 ${fmtNum(cross, 1)} 상향돌파 지점 (조건 C) · 이격도 = 종가 ÷ 20일선 × 100", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PanelTitle("스토캐스틱 오실레이터 (12,26,9)", r.signals.getOrNull(0))
        HistChart(sl(ind.stochOsc), Modifier.fillMaxWidth().height(60.dp))
        PanelTitle("MACD 오실레이터 (12,26,9)", r.signals.getOrNull(1))
        HistChart(sl(ind.macdOsc), Modifier.fillMaxWidth().height(60.dp), fmt = { fmtPrice(it, m) })
        PanelTitle("CCI (9) · 시그널 (9)", r.signals.getOrNull(2))
        LinePanel(
            listOf(Series(sl(ind.cciSignal), CciSig, 1.2f), Series(sl(ind.cci), CciColor, 1.5f)),
            Modifier.fillMaxWidth().height(80.dp), hLines = listOf(-100.0, 0.0, 100.0),
        )

        if (ce != null) SupplyCard(ce, Modifier.padding(top = 12.dp))

        SectionTitle("조건 상세")
        CheckCard("① 급락 후 반등 초입 (모두 충족해야 함)", r.setup)
        Spacer(Modifier.height(8.dp))
        CheckCard("② 보조지표 상승 전환 (4개 = 강 매수, 3개 = 매수)", r.signals)
        Spacer(Modifier.height(8.dp))
        ScoreCard(r)
        if (r.cond.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            CheckCard("④ 조건검색 ${if (r.condOk) "★ 포착" else "미충족"} — ${ce!!.params.formula()}",
                r.cond.map { c -> if (ce.params.on(c.key)) c else c.copy(label = c.label + " (꺼짐)", ok = true, detail = "조건식에서 제외 · " + c.detail) })
        }
        if (r.grade.isSell) {
            Spacer(Modifier.height(8.dp))
            CheckCard("매도 쪽: 급등 후 꺾임", r.sellSetup + r.sellSignals)
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 상세: 최신 시세 받는 중 / 실패 */
@Composable
fun DetailLoading(error: String?, contentPadding: PaddingValues, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(contentPadding).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (error == null) {
            androidx.compose.material3.CircularProgressIndicator()
            Text("최신 시세를 받아 다시 판정하는 중...", modifier = Modifier.padding(top = 12.dp))
        } else {
            Text("시세를 받지 못했습니다: $error", color = MaterialTheme.colorScheme.error)
            androidx.compose.material3.OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) { Text("다시 시도") }
        }
    }
}

@Composable
private fun ScoreCard(r: LeeResult) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("③ 기준 6종목과의 유사도 ${r.score.toInt()}점 (강 매수 85점 · 매수 70점 이상)", style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold)
            Text("기아·LG전자·엑스게이트·주성엔지니어링·두산에너빌리티·미래에셋증권 차트의 공통 특징과 비교",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val max = mapOf("하락폭" to 20, "반등폭" to 20)
            for ((name, v) in r.scoreParts) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text("${fmtNum(v, 0)} / ${max[name] ?: 15}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PanelTitle(title: String, c: LeeCheck?) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (c != null) Text(if (c.ok) "✓ 상승 전환" else "✗ 미충족", style = MaterialTheme.typography.labelSmall,
            color = if (c.ok) UpColor else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CheckCard(title: String, checks: List<LeeCheck>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            checks.forEachIndexed { i, c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(if (c.ok) "✓" else "✗", color = if (c.ok) OkGreen else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(c.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (i < checks.size - 1) HorizontalDivider()
            }
        }
    }
}

private val DispColor = Color(0xFFD97706)

/** A~H 충족 여부 한 줄 (꺼진 조건은 OFF) */
@Composable
fun OxStrip(e: ConditionSearch.Eval, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (k in ConditionSearch.KEYS) {
            val on = e.params.on(k)
            val ok = e.ok(k)
            val (bg, fg) = when {
                !on -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                ok -> OkGreen.copy(alpha = 0.14f) to OkGreen
                else -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f) to MaterialTheme.colorScheme.error
            }
            Box(Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(bg).padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
                Text("$k:${if (!on) "-" else if (ok) "O" else "X"}", color = fg, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

/** 최근 10영업일 외국인·기관 순매수 O/X 칸 (E or F) + 거래대금(G)·거래량(H) */
@Composable
fun SupplyCard(e: ConditionSearch.Eval, modifier: Modifier = Modifier) {
    val s = e.snap
    val p = e.params
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("최근 10영업일 수급 (E or F)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                val ok = e.ok("E") || e.ok("F")
                Text(if (s.foreign == null) "수급 데이터 없음" else if (ok) "수급 충족" else "수급 미달", style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold, color = if (ok) OkGreen else MaterialTheme.colorScheme.error)
            }
            SupplyRow("외국인 순매수 (E)", s.foreign, s.flowDates, p.eDays, UpColor)
            SupplyRow("기관 순매수 (F)", s.organ, s.flowDates, p.fDays, DownColor)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth()) {
                LabeledValue("거래대금 (G)", "${fmtNum(s.amount / 100, 0)}억", if (e.ok("G")) OkGreen else MaterialTheme.colorScheme.error, Modifier.weight(1f))
                LabeledValue("거래량 (H)", "${fmtNum(s.volume / 10000, 0)}만주", if (e.ok("H")) OkGreen else MaterialTheme.colorScheme.error, Modifier.weight(1f))
            }
            Text("기준: 거래대금 ${fmtNum(p.gMin / 100, 0)}억 ~ 1조원 · 거래량 ${fmtNum(p.hMin / 10000, 0)}만주 이상",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SupplyRow(title: String, flags: List<Boolean>?, dates: List<String>, need: Int, color: Color) {
    Column(Modifier.padding(top = 8.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${flags?.count { it } ?: 0}일 / ${flags?.size ?: 10}일 (기준 ${need}일↑)", style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold, color = color)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val cells = flags ?: List(10) { false }
            cells.forEachIndexed { i, f ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(4.dp))
                        .background(if (f) color else MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Text(if (flags == null) "" else if (f) "O" else "X", color = if (f) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    dates.getOrNull(i)?.let { d ->
                        Text(d.takeLast(2), fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
