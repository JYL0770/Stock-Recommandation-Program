package com.stockrec.lee.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stockrec.core.Bar

/** 모든 패널이 같은 x 축을 쓰도록 오른쪽 가격 라벨 폭을 고정 */
private val GUTTER = 62.dp

data class Series(val values: DoubleArray, val color: Color, val width: Float = 1.5f, val dashed: Boolean = false)

/** 마커: 인덱스(구간 기준) 위치에 ▲(매수, 저가 아래) / ▼(매도, 고가 위) */
data class Marker(val idx: Int, val up: Boolean, val color: Color)

/**
 * 캔들 차트 + 이동평균선 + 신호 화살표 + 수평선(고점·바닥 등).
 * bars 와 lines 의 값은 같은 길이 (화면에 그릴 구간만)
 */
@Composable
fun CandleChart(
    bars: List<Bar>,
    lines: List<Series>,
    markers: List<Marker>,
    modifier: Modifier = Modifier,
    hLines: List<Pair<Double, Color>> = emptyList(),
    xLabels: List<Pair<Int, String>> = emptyList(),
    priceFmt: (Double) -> String,
) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val style = TextStyle(fontSize = 10.sp, color = labelColor)
    Canvas(modifier) {
        val n = bars.size
        if (n < 2) return@Canvas
        val vals = bars.flatMap { listOf(it.high, it.low) } + lines.flatMap { l -> l.values.filter { !it.isNaN() } }
        var lo = vals.min(); var hi = vals.max()
        if (hi == lo) { hi += 1; lo -= 1 }
        val pad = (hi - lo) * 0.06
        lo -= pad; hi += pad
        val right = size.width - GUTTER.toPx()
        val top = 2.dp.toPx()
        val bottom = size.height - if (xLabels.isEmpty()) 2.dp.toPx() else 16.dp.toPx()
        val step = right / n
        fun x(i: Int) = step * (i + 0.5f)
        fun y(v: Double) = (bottom - (bottom - top) * ((v - lo) / (hi - lo))).toFloat()

        yAxis(measurer, style, grid, List(4) { lo + (hi - lo) * (it + 0.5) / 4 }, right, ::y, priceFmt)
        xAxis(measurer, style, xLabels, ::x, right, bottom)
        for ((v, c) in hLines) {
            if (v in lo..hi) drawLine(c, Offset(0f, y(v)), Offset(right, y(v)), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
        }

        val bw = (step * 0.7f).coerceAtLeast(1f)
        bars.forEachIndexed { i, b ->
            val c = if (b.close >= b.open) UpColor else DownColor
            drawLine(c, Offset(x(i), y(b.high)), Offset(x(i), y(b.low)), 1f)
            val yt = y(maxOf(b.open, b.close)); val yb = y(minOf(b.open, b.close))
            drawRect(c, Offset(x(i) - bw / 2, yt), Size(bw, (yb - yt).coerceAtLeast(1f)))
        }
        for (l in lines) path(l, ::x, ::y)
        val a = 5.dp.toPx()
        for (m in markers) {
            if (m.idx !in 0 until n) continue
            val px = x(m.idx)
            val p = Path()
            if (m.up) {
                val py = y(bars[m.idx].low) + 3.dp.toPx()
                p.moveTo(px, py); p.lineTo(px - a, py + a * 1.6f); p.lineTo(px + a, py + a * 1.6f)
            } else {
                val py = y(bars[m.idx].high) - 3.dp.toPx()
                p.moveTo(px, py); p.lineTo(px - a, py - a * 1.6f); p.lineTo(px + a, py - a * 1.6f)
            }
            p.close()
            drawPath(p, m.color)
        }
    }
}

