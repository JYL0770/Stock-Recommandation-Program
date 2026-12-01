package com.stockrec.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stockrec.app.MyStock
import com.stockrec.app.Region
import com.stockrec.app.StockRepository
import com.stockrec.app.UiState
import com.stockrec.core.BuyZoneResult
import com.stockrec.core.Channel
import com.stockrec.core.Check
import com.stockrec.core.StockInfo
import com.stockrec.core.Verdict
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val BuyRed = Color(0xFFE53935)
val SellBlue = Color(0xFF1E6FD9)
private val HoldGray = Color(0xFF757575)

private val WeakBuy = Color(0xFFF08A80)
private val WeakSell = Color(0xFF7FAEEA)

fun verdictColor(v: Verdict) = when (v) {
    Verdict.STRONG_BUY -> BuyRed
    Verdict.WEAK_BUY -> WeakBuy
    Verdict.HOLD -> HoldGray
    Verdict.WEAK_SELL -> WeakSell
    Verdict.STRONG_SELL -> SellBlue
}

/** 배지 위 글자색 (연한 배경은 진한 글자) */
fun verdictTextColor(v: Verdict) = when (v) {
    Verdict.WEAK_BUY -> Color(0xFF7A1F17)
    Verdict.WEAK_SELL -> Color(0xFF0D2F5E)
    else -> Color.White
}

private val US_MARKETS = setOf("NYSE", "NASDAQ", "OTC", "US")
fun isForeign(market: String) = market in US_MARKETS

/** 지역 표시와 무관하게 종목 시장에 맞춰 가격 표시 */
fun fmtPriceOf(x: Double, market: String): String = when {
    x.isNaN() -> "-"
    !isForeign(market) -> DecimalFormat("#,##0").format(x)
    kotlin.math.abs(x) < 1 -> DecimalFormat("0.0000").format(x)
    else -> DecimalFormat("#,##0.00").format(x)
}

