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
fun DetailScreen(r: LeeResult, contentPadding: PaddingValues) {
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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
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
        if (r.condOk) Text("★ 조건검색 충족 (이격도 95 상향돌파 + 수급 + 거래대금·거래량)", color = CondColor, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodySmall)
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
        PanelTitle("스토캐스틱 오실레이터 (12,26,9)", r.signals.getOrNull(0))
        HistChart(sl(ind.stochOsc), Modifier.fillMaxWidth().height(60.dp))
        PanelTitle("MACD 오실레이터 (12,26,9)", r.signals.getOrNull(1))
        HistChart(sl(ind.macdOsc), Modifier.fillMaxWidth().height(60.dp), fmt = { fmtPrice(it, m) })
        PanelTitle("CCI (9) · 시그널 (9)", r.signals.getOrNull(2))
        LinePanel(
            listOf(Series(sl(ind.cciSignal), CciSig, 1.2f), Series(sl(ind.cci), CciColor, 1.5f)),
            Modifier.fillMaxWidth().height(80.dp), hLines = listOf(-100.0, 0.0, 100.0),
        )

        SectionTitle("조건 상세")
        CheckCard("① 급락 후 반등 초입 (모두 충족해야 함)", r.setup)
        Spacer(Modifier.height(8.dp))
        CheckCard("② 보조지표 상승 전환 (4개 = 강 매수, 3개 = 매수)", r.signals)
        Spacer(Modifier.height(8.dp))
        ScoreCard(r)
        if (r.cond.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            CheckCard("④ 조건검색 ${if (r.condOk) "★ 충족" else "미충족"} — ${com.stockrec.core.lee.ConditionSearch.FORMULA}", r.cond)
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