/** 오실레이터 막대 (양수 빨강·음수 파랑) */
@Composable
fun HistChart(values: DoubleArray, modifier: Modifier = Modifier, fmt: (Double) -> String = { fmtNum(it, 1) }) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val n = values.size
        val finite = values.filter { !it.isNaN() }
        if (n < 2 || finite.isEmpty()) return@Canvas
        val m = finite.maxOf { kotlin.math.abs(it) }.takeIf { it > 0 } ?: 1.0
        val right = size.width - GUTTER.toPx()
        val step = right / n
        val mid = size.height / 2
        drawLine(grid, Offset(0f, mid), Offset(right, mid), 1f)
        values.forEachIndexed { i, v ->
            if (v.isNaN()) return@forEachIndexed
            val h = (v / m * (mid - 2.dp.toPx())).toFloat()
            val c = if (v >= 0) UpColor.copy(alpha = 0.55f) else DownColor.copy(alpha = 0.55f)
            drawRect(c, Offset(step * i + step * 0.15f, if (h >= 0) mid - h else mid), Size((step * 0.7f).coerceAtLeast(1f), kotlin.math.abs(h)))
        }
        values.lastOrNull { !it.isNaN() }?.let { last ->
            val t = measurer.measure(fmt(last), style.copy(color = if (last >= 0) UpColor else DownColor))
            drawText(t, topLeft = Offset(right + 4.dp.toPx(), mid - t.size.height / 2))
        }
    }
}

/** 선 패널 (예: CCI + 시그널, 기준선 ±100) */
@Composable
fun LinePanel(
    lines: List<Series>, modifier: Modifier = Modifier, hLines: List<Double> = emptyList(), fmt: (Double) -> String = { fmtNum(it, 0) },
    /** 첫 번째 선 위에 찍을 점 (인덱스, 색) — 예: 이격도 상향돌파 지점 */
    dots: List<Pair<Int, Color>> = emptyList(),
    /** 마지막 값 표시 */
    showLast: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val n = lines.maxOfOrNull { it.values.size } ?: 0
        val all = lines.flatMap { l -> l.values.filter { !it.isNaN() } } + hLines
        if (n < 2 || all.isEmpty()) return@Canvas
        var lo = all.min(); var hi = all.max()
        if (hi == lo) { hi += 1; lo -= 1 }
        val right = size.width - GUTTER.toPx()
        val step = right / n
        val top = 2.dp.toPx(); val bottom = size.height - 2.dp.toPx()
        fun x(i: Int) = step * (i + 0.5f)
        fun y(v: Double) = (bottom - (bottom - top) * ((v - lo) / (hi - lo))).toFloat()
        yAxis(measurer, style, grid, hLines, right, ::y, fmt)
        for (l in lines) path(l, ::x, ::y)
        lines.firstOrNull()?.let { l ->
            for ((i, c) in dots) {
                val v = l.values.getOrNull(i) ?: continue
                if (v.isNaN()) continue
                drawCircle(Color.White, 4.5.dp.toPx(), Offset(x(i), y(v)))
                drawCircle(c, 3.5.dp.toPx(), Offset(x(i), y(v)))
            }
            if (showLast) l.values.lastOrNull { !it.isNaN() }?.let { last ->
                val t = measurer.measure(fmt(last), style.copy(color = l.color, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                drawText(t, topLeft = Offset(right + 4.dp.toPx(), (y(last) - t.size.height / 2).coerceIn(0f, size.height - t.size.height)))
            }
        }
    }
}

private fun DrawScope.yAxis(m: TextMeasurer, style: TextStyle, grid: Color, ticks: List<Double>, right: Float, y: (Double) -> Float, fmt: (Double) -> String) {
    for (t in ticks) {
        drawLine(grid, Offset(0f, y(t)), Offset(right, y(t)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        val layout = m.measure(fmt(t), style)
        drawText(layout, topLeft = Offset(right + 4.dp.toPx(), y(t) - layout.size.height / 2))
    }
}

private fun DrawScope.xAxis(m: TextMeasurer, style: TextStyle, labels: List<Pair<Int, String>>, x: (Int) -> Float, right: Float, bottom: Float) {
    for ((i, label) in labels) {
        val layout = m.measure(label, style)
        val lx = (x(i) - layout.size.width / 2).coerceIn(0f, right - layout.size.width)
        drawText(layout, topLeft = Offset(lx, bottom + 2.dp.toPx()))
    }
}

private fun DrawScope.path(l: Series, x: (Int) -> Float, y: (Double) -> Float) {
    val p = Path()
    var started = false
    l.values.forEachIndexed { i, v ->
        if (v.isNaN()) { started = false; return@forEachIndexed }
        if (!started) { p.moveTo(x(i), y(v)); started = true } else p.lineTo(x(i), y(v))
    }
    drawPath(p, l.color, style = Stroke(width = l.width.dp.toPx(), pathEffect = if (l.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
}