/** 종합 판정 이유 */
fun verdictReason(r: BuyZoneResult): String {
    fun others(cs: List<Check>) = cs.joinToString(", ") { "${it.label} ${statusText(r.channels[it])}" }
    val idx = listOf(Check.INDEX_DAILY, Check.INDEX_WEEKLY)
    return when (r.verdict) {
        Verdict.STRONG_BUY -> "종목·지수의 일봉·주봉 4개 차트 모두 바로 아래 추세선을 넘기 시작했습니다."
        Verdict.WEAK_BUY -> "종목 일봉·주봉이 바로 아래 추세선을 넘기 시작했지만 지수가 조건 미충족 (${others(idx.filterNot { r.ok(it) })})."
        Verdict.STRONG_SELL -> "종목·지수의 일봉·주봉 4개 차트 모두 종가와 저가가 지지선 아래로 내려갔습니다."
        Verdict.WEAK_SELL -> "종목 일봉·주봉 모두 종가와 저가가 지지선 아래로 내려갔습니다 (지수: ${others(idx)})."
        Verdict.HOLD -> {
            val rej = listOf(Check.STOCK_DAILY, Check.STOCK_WEEKLY).filter { r.angleRejected(it) }
            if (rej.isNotEmpty()) "매수권 신호가 있지만 추세선 기울기가 기준 이하입니다 (" +
                rej.joinToString(", ") { "${it.label} ${fmtNum(r.channels[it]!!.angle, 1)}°" } + ")."
            else "종목 일봉·주봉 상태가 엇갈립니다 · " + others(listOf(Check.STOCK_DAILY, Check.STOCK_WEEKLY))
        }
    }
}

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
                "보유·관심 종목을 추가하면 추세선 채널로 평가합니다.\n" +
                    "• 강 매수권: 종목·지수의 일봉·주봉 4개 차트 모두 바로 아래 추세선을 넘기 시작\n" +
                    "• 약 매수권: 종목 일봉·주봉 모두 바로 아래 추세선을 넘기 시작 (지수는 미충족)\n" +
                    "• 강 매도권: 4개 차트 모두 종가·저가가 지지선 아래\n" +
                    "• 약 매도권: 종목 일봉·주봉 모두 종가·저가가 지지선 아래\n" +
                    "• 관망: 그 외",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------------------------------------------- 검색·추가
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("종목명 또는 코드 (예: 삼성전자, 005930, AAPL, NSRGY)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.mySymbols.isEmpty()) {
                Text("종목 목록 불러오는 중...", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (query.isNotBlank()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        for ((r, info) in results) {
                            SuggestionRow(r, info) { onAdd(r, info); query = "" }
                            HorizontalDivider()
                        }
                        // 목록에 없어도 코드로 직접 추가
                        val q = query.trim()
                        val direct: Pair<Region, StockInfo>? = when {
                            q.length == 6 && q.all { it.isDigit() } -> Region.KR to StockInfo(q, q, "")
                            q.isNotEmpty() && q.all { it.isLetterOrDigit() || it in ".-^=" } && q.any { it.isLetter() } ->
                                StockRepository.cleanUsSymbol(q).let { Region.US to StockInfo(it, it, "US") }
                            else -> null
                        }
                        if (direct != null && results.none { it.second.ticker.equals(direct.second.ticker, true) }) {
                            Text(
                                "+ '${direct.second.ticker}' 직접 추가 (${if (direct.first == Region.KR) "국내 코드" else "해외 심볼"})",
                                Modifier.fillMaxWidth().clickable { onAdd(direct.first, direct.second); query = "" }.padding(12.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else if (results.isEmpty()) {
                            Text("검색 결과 없음", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // ---------------------------------------------- 평가 결과
        if (state.myStocks.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val buy = state.myStocks.count { it.result?.verdict?.isBuy == true }
                    val sell = state.myStocks.count { it.result?.verdict?.isSell == true }
                    Text("내 주식 ${state.myStocks.size}개 · 매수권 $buy · 매도권 $sell", fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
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
            Text("※ 기계적으로 그은 추세선 기준의 참고 정보이며 투자 권유가 아닙니다.",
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
                    Text("${ms.info.ticker} · ${ms.info.market.ifEmpty { ms.region.label }}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    ms.loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    r != null -> VerdictBadge(r.verdict)
                }
                IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "삭제") }
            }
            Column(Modifier.padding(end = 10.dp)) {
                when {
                    ms.error != null -> Text("시세를 받지 못했습니다: ${ms.error}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    r != null -> {
                        Text(verdictReason(r), style = MaterialTheme.typography.bodySmall, color = verdictColor(r.verdict),
                            modifier = Modifier.padding(vertical = 6.dp))
                        CheckBadges(r)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            ChannelSummary("일봉", r.channels[Check.STOCK_DAILY], ms.info.market, Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            ChannelSummary("주봉", r.channels[Check.STOCK_WEEKLY], ms.info.market, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VerdictBadge(v: Verdict) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(verdictColor(v)).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(v.label, color = verdictTextColor(v), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
    }
}

/** 마지막 봉 종가·저가 vs 지지선·상단선 */
@Composable
private fun ChannelSummary(title: String, c: Channel?, market: String, modifier: Modifier) {
    Column(modifier) {
        Text("$title · ${statusText(c)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            color = when { c?.ok == true -> BuyRed; c?.sell == true -> SellBlue; else -> MaterialTheme.colorScheme.onSurface })
        if (c != null) {
            val lastLow = c.bars.last().low
            Text("종가 ${fmtPriceOf(c.close, market)} / 저가 ${fmtPriceOf(lastLow, market)}", style = MaterialTheme.typography.labelSmall)
            Text("기울기 ${fmtNum(c.angle, 1)}°", style = MaterialTheme.typography.labelSmall)
            Text("채널 ${fmtPriceOf(c.support, market)} ~ ${fmtPriceOf(c.upper, market)}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (c.tier > 0) {
                Text("${c.tier}차 선 ${fmtPriceOf(c.extras[c.tier - 1], market)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
