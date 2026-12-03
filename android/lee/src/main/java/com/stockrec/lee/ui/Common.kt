package com.stockrec.lee.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stockrec.core.lee.LeeCheck
import com.stockrec.core.lee.LeeGrade
import java.text.DecimalFormat
import java.util.Locale

// 한국 증시 관례: 상승 빨강, 하락 파랑
val UpColor = Color(0xFFE53935)
val DownColor = Color(0xFF1E6FD9)
val OkGreen = Color(0xFF2E7D32)
/** 조건검색 충족 표시 */
val CondColor = Color(0xFF8E24AA)
/** 주의 (A만 탈락 등) */
val WarnColor = Color(0xFFB26A00)

private val Light = lightColorScheme(
    primary = Color(0xFF0E7C86), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFF1), onPrimaryContainer = Color(0xFF00363B),
    secondary = Color(0xFF14A3AE), tertiary = Color(0xFFE53935),
    surfaceVariant = Color(0xFFEEF3F3),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF6FD3DB), onPrimary = Color(0xFF00363B),
    primaryContainer = Color(0xFF0B5A61), onPrimaryContainer = Color(0xFFCDEFF1),
    secondary = Color(0xFF7DD8DF), tertiary = Color(0xFFFF6B6B),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

// ------------------------------------------------------------------ 포맷
private val krwFmt = DecimalFormat("#,##0")
private val usdFmt = DecimalFormat("#,##0.00")
private val pennyFmt = DecimalFormat("0.0000")
private val US_MARKETS = setOf("NYSE", "NASDAQ", "OTC", "US", "AMEX")

fun isForeign(market: String) = market in US_MARKETS

fun fmtPrice(x: Double, market: String): String = when {
    x.isNaN() -> "-"
    !isForeign(market) -> krwFmt.format(x)
    kotlin.math.abs(x) < 1 -> pennyFmt.format(x)
    else -> usdFmt.format(x)
}
fun fmtPct(x: Double, digits: Int = 1) = if (x.isNaN()) "-" else String.format(Locale.US, "%+.${digits}f%%", x * 100)
fun fmtNum(x: Double, digits: Int = 1) = if (x.isNaN()) "-" else String.format(Locale.US, "%.${digits}f", x)

// ------------------------------------------------------------------ 등급 색
private val StrongBuy = Color(0xFFD32F2F)
private val Buy = Color(0xFFF06A5E)
private val Watch = Color(0xFFF2A93B)
private val Hold = Color(0xFF757575)
private val Sell = Color(0xFF6FA3E8)
private val StrongSell = Color(0xFF1E6FD9)

fun gradeColor(g: LeeGrade) = when (g) {
    LeeGrade.STRONG_BUY -> StrongBuy
    LeeGrade.BUY -> Buy
    LeeGrade.WATCH -> Watch
    LeeGrade.HOLD -> Hold
    LeeGrade.SELL -> Sell
    LeeGrade.STRONG_SELL -> StrongSell
}

@Composable
fun GradeBadge(g: LeeGrade) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(gradeColor(g)).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(g.label, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
    }
}

/** 조건/신호 배지 (2열) */
@Composable
fun CheckChips(checks: List<LeeCheck>, okColor: Color = OkGreen) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in checks.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in row) {
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                            .background(if (c.ok) okColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("${if (c.ok) "✓" else "✗"} ${c.label}", style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (c.ok) okColor else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun LabeledValue(label: String, value: String, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp))

@Composable
fun Legend(items: List<Pair<String, Color>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((label, c) in items) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(12.dp).height(3.dp).background(c))
                Spacer(Modifier.width(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
