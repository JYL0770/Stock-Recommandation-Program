package com.stockrec.lee.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stockrec.core.lee.ConditionSearch
import com.stockrec.core.lee.LeeResult
import com.stockrec.lee.Region
import com.stockrec.lee.UiState
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 조건검색 하위 탭 */
enum class CondSub(val label: String) { FORMULA("조건식 A~H"), LIST("포착종목"), CHART("종목차트") }

private val Amber = Color(0xFFB26A00)
private val AmberBg = Color(0xFFFFF4DC)
private val Navy = Color(0xFF0F172A)
private val n0 = DecimalFormat("#,##0")

/**
 * 조건검색 실시간 포착: 조건식 A~H 설정 → 포착종목 / 전체 O/X 진단표 → 종목 차트(이격도·수급)
 * 결합식: A and B and C and D and (E or F) and G and H
 */
@Composable
fun ConditionScreen(
    state: UiState,
    sub: CondSub,
    onSub: (CondSub) -> Unit,
    showAll: Boolean,
    onShowAll: (Boolean) -> Unit,
    selected: String?,
    onSelect: (String) -> Unit,
    detail: LeeResult?,
    onEnsureDetail: (String) -> Unit,
    onCond: ((ConditionSearch.Params) -> ConditionSearch.Params) -> Unit,
    onRefresh: () -> Unit,
    onRegionKr: () -> Unit,
    contentPadding: PaddingValues,
) {
    val bottom = PaddingValues(bottom = contentPadding.calculateBottomPadding())
    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        if (state.settings.region != Region.KR) {
            Column(Modifier.padding(24.dp)) {
                Text("조건검색은 국내 종목 전용입니다", fontWeight = FontWeight.Bold)
                Text("외국인·기관 순매수(E·F) 데이터가 국내 종목에만 있습니다.", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp))
                Button(onClick = onRegionKr) { Text("국내로 전환") }
            }
            return
        }
        val matched = state.condMatched
        TabRow(selectedTabIndex = sub.ordinal) {
            for (t in CondSub.entries) {
                Tab(selected = sub == t, onClick = { onSub(t) }, text = {
                    Text(
                        buildAnnotatedString {
                            append("${t.ordinal + 1}. ${t.label}")
                            if (t == CondSub.LIST) withStyle(SpanStyle(color = UpColor, fontWeight = FontWeight.Bold)) { append(" ${matched.size}") }
                        },
                        maxLines = 1, softWrap = false, fontSize = 13.sp, fontWeight = if (sub == t) FontWeight.Bold else FontWeight.Normal,
                    )
                })
            }
        }
        if (state.condRefreshing || state.condProgress.isNotEmpty() || state.loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        when (sub) {
            CondSub.FORMULA -> FormulaTab(state, onCond, onRefresh, onGo = { onSub(CondSub.LIST) }, bottom)
            CondSub.LIST -> ListTab(state, showAll, onShowAll, onCond, onEdit = { onSub(CondSub.FORMULA) },
                onOpen = { onSelect(it); onSub(CondSub.CHART) }, bottom)
            CondSub.CHART -> ChartTab(state, selected, onSelect, detail, onEnsureDetail, bottom)
        }
    }
}


// ------------------------------------------------------------------ 1. 조건식
private data class CondMeta(val title: String, val desc: String, val paramLabel: String? = null, val value: String = "", val tag: String? = null)

