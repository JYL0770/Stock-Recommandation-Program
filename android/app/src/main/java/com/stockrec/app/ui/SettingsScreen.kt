package com.stockrec.app.ui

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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.stockrec.app.DataSource
import com.stockrec.app.Region
import com.stockrec.app.Scope
import com.stockrec.app.Settings
import com.stockrec.app.StockRepository
import com.stockrec.core.Universe
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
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
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // -------------------------------------------------- 데이터
        SectionTitle("데이터")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                for (src in DataSource.entries) {
                    RadioRow(src.label, s.source == src) { onChange { it.copy(source = src) } }
                }
                Text("시장", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                for (r in Region.entries) {
                    RadioRow("${r.label} — ${r.source}", s.region == r) { onChange { it.copy(region = r) } }
                }
            }
        }

        // -------------------------------------------------- 종목 범위
        if (s.source == DataSource.LIVE) {
            SectionTitle(if (s.region == Region.KR) "국내 종목 범위" else "해외 종목 범위")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    for (sc in Scope.entries) {
                        RadioRow(sc.label, s.scope == sc) { onChange { it.copy(scope = sc) } }
                        Text(sc.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 48.dp))
                    }
                    if (s.scope == Scope.ALL) {
                        Text(
                            if (s.region == Region.KR) "대상: 코스피·코스닥 전 종목 (ETF·우선주·스팩 제외, 약 2,600개)"
                            else "대상: NYSE·NASDAQ·AMEX 전 종목 + OTC·핑크시트 (ETF·워런트·우선주 제외)",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (s.scope == Scope.ALL && s.region == Region.KR) {
                        CustomField(
                            initial = s.customTickers.joinToString(", "),
                            label = "추가로 확인할 종목코드 (쉼표 구분)", placeholder = "예: 005930, 000660",
                            parse = { t -> t.split(',', ' ', '\n').map { it.trim() }.filter { it.length == 6 }.distinct() },
                        ) { list -> onChange { it.copy(customTickers = list) } }
                    } else if (s.scope == Scope.ALL) {
                        CustomField(
                            initial = s.usCustom.joinToString(", "),
                            label = "추가로 확인할 심볼 (Yahoo 기준, 쉼표 구분)", placeholder = "예: NSRGY, BRK-B",
                            parse = { t -> t.split(',', ' ', '\n').map(StockRepository::cleanUsSymbol).filter { it.isNotEmpty() }.distinct() },
                        ) { list -> onChange { it.copy(usCustom = list) } }
                    } else if (s.region == Region.KR) {
                        IntSlider("코스피 시가총액 상위", s.kospiCount, 0..300, 10, "개") { v -> onChange { it.copy(kospiCount = v) } }
                        IntSlider("코스닥 시가총액 상위", s.kosdaqCount, 0..300, 10, "개") { v -> onChange { it.copy(kosdaqCount = v) } }
                        CustomField(
                            initial = s.customTickers.joinToString(", "),
                            label = "직접 추가할 종목코드 (쉼표 구분)", placeholder = "예: 005930, 000660",
                            parse = { t -> t.split(',', ' ', '\n').map { it.trim() }.filter { it.length == 6 }.distinct() },
                        ) { list -> onChange { it.copy(customTickers = list) } }
                    } else {
                        SwitchRow("미국 대형주 (NYSE·NASDAQ) ${Universe.US_LARGE.size}개", s.usLarge) { on -> onChange { it.copy(usLarge = on) } }
                        SwitchRow("장외시장 OTC·핑크시트 ${Universe.US_OTC.size}개 (해외 대형주 ADR 등)", s.usOtc) { on -> onChange { it.copy(usOtc = on) } }
                        CustomField(
                            initial = s.usCustom.joinToString(", "),
                            label = "직접 추가할 심볼 (Yahoo 기준, 쉼표 구분)", placeholder = "예: AAPL, NSRGY, BRK-B",
                            parse = { t -> t.split(',', ' ', '\n').map(StockRepository::cleanUsSymbol).filter { it.isNotEmpty() }.distinct() },
                        ) { list -> onChange { it.copy(usCustom = list) } }
                        Text("핑크시트 종목도 심볼만 알면 추가할 수 있습니다. 시장(NYSE/NASDAQ/OTC)은 시세에서 자동으로 구분합니다.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("종목 수가 많을수록 처음 받는 시간이 길어집니다. 받은 데이터는 3시간 동안 저장해 둡니다.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = onApplyUniverse, enabled = needsReload && !loading) { Text("종목 범위 적용") }
                        TextButton(onClick = onRefresh, enabled = !loading) { Text("시세 새로 받기") }
                    }
                }
            }
        }

        // -------------------------------------------------- 추세선
        SectionTitle("추세선 채널")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                IntSlider("종목 추세선 최소 기울기", s.minAngle.roundToInt(), 0..60, 5, "°") { v -> onChange { it.copy(minAngle = v.toDouble()) } }
                Text("적용 차트", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                for (m in com.stockrec.core.AngleMode.entries) {
                    RadioRow(m.label, s.angleMode == m) { onChange { it.copy(angleMode = m) } }
                }
                Text("기울기 = 최근 120봉을 정사각형 차트에 띄웠을 때(세로축: 그 기간 최저가~최고가) 지지선의 각도. " +
                    "증권사 차트에서 보는 각도와 비슷합니다.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp))
                Text("• 지지선: 과거 최저가와 최근 최저가를 잇는 선 (일봉 최근 1년 / 주봉 최근 3년)\n" +
                    "• 평행선: 과거 최저가 직전 최고가를 지나는 같은 기울기 선\n" +
                    "• 지지선 아래로 내려가도 반등 전에는 선을 그대로 연장, 반등하면 다시 긋기\n" +
                    "• 종가·저가가 모두 맨 위 선을 넘었다가 꺾이면 그 고점에 선을 추가 → 위에서부터 1차, 2차, … 매수·매도 기준선\n" +
                    "• 매수권: 바로 아래 선을 넘기 시작할 때 (최근 3주 / 5일 안에 선 아래 종가 → 지금은 선 위)",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        value = text,
        onValueChange = { t -> text = t; onList(parse(t)) },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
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
