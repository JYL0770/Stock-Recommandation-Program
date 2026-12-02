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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.stockrec.core.Universe
import com.stockrec.lee.DataSource
import com.stockrec.lee.LeeRepository
import com.stockrec.lee.Region
import com.stockrec.lee.Scope
import com.stockrec.lee.Settings
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    s: Settings,
    needsReload: Boolean,
    loading: Boolean,
    onChange: ((Settings) -> Settings) -> Unit,
    onApplyUniverse: () -> Unit,
    onRefresh: () -> Unit,
    contentPadding: PaddingValues,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        SectionTitle("데이터")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                for (src in DataSource.entries) RadioRow(src.label, s.source == src) { onChange { it.copy(source = src) } }
                Text("시장", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                for (r in Region.entries) RadioRow("${r.label} — ${r.source}", s.region == r) { onChange { it.copy(region = r) } }
            }
        }

        if (s.source == DataSource.LIVE) {
            SectionTitle(if (s.region == Region.KR) "국내 종목 범위" else "해외 종목 범위")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    for (sc in Scope.entries) {
                        RadioRow(sc.label, s.scope == sc) { onChange { it.copy(scope = sc) } }
                        Text(sc.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 48.dp))
                    }
                    val krParse = { t: String -> t.split(',', ' ', '\n').map { it.trim() }.filter { it.length == 6 }.distinct() }
                    val usParse = { t: String -> t.split(',', ' ', '\n').map(LeeRepository::cleanUsSymbol).filter { it.isNotEmpty() }.distinct() }
                    when {
                        s.scope == Scope.ALL -> {
                            Text(if (s.region == Region.KR) "대상: 코스피·코스닥 전 종목 (ETF·우선주·스팩 제외)"
                                else "대상: NYSE·NASDAQ·AMEX 전 종목 + OTC·핑크시트 (ETF·워런트·우선주·펀드 제외)",
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                            if (s.region == Region.KR) CustomField(s.customTickers.joinToString(", "), "추가로 확인할 종목코드 (쉼표 구분)", "예: 000270, 066570", krParse) { l -> onChange { it.copy(customTickers = l) } }
                            else CustomField(s.usCustom.joinToString(", "), "추가로 확인할 심볼 (쉼표 구분)", "예: NSRGY, BRK-B", usParse) { l -> onChange { it.copy(usCustom = l) } }
                        }
                        s.region == Region.KR -> {
                            IntSlider("코스피 시가총액 상위", s.kospiCount, 0..500, 10, "개") { v -> onChange { it.copy(kospiCount = v) } }
                            IntSlider("코스닥 시가총액 상위", s.kosdaqCount, 0..500, 10, "개") { v -> onChange { it.copy(kosdaqCount = v) } }
                            CustomField(s.customTickers.joinToString(", "), "직접 추가할 종목코드 (쉼표 구분)", "예: 000270, 066570", krParse) { l -> onChange { it.copy(customTickers = l) } }
                        }
                        else -> {
                            SwitchRow("미국 대형주 (NYSE·NASDAQ) ${Universe.US_LARGE.size}개", s.usLarge) { on -> onChange { it.copy(usLarge = on) } }
                            SwitchRow("장외시장 OTC·핑크시트 ${Universe.US_OTC.size}개", s.usOtc) { on -> onChange { it.copy(usOtc = on) } }
                            CustomField(s.usCustom.joinToString(", "), "직접 추가할 심볼 (쉼표 구분)", "예: AAPL, NSRGY", usParse) { l -> onChange { it.copy(usCustom = l) } }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = onApplyUniverse, enabled = needsReload && !loading) { Text("종목 범위 적용") }
                        TextButton(onClick = onRefresh, enabled = !loading) { Text("시세 새로 받기") }
                    }
                }
            }
        }

        SectionTitle("반등 조건")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                IntSlider("고점 대비 최소 하락률", s.minDropPct, 15..60, 5, "%") { v -> onChange { it.copy(minDropPct = v) } }
                IntSlider("바닥을 찾는 최근 기간", s.troughWindow, 10..60, 5, "일") { v -> onChange { it.copy(troughWindow = v) } }
                IntSlider("바닥 대비 최대 반등률", s.maxReboundPct, 20..100, 5, "%") { v -> onChange { it.copy(maxReboundPct = v) } }
                Text("전체 종목 모드에서는 서버가 기본값(30% · 25일 · 50%)으로 후보를 먼저 고르므로, 조건을 기본보다 느슨하게 하면 " +
                    "'직접 선택' 범위에서 확인하세요.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = { onChange { it.copy(minDropPct = 30, troughWindow = 25, maxReboundPct = 50) } }) { Text("기본값으로") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CustomField(initial: String, label: String, placeholder: String, parse: (String) -> List<String>, onList: (List<String>) -> Unit) {
    var text by rememberSaveable(label) { mutableStateOf(initial) }
    OutlinedTextField(
        value = text, onValueChange = { t -> text = t; onList(parse(t)) },
        label = { Text(label) }, placeholder = { Text(placeholder) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun IntSlider(label: String, value: Int, range: IntRange, step: Int, unit: String, onChange: (Int) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text("$value$unit", style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = value.toFloat().coerceIn(range.first.toFloat(), range.last.toFloat()),
            onValueChange = { v ->
                val snapped = (((v - range.first) / step).roundToInt() * step + range.first).coerceIn(range)
                if (snapped != value) onChange(snapped)
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}
