package com.stockrec.lee.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stockrec.core.lee.ConditionSearch
import com.stockrec.core.lee.LeeGrade
import com.stockrec.lee.DataSource
import com.stockrec.lee.Pick
import com.stockrec.lee.Region
import com.stockrec.lee.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TABS = listOf(LeeGrade.STRONG_BUY, LeeGrade.BUY, LeeGrade.WATCH)
private const val COND = "COND"

/** 추천 탭: 급락 후 바닥 반등 초입 종목 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecommendScreen(
    state: UiState,
    onRegion: (Region) -> Unit,
    onOpen: (String) -> Unit,
    onRetry: () -> Unit,
    onUseDemo: () -> Unit,
    contentPadding: PaddingValues,
) {
    // 탭: 강 매수 / 매수 / 관심 / 조건검색 (COND)
    var tabKey by rememberSaveable { mutableStateOf(LeeGrade.STRONG_BUY.name) }
    val condTab = tabKey == COND
    val tab = if (condTab) LeeGrade.HOLD else LeeGrade.valueOf(tabKey)
    val byGrade = state.picks.groupBy { it.grade }
    val condList = state.picks.filter { it.cond }
    val list = if (condTab) condList else byGrade[tab].orEmpty()
    val region = state.settings.region
    val p = state.settings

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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in Region.entries) {
                    FilterChip(selected = region == r, onClick = { onRegion(r) },
                        label = { Text(r.label, fontWeight = if (region == r) FontWeight.Bold else FontWeight.Normal) })
                }
            }
            Text(
                "최근 고점에서 ${p.minDropPct}% 이상 급락한 뒤 최근 ${p.troughWindow}일 안에 바닥을 찍고 반등을 시작한 종목 " +
                    "(바닥 대비 +5~${p.maxReboundPct}%, 고점의 80% 이하). 스토캐스틱 오실레이터·MACD 오실레이터·CCI·스토캐스틱 매수 신호가 " +
                    "4개 모두 상승 전환이고 기준 6종목(기아·LG전자 등)과의 유사도 85점 이상이면 강 매수, 3개 이상·70점 이상이면 매수, 그 외는 관심. " +
                    "유사도 높은 순으로 보여줍니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item { LoadStatus(state, onRetry, onUseDemo) }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (g in TABS) {
                    FilterChip(selected = !condTab && tab == g, onClick = { tabKey = g.name }, label = { Text("${g.label} ${byGrade[g]?.size ?: 0}") })
                }
                if (region == Region.KR) {
                    FilterChip(selected = condTab, onClick = { tabKey = COND }, label = { Text("★ 조건검색 ${condList.size}") })
                }
            }
        }

        if (!state.loading && !state.computing && state.nStocks > 0 && list.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Text(
                        if (condTab) "오늘은 조건검색(${ConditionSearch.FORMULA})을 모두 만족하는 종목이 없습니다." else when (tab) {
                            LeeGrade.STRONG_BUY -> "오늘은 강 매수(4개 신호 모두 충족) 종목이 없습니다. 매수·관심 탭을 확인해 보세요."
                            LeeGrade.BUY -> "매수(신호 3개) 종목이 없습니다."
                            else -> if (state.scan != null) "관심 종목(반등 초입이지만 신호·유사도 부족)은 전체 스캔에서 개수만 집계합니다 " +
                                "(${state.scan.counts["watch"] ?: 0}개). 설정에서 '직접 선택' 범위로 바꾸면 볼 수 있습니다."
                                else "급락 후 반등 초입 조건을 만족하는 종목이 없습니다."
                        },
                        Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        if (condTab) {
            item {
                Text("조건검색: ${ConditionSearch.FORMULA}\n" +
                    "B 이격도(20) 상승 · C 이격도(20) 95 상향돌파 · D 종가 1,000원 이상 · E 외국인 10일 중 5일 순매수 · " +
                    "F 기관 10일 중 5일 순매수 · G 거래대금 500억~1조원 · H 거래량 100만주 이상",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(list, key = { it.info.ticker }) { r -> PickCard(r) { onOpen(r.info.ticker) } }

        item {
            Text("※ 과거 가격과 보조지표만으로 기계적으로 고른 목록이며 투자 권유가 아닙니다. 급락 종목은 추가 하락 위험이 큽니다.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LoadStatus(state: UiState, onRetry: () -> Unit, onUseDemo: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            when {
                state.loading -> {
                    Text(state.progressText, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                }
                state.error != null -> {
                    Text("데이터를 불러오지 못했습니다", fontWeight = FontWeight.Bold)
                    Text(state.error, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = onRetry) { Text("다시 시도") }
                        OutlinedButton(onClick = onUseDemo) { Text("데모로 체험") }
                    }
                }
                else -> {
                    val r = state.picks
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LabeledValue("기준일", state.asOf?.toString() ?: "-")
                        LabeledValue("분석 종목", state.scan?.let { "%,d".format(it.analyzed) } ?: "${state.nStocks}")
                        LabeledValue("강 매수 / 매수", if (state.computing) "계산 중"
                            else "${r.count { it.grade == LeeGrade.STRONG_BUY }} / ${r.count { it.grade == LeeGrade.BUY }}")
                    }
                    val src = if (state.settings.source == DataSource.DEMO) "데모(가상) 데이터" else "${state.settings.region.source} 시세"
                    val time = state.fetchedAt?.let { SimpleDateFormat("MM/dd HH:mm", Locale.KOREA).format(Date(it)) } ?: ""
                    Text("$src · ${state.universeNote} · $time 수신${if (state.fromCache) "(캐시)" else ""}" +
                        if (state.failed.isNotEmpty()) " · 실패 ${state.failed.size}" else "",
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                    state.scan?.let { sc ->
                        val at = runCatching {
                            java.time.Instant.parse(sc.generatedAt).atZone(java.time.ZoneId.systemDefault())
                                .format(java.time.format.DateTimeFormatter.ofPattern("MM/dd HH:mm"))
                        }.getOrDefault(sc.generatedAt)
                        val c = sc.counts
                        Text("서버 전체 스캔 $at (${sc.asOf} 종가) · 30% 이상 급락 ${c["drop"] ?: 0} · 반등 초입 ${c["setup"] ?: 0} · " +
                            "강 매수 ${c["strong"] ?: 0} · 매수 ${c["buy"] ?: 0}" + (c["cond"]?.let { " · 조건검색 $it" } ?: "") +
                            " · 종목을 누르면 최신 시세로 다시 판정합니다",
                            style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PickCard(r: Pick, onClick: () -> Unit) {
    val m = r.info.market
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.info.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${r.info.ticker} · $m", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(fmtPrice(r.close, m), fontWeight = FontWeight.Bold)
                    Text("${r.grade.label} · ${r.score.toInt()}점", fontWeight = FontWeight.Bold, color = gradeColor(r.grade),
                        style = MaterialTheme.typography.labelMedium)
                    if (r.cond) Text("★ 조건검색 충족", fontWeight = FontWeight.Bold, color = CondColor, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                LabeledValue("고점 대비", fmtPct(-r.drop), DownColor, Modifier.weight(1f))
                LabeledValue("바닥 대비", fmtPct(r.rebound), UpColor, Modifier.weight(1f))
                LabeledValue("보조지표", "${r.nSignals}/4 상승", modifier = Modifier.weight(1f))
            }
            Text("바닥 ${r.troughDate}" + (r.daysFromTrough?.let { " (${it}일 전)" } ?: ""),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
            r.result?.let { Spacer(Modifier.height(6.dp)); CheckChips(it.signals, UpColor) }
        }
    }
}