private fun meta(k: String, p: ConditionSearch.Params): CondMeta {
    fun d1(x: Double) = String.format(Locale.US, "%.1f", x)
    fun plain(x: Double) = if (x == Math.floor(x)) x.toLong().toString() else d1(x)
    return when (k) {
        "A" -> CondMeta("[일]0봉전 이격도(20) 0이상 ${plain(p.aMax)}이하", "당일 이격도(20)가 0 이상이고 상한선 이하인 구간",
            "이격도 상한선", d1(p.aMax), "C와 교집합 주의")
        "B" -> CondMeta("[일]0봉전 이격도(20) 1봉 연속상승", "당일 이격도(20) > 전일 이격도(20)")
        "C" -> CondMeta("[일]0봉전 이격도(20) ${plain(p.cCross)} 상향돌파", "전일 이격도 < 기준값 이고 당일 이격도 ≥ 기준값",
            "상향돌파 기준", d1(p.cCross))
        "D" -> CondMeta("주가범위: 0일전 종가 1000 이상 99999999 이하", "동전주 제외 (1,000원 ~ 99,999,999원)")
        "E" -> CondMeta("0봉전 10일중 ${p.eDays}일 외국인 순매수발생 최소순매매수량 1", "최근 10영업일 중 외국인 순매수 일수 (OR 그룹)",
            "최소 순매수일", "${p.eDays}일", "OR 그룹")
        "F" -> CondMeta("0봉전 10일중 ${p.fDays}일 기관 순매수발생 최소순매매수량 1주", "최근 10영업일 중 기관 순매수 일수 (OR 그룹)",
            "최소 순매수일", "${p.fDays}일", "OR 그룹")
        "G" -> CondMeta("[일]거래대금(일:백만) ${p.gMin.toLong()}이상 1000000이하",
            "${n0.format(p.gMin)}백만(${n0.format(p.gMin / 100)}억) 이상 ~ 1,000,000백만(1조) 이하", "최소 거래대금", "${n0.format(p.gMin)}백만")
        else -> CondMeta("[일]거래량: ${p.hMin.toLong()}이상 999999999이하", "당일 거래량 ${n0.format(p.hMin)}주(${n0.format(p.hMin / 10000)}만주) 이상",
            "최소 거래량", "${n0.format(p.hMin)}주")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormulaTab(
    state: UiState,
    onCond: ((ConditionSearch.Params) -> ConditionSearch.Params) -> Unit,
    onRefresh: () -> Unit,
    onGo: () -> Unit,
    bottom: PaddingValues,
) {
    val p = state.settings.cond
    Column(Modifier.fillMaxSize().padding(bottom)) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("결합 논리식", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            Text("일봉 기준 · 실시간 연산", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val tokens = p.formula().split(" and ")
                        FlowRow(
                            Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Navy).padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            tokens.forEachIndexed { i, t ->
                                val group = t.startsWith("(")
                                val c = if (group) Color(0xFFFCD34D) else Color(0xFF5EEAD4)
                                Box(Modifier.clip(RoundedCornerShape(4.dp)).background(c.copy(alpha = 0.18f)).border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)) {
                                    Text(t, color = c, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                if (i < tokens.size - 1) Text("and", color = Color(0xFF94A3B8), fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                                    modifier = Modifier.align(Alignment.CenterVertically))
                            }
                        }
                    }
                }
            }
            if (p.acConflict) item { ConflictBanner(p, onCond) }
            item { DataStatus(state, onRefresh) }
            items(ConditionSearch.KEYS) { k -> CondCard(k, p, onCond) }
            item {
                TextButton(onClick = { onCond { ConditionSearch.Params() } }) { Text("↺ 조건식 원본 설정으로 초기화") }
            }
        }
        Surface(shadowElevation = 6.dp) {
            Button(
                onClick = onGo, modifier = Modifier.fillMaxWidth().padding(12.dp).height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("⚡ 조건검색 실행 (포착 ${state.condMatched.size}종목)", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ConflictBanner(p: ConditionSearch.Params, onCond: ((ConditionSearch.Params) -> ConditionSearch.Params) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = AmberBg), modifier = Modifier.fillMaxWidth().border(1.dp, Amber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⚠ 조건 A · C 교집합 정밀 검증 알림", fontWeight = FontWeight.Bold, color = Color(0xFF7A4A00),
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Text("함정 주의", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7A4A00),
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Amber.copy(alpha = 0.2f)).padding(horizontal = 6.dp, vertical = 1.dp))
            }
            Text(
                "조건 A(이격도 ≤ ${fmtNum(p.aMax, 1)})와 조건 C(${fmtNum(p.cCross, 1)} 상향돌파)가 AND로 결합되어 있습니다. " +
                    "${fmtNum(p.cCross, 1)}를 상향돌파하면서 동시에 ${fmtNum(p.aMax, 1)} 이하이려면 이격도가 " +
                    (if (p.aMax == p.cCross) "정확히 ${fmtNum(p.cCross, 2)}" else "${fmtNum(p.cCross, 2)}~${fmtNum(p.aMax, 2)}") +
                    "에 안착한 극소수 종목만 포착됩니다.",
                style = MaterialTheme.typography.bodySmall, color = Color(0xFF7A4A00), modifier = Modifier.padding(top = 4.dp),
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onCond { it.copy(enabled = it.enabled - "A") } }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("조건 A 해제하기", fontSize = 12.sp, color = Color(0xFF7A4A00), fontWeight = FontWeight.Bold)
                }
                Button(onClick = { onCond { it.copy(enabled = it.enabled + "A", aMax = 96.0) } }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Amber), contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("A 상한 96.0 완화", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DataStatus(state: UiState, onRefresh: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val at = state.condUpdatedAt?.let { SimpleDateFormat("MM/dd HH:mm", Locale.KOREA).format(Date(it)) } ?: "-"
                Text(
                    when {
                        state.loading -> state.progressText
                        state.condProgress.isNotEmpty() -> state.condProgress
                        state.condRows.isEmpty() -> "감시 대상이 아직 없습니다 (서버 스캔 결과를 받는 중이거나 직접 선택 범위에 국내 종목 없음)"
                        else -> "감시대상 ${n0.format(state.condRows.size)}종목 · $at 기준"
                    },
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                )
                Text(state.condSource.ifEmpty { "국내 · 네이버 금융 시세·투자자별 매매동향" }, style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
            OutlinedButton(onClick = onRefresh, enabled = !state.condRefreshing && !state.loading && state.condRows.isNotEmpty()) {
                Text("실시간 갱신", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CondCard(k: String, p: ConditionSearch.Params, onCond: ((ConditionSearch.Params) -> ConditionSearch.Params) -> Unit) {
    val on = p.on(k)
    val m = meta(k, p)
    val warn = k == "A" && p.acConflict
    Card(
        Modifier.fillMaxWidth().then(if (warn) Modifier.border(1.5.dp, Amber, RoundedCornerShape(12.dp)) else Modifier),
        colors = CardDefaults.cardColors(containerColor = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(if (on) MaterialTheme.colorScheme.primary else Color(0xFF94A3B8)),
                    contentAlignment = Alignment.Center) {
                    Text(k, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    m.tag?.let {
                        Text(it, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (k == "A") Color(0xFF7A4A00) else Color(0xFF4338CA),
                            modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(4.dp))
                                .background(if (k == "A") AmberBg else Color(0xFFEEF2FF)).padding(horizontal = 5.dp, vertical = 1.dp))
                    }
                    Text(m.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp))
                }
                Switch(checked = on, onCheckedChange = { onCond { it.toggle(k) } })
            }
            if (on && m.paramLabel != null) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(m.paramLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f))
                    StepButton("−") { onCond { it.step(k, -1) } }
                    Box(Modifier.padding(horizontal = 6.dp).widthIn(min = 92.dp).clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center) {
                        Text(m.value, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                    StepButton("+") { onCond { it.step(k, 1) } }
                }
            }
        }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

// ------------------------------------------------------------------ 2. 포착종목 / 전체 O/X 진단표
@Composable
private fun ListTab(
    state: UiState,
    showAll: Boolean,
    onShowAll: (Boolean) -> Unit,
    onCond: ((ConditionSearch.Params) -> ConditionSearch.Params) -> Unit,
    onEdit: () -> Unit,
    onOpen: (String) -> Unit,
    bottom: PaddingValues,
) {
    val p = state.settings.cond
    val matched = state.condMatched
    val list = if (showAll) state.condEvals else matched
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp,
        bottom = bottom.calculateBottomPadding() + 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("포착결과 ", style = MaterialTheme.typography.bodySmall)
                Text("${matched.size}", color = UpColor, fontWeight = FontWeight.Bold)
                Text("종목 / 감시대상 ${n0.format(state.condRows.size)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = !showAll, onClick = { onShowAll(false) }, label = { Text("포착종목만 보기") })
                FilterChip(selected = showAll, onClick = { onShowAll(true) }, label = { Text("전체 O/X 진단표") })
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(summary(p), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("조건수정 ✎", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onEdit).padding(start = 8.dp))
            }
        }
        if (list.isEmpty() && !state.loading) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("현재 조건을 만족하는 종목이 0개입니다", fontWeight = FontWeight.Bold)
                        Text(
                            if (p.acConflict) "조건 A(이격도 ≤ ${fmtNum(p.aMax, 1)})와 조건 C(${fmtNum(p.cCross, 1)} 돌파)의 교집합이 매우 좁습니다.\n" +
                                "전체 O/X 진단표를 확인하거나 조건 A를 완화해보세요."
                            else "전체 O/X 진단표에서 어떤 조건에서 탈락했는지 확인해 보세요.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Column(Modifier.padding(top = 12.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!showAll) OutlinedButton(onClick = { onShowAll(true) }, Modifier.fillMaxWidth()) { Text("전체 O/X 진단표 보기") }
                            if (p.acConflict) Button(onClick = { onCond { it.copy(enabled = it.enabled + "A", aMax = 96.0) } }, Modifier.fillMaxWidth()) {
                                Text("조건 A 상한 96.0 완화")
                            }
                            if (p.on("A")) OutlinedButton(onClick = { onCond { it.copy(enabled = it.enabled - "A") } }, Modifier.fillMaxWidth()) {
                                Text("조건 A 해제하기")
                            }
                        }
                    }
                }
            }
        }
        items(list, key = { it.snap.ticker }) { e -> EvalCard(e) { onOpen(e.snap.ticker) } }
        item {
            Text("※ 조건식에 맞는 종목을 기계적으로 고른 참고 정보이며 투자 권유가 아닙니다.", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun summary(p: ConditionSearch.Params): String {
    val s = mutableListOf<String>()
    if (p.on("A")) s += "A(≤${fmtNum(p.aMax, 1)})"
    if (p.on("B")) s += "B(상승)"
    if (p.on("C")) s += "C(${fmtNum(p.cCross, 1)}돌파)"
    if (p.on("D")) s += "D"
    if (p.on("E") || p.on("F")) s += listOfNotNull(if (p.on("E")) "E ${p.eDays}일" else null, if (p.on("F")) "F ${p.fDays}일" else null)
        .joinToString(" or ", "(", ")")
    if (p.on("G")) s += "대금(${n0.format(p.gMin / 100)}억↑)"
    if (p.on("H")) s += "거래량(${n0.format(p.hMin / 10000)}만↑)"
    return s.joinToString(" · ").ifEmpty { "전체 조건 해제됨" }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EvalCard(e: ConditionSearch.Eval, onClick: () -> Unit) {
    val s = e.snap
    val up = s.change > 0
    val down = s.change < 0
    val pc = if (up) UpColor else if (down) DownColor else MaterialTheme.colorScheme.onSurface
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .then(if (e.matched) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier),
        elevation = CardDefaults.cardElevation(1.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(6.dp))
                        when {
                            e.matched -> Tag("포착성공", Color.White, UpColor)
                            e.onlyAFailed -> Tag("A만 초과탈락", Color(0xFF7A4A00), AmberBg)
                            else -> Tag("미충족", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                    Text("${s.ticker} · ${s.market}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(fmtPrice(s.close, s.market), fontWeight = FontWeight.Bold, color = pc)
                    Text("${if (up) "▲" else if (down) "▼" else "-"} ${n0.format(kotlin.math.abs(s.change))} (${fmtPct(s.changeRate, 2)})",
                        style = MaterialTheme.typography.labelSmall, color = pc, fontWeight = FontWeight.SemiBold)
                }
            }
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Tag("이격(20) ${fmtNum(s.d1, 2)} → ${fmtNum(s.d0, 2)}", if (e.ok("C")) UpColor else MaterialTheme.colorScheme.onSurface,
                    if (e.ok("C")) UpColor.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surfaceVariant, bold = false)
                Tag(if (s.foreign == null) "수급 없음" else "외인 ${s.foreignDays}일 · 기관 ${s.organDays}일", MaterialTheme.colorScheme.onSurface,
                    MaterialTheme.colorScheme.surfaceVariant, bold = false)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("대금 ${n0.format(s.amount / 100)}억", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                Text("거래량 ${n0.format(s.volume / 10000)}만주", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                Text("차트 ›", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            OxStrip(e, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Tag(text: String, fg: Color, bg: Color, bold: Boolean = true) {
    Text(text, color = fg, fontSize = 11.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 5.dp, vertical = 1.dp))
}

// ------------------------------------------------------------------ 3. 종목 차트
@Composable
private fun ChartTab(
    state: UiState,
    selected: String?,
    onSelect: (String) -> Unit,
    detail: LeeResult?,
    onEnsureDetail: (String) -> Unit,
    bottom: PaddingValues,
) {
    val evals = state.condEvals
    val chips = (state.condMatched + evals.take(30)).distinctBy { it.snap.ticker }.let { l ->
        val sel = selected?.let { s -> evals.firstOrNull { it.snap.ticker == s } }
        if (sel != null && l.none { it.snap.ticker == sel.snap.ticker }) listOf(sel) + l else l
    }
    val current = selected ?: chips.firstOrNull()?.snap?.ticker
    LaunchedEffect(current) { current?.let(onEnsureDetail) }
    Column(Modifier.fillMaxSize()) {
        LazyRow(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant), contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(chips, key = { it.snap.ticker }) { e ->
                FilterChip(selected = e.snap.ticker == current, onClick = { onSelect(e.snap.ticker) },
                    label = { Text((if (e.matched) "● " else "") + e.snap.name, maxLines = 1) })
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                current == null -> Text("감시 대상 종목이 없습니다.", Modifier.padding(24.dp))
                detail != null && detail.info.ticker == current -> DetailScreen(detail, bottom)
                else -> DetailLoading(state.detailError.takeIf { state.detailLoading == null }, bottom) { onEnsureDetail(current) }
            }
        }
    }
}
