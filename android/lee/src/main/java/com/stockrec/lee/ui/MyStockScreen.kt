package com.stockrec.lee.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stockrec.core.StockInfo
import com.stockrec.lee.LeeRepository
import com.stockrec.lee.MyStock
import com.stockrec.lee.Region
import com.stockrec.lee.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MyStockScreen(
    state: UiState,
    onLoadSymbols: () -> Unit,
    search: (String) -> List<Pair<Region, StockInfo>>,
    onAdd: (Region, StockInfo) -> Unit,
    onRemove: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    LaunchedEffect(Unit) {
        onLoadSymbols()
        if (state.myStocks.any { it.result == null && !it.loading }) onRefresh()
    }
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, state.mySymbols) { search(query) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "보유·관심 종목을 추가하면 급락 후 반등 / 급등 후 꺾임 기준으로 평가합니다.\n" +
                    "• 강 매수 · 매수: 급락 후 바닥 반등 초입 + 보조지표 상승 전환 4개 · 3개 + 기준 6종목 유사도 85 · 70점 이상\n" +
                    "• 관심: 급락 후 반등 초입이지만 보조지표 전환이 부족\n" +
                    "• 강 매도 · 매도: 급등 후 고점에서 꺾임 + 보조지표 하락 전환 4개 · 3개\n" +
                    "• 관망: 그 외",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("종목명 또는 코드 (예: 기아, 000270, AAPL)") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            if (state.mySymbols.isEmpty()) Text("종목 목록 불러오는 중...", style = MaterialTheme.typography.labelSmall)
        }
        if (query.isNotBlank()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        for ((r, info) in results) {
                            SuggestionRow(r, info) { onAdd(r, info); query = "" }
                            HorizontalDivider()
                        }
                        val q = query.trim()
                        val direct: Pair<Region, StockInfo>? = when {
                            q.length == 6 && q.all { it.isDigit() } -> Region.KR to StockInfo(q, q, "")
                            q.isNotEmpty() && q.all { it.isLetterOrDigit() || it in ".-^=" } && q.any { it.isLetter() } ->
                                LeeRepository.cleanUsSymbol(q).let { Region.US to StockInfo(it, it, "US") }
                            else -> null
                        }
                        if (direct != null && results.none { it.second.ticker.equals(direct.second.ticker, true) }) {
                            Text("+ '${direct.second.ticker}' 직접 추가 (${if (direct.first == Region.KR) "국내 코드" else "해외 심볼"})",
                                Modifier.fillMaxWidth().clickable { onAdd(direct.first, direct.second); query = "" }.padding(12.dp),
                                color = MaterialTheme.colorScheme.primary)
                        } else if (results.isEmpty()) {
                            Text("검색 결과 없음", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (state.myStocks.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val buy = state.myStocks.count { it.result?.grade?.isBuy == true }
                    val sell = state.myStocks.count { it.result?.grade?.isSell == true }
                    Text("내 주식 ${state.myStocks.size}개 · 매수 $buy · 매도 $sell", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = onRefresh, enabled = state.myStocks.none { it.loading }) { Text("다시 평가") }
                }
                state.myEvaluatedAt?.let {
                    Text("${SimpleDateFormat("MM/dd HH:mm", Locale.KOREA).format(Date(it))} 최신 시세 기준",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else if (query.isBlank()) {
            item {
                Text("아직 추가한 종목이 없습니다. 위에서 종목을 검색해 추가하세요.", Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(state.myStocks, key = { it.key }) { ms ->
            MyStockCard(ms, onRemove = { onRemove(ms.key) }, onOpen = { if (ms.result != null) onOpen(ms.info.ticker) })
        }
        item {
            Text("※ 과거 가격과 보조지표 기준의 참고 정보이며 투자 권유가 아닙니다.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SuggestionRow(r: Region, info: StockInfo, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(info.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${info.ticker} · ${info.market.ifEmpty { if (r == Region.KR) "국내" else "해외" }}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("+ 추가", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun MyStockCard(ms: MyStock, onRemove: () -> Unit, onOpen: () -> Unit) {
    val r = ms.result
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(ms.info.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${ms.info.ticker} · ${ms.info.market.ifEmpty { ms.region.label }}" + (r?.let { " · ${fmtPrice(it.close, ms.info.market)}" } ?: ""),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    ms.loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    r != null -> GradeBadge(r.grade)
                }
                IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "삭제") }
            }
            Column(Modifier.padding(end = 10.dp)) {
                when {
                    ms.error != null -> Text("시세를 받지 못했습니다: ${ms.error}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    r != null -> {
                        Text(r.reason(), style = MaterialTheme.typography.bodySmall, color = gradeColor(r.grade),
                            modifier = Modifier.padding(vertical = 6.dp))
                        if (r.grade.isSell) CheckChips(r.sellSignals, DownColor) else CheckChips(r.signals, UpColor)
                        if (r.cond.isNotEmpty()) {
                            Text(if (r.condOk) "★ 조건검색 포착" else "조건검색 미충족: " + r.cond.filter { !it.ok && r.condEval?.params?.on(it.key) == true }.joinToString(", ") { it.key },
                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                color = if (r.condOk) CondColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth()) {
                            LabeledValue("고점 대비", fmtPct(r.fromPeak), modifier = Modifier.weight(1f))
                            LabeledValue("바닥 대비", fmtPct(r.rebound), modifier = Modifier.weight(1f))
                            LabeledValue("20일선", if (r.close >= r.ind.ma20[r.t]) "위" else "아래", modifier = Modifier.weight(0.8f))
                            LabeledValue("유사도", "${r.score.toInt()}점", modifier = Modifier.weight(0.8f))
                        }
                    }
                }
            }
        }
    }
}
