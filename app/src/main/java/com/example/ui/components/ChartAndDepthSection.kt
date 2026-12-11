package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Candle
import com.example.model.ChartDrawing
import com.example.model.ChartTimeframe
import com.example.model.ContractSpec
import com.example.model.DrawingTool
import com.example.model.IndicatorType
import com.example.model.MarketTicker
import com.example.model.OrderBookSnapshot
import com.example.model.PositionMetrics
import com.example.model.TechnicalIndicatorData
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAmanxColors
import com.example.ui.viewmodel.ChartUiState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ChartAndDepthSection(
    spec: ContractSpec,
    ticker: MarketTicker?,
    candles: List<Candle>,
    indicators: TechnicalIndicatorData?,
    orderBook: OrderBookSnapshot?,
    positions: List<PositionMetrics>,
    chartState: ChartUiState,
    onSelectTimeframe: (ChartTimeframe) -> Unit,
    onToggleDepth: (Boolean) -> Unit,
    onToggleIndicator: (IndicatorType) -> Unit,
    onSelectDrawingTool: (DrawingTool) -> Unit,
    onChartTapForDrawing: (Int, Double) -> Unit,
    onUndoDrawing: () -> Unit,
    onClearDrawings: () -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onPanChart: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    var crosshairIndex by remember(spec.symbol, chartState.timeframe) { mutableStateOf<Int?>(null) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.panelSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Top bar: Chart vs Depth + Timeframes + Zoom/Pan
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ModeChip(
                        label = "Chart",
                        selected = !chartState.showDepthChart,
                        onClick = { onToggleDepth(false) },
                        tag = "chart_mode_tab"
                    )
                    ModeChip(
                        label = "Depth",
                        selected = chartState.showDepthChart,
                        onClick = { onToggleDepth(true) },
                        tag = "depth_mode_tab"
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    if (!chartState.showDepthChart) {
                        ChartTimeframe.entries.forEach { tf ->
                            ModeChip(
                                label = tf.label,
                                selected = chartState.timeframe == tf,
                                onClick = { onSelectTimeframe(tf) },
                                tag = "tf_${tf.name}"
                            )
                        }
                    }
                }

                if (!chartState.showDepthChart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onPanChart(8) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Pan left", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onPanChart(-8) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Pan right", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onAdjustZoom(-12) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "Zoom in", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onAdjustZoom(12) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Remove, contentDescription = "Zoom out", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (!chartState.showDepthChart) {
                // Indicators & Drawing Tools Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    IndicatorType.entries.forEach { ind ->
                        val active = ind in chartState.activeIndicators
                        SmallFilterPill(
                            text = ind.label,
                            selected = active,
                            accent = when (ind) {
                                IndicatorType.MA -> colors.warningAmber
                                IndicatorType.EMA -> colors.markCyan
                                IndicatorType.BOLL -> colors.indicatorViolet
                                IndicatorType.RSI -> colors.bullGreen
                                IndicatorType.MACD -> colors.bearRed
                                IndicatorType.VOL -> colors.textPrimary
                            },
                            onClick = { onToggleIndicator(ind) }
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    DrawingTool.entries.forEach { tool ->
                        SmallFilterPill(
                            text = tool.label,
                            selected = chartState.activeTool == tool,
                            accent = colors.markCyan,
                            onClick = { onSelectDrawingTool(tool) }
                        )
                    }
                    IconButton(onClick = onUndoDrawing, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo drawing", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onClearDrawings, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Clear drawings", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }

                // Active Drawing instruction or Crosshair OHLCV HUD
                val inspectedCandle = crosshairIndex?.let { candles.getOrNull(it) } ?: candles.lastOrNull()
                if (chartState.pendingStartPoint != null) {
                    Text(
                        text = "Tap a second point on the chart to complete ${chartState.activeTool.label}...",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.markCyan
                    )
                } else if (inspectedCandle != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isBull = inspectedCandle.close >= inspectedCandle.open
                        val ohlcColor = if (isBull) colors.bullGreen else colors.bearRed
                        HudValue("O", Formatters.formatPrice(inspectedCandle.open, spec), ohlcColor)
                        HudValue("H", Formatters.formatPrice(inspectedCandle.high, spec), ohlcColor)
                        HudValue("L", Formatters.formatPrice(inspectedCandle.low, spec), ohlcColor)
                        HudValue("C", Formatters.formatPrice(inspectedCandle.close, spec), ohlcColor)
                        HudValue("V", Formatters.formatQty(inspectedCandle.volume, spec.qtyDecimals), colors.textSecondary)
                        val idx = crosshairIndex ?: (candles.lastIndex)
                        if (IndicatorType.RSI in chartState.activeIndicators) {
                            indicators?.rsi14?.getOrNull(idx)?.let { rsi ->
                                HudValue("RSI", "%.1f".format(rsi), colors.bullGreen)
                            }
                        }
                        if (IndicatorType.MACD in chartState.activeIndicators) {
                            indicators?.macdLine?.getOrNull(idx)?.let { m ->
                                HudValue("MACD", "%.2f".format(m), colors.markCyan)
                            }
                        }
                    }
                }

                // Main Candlestick + Indicators + Drawings Canvas
                val showVol = IndicatorType.VOL in chartState.activeIndicators
                val showRsi = IndicatorType.RSI in chartState.activeIndicators
                val showMacd = IndicatorType.MACD in chartState.activeIndicators
                val extraPanes = (if (showVol) 1 else 0) + (if (showRsi) 1 else 0) + (if (showMacd) 1 else 0)
                val chartHeight = (240 + extraPanes * 48).dp

                CandlestickCanvasView(
                    spec = spec,
                    ticker = ticker,
                    candles = candles,
                    indicators = indicators,
                    positions = positions.filter { it.position.symbol == spec.symbol },
                    chartState = chartState,
                    crosshairIndex = crosshairIndex,
                    onCrosshairChange = { crosshairIndex = it },
                    onTapDrawing = onChartTapForDrawing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight)
                        .testTag("candlestick_chart_canvas")
                )
            } else {
                // Market Depth Chart View
                DepthChartCanvasView(
                    spec = spec,
                    orderBook = orderBook,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .testTag("market_depth_canvas")
                )
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit, tag: String) {
    val colors = LocalAmanxColors.current
    Surface(
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) colors.markCyanBg else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, colors.markCyan.copy(alpha = 0.6f)) else null
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.markCyan else colors.textSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun SmallFilterPill(text: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val colors = LocalAmanxColors.current
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else colors.elevatedSurface,
        border = BorderStroke(1.dp, if (selected) accent.copy(alpha = 0.7f) else colors.borderSubtle)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accent else colors.textSecondary,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun HudValue(label: String, value: String, valueColor: Color) {
    val colors = LocalAmanxColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Text(value, style = MaterialTheme.typography.labelSmall, color = valueColor, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CandlestickCanvasView(
    spec: ContractSpec,
    ticker: MarketTicker?,
    candles: List<Candle>,
    indicators: TechnicalIndicatorData?,
    positions: List<PositionMetrics>,
    chartState: ChartUiState,
    crosshairIndex: Int?,
    onCrosshairChange: (Int?) -> Unit,
    onTapDrawing: (Int, Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    val textMeasurer = rememberTextMeasurer()

    if (candles.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("Loading market candles...", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    val total = candles.size
    val visibleCount = chartState.zoomCount.coerceIn(10, total)
    val endIdx = (total - chartState.scrollOffset).coerceIn(visibleCount, total)
    val startIdx = (endIdx - visibleCount).coerceAtLeast(0)
    val visible = candles.subList(startIdx, endIdx)

    val showVol = IndicatorType.VOL in chartState.activeIndicators
    val showRsi = IndicatorType.RSI in chartState.activeIndicators
    val showMacd = IndicatorType.MACD in chartState.activeIndicators

    val labelStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = 9.sp,
        color = colors.textMuted
    )

    var minPrice = visible.minOf { it.low }
    var maxPrice = visible.maxOf { it.high }
    if (IndicatorType.BOLL in chartState.activeIndicators && indicators != null) {
        for (i in startIdx until endIdx) {
            indicators.bollUpper.getOrNull(i)?.let { maxPrice = max(maxPrice, it) }
            indicators.bollLower.getOrNull(i)?.let { minPrice = min(minPrice, it) }
        }
    }
    val pad = (maxPrice - minPrice).coerceAtLeast(spec.tickSize * 4) * 0.08
    minPrice -= pad
    maxPrice += pad
    val priceRange = (maxPrice - minPrice).coerceAtLeast(1e-9)

    val rightAxisWidthPx = 110f

    Canvas(
        modifier = modifier
            .background(colors.voidBg, RoundedCornerShape(10.dp))
            .pointerInput(startIdx, endIdx, minPrice, maxPrice, chartState.activeTool) {
                detectTapGestures { offset ->
                    val chartW = (size.width - rightAxisWidthPx).coerceAtLeast(1f)
                    val subCount = (if (showVol) 1 else 0) + (if (showRsi) 1 else 0) + (if (showMacd) 1 else 0)
                    val subPaneTotalH = subCount * (size.height * 0.16f)
                    val mainH = (size.height - subPaneTotalH).coerceAtLeast(1f)
                    if (offset.x <= chartW && offset.y <= mainH) {
                        val relIdx = ((offset.x / chartW) * visible.size).toInt().coerceIn(0, visible.lastIndex)
                        val globalIdx = startIdx + relIdx
                        val tappedPrice = maxPrice - (offset.y / mainH) * priceRange
                        if (chartState.activeTool == DrawingTool.CROSSHAIR) {
                            onCrosshairChange(if (crosshairIndex == globalIdx) null else globalIdx)
                        } else {
                            onTapDrawing(globalIdx, PaperTradingCalculatorShim.roundToTick(tappedPrice, spec.tickSize))
                        }
                    }
                }
            }
            .pointerInput(startIdx, endIdx, chartState.activeTool) {
                if (chartState.activeTool == DrawingTool.CROSSHAIR) {
                    detectDragGestures(
                        onDragEnd = { },
                        onDrag = { change, _ ->
                            val chartW = (size.width - rightAxisWidthPx).coerceAtLeast(1f)
                            val relIdx = ((change.position.x / chartW) * visible.size).toInt().coerceIn(0, visible.lastIndex)
                            onCrosshairChange(startIdx + relIdx)
                        }
                    )
                }
            }
    ) {
        val chartW = (size.width - rightAxisWidthPx).coerceAtLeast(1f)
        val totalH = size.height
        val subUnitH = totalH * 0.15f
        val subCount = (if (showVol) 1 else 0) + (if (showRsi) 1 else 0) + (if (showMacd) 1 else 0)
        val mainH = (totalH - subCount * subUnitH).coerceAtLeast(80f)

        fun priceToY(p: Double): Float = ((maxPrice - p) / priceRange * mainH).toFloat()
        fun globalIdxToX(globalIdx: Int): Float {
            val step = chartW / visible.size.toFloat()
            return (globalIdx - startIdx + 0.5f) * step
        }

        // 1. Grid lines & right price labels
        val gridRows = 4
        for (r in 0..gridRows) {
            val y = (mainH / gridRows) * r
            drawLine(colors.borderSubtle.copy(alpha = 0.45f), Offset(0f, y), Offset(chartW, y), strokeWidth = 1f)
            val p = maxPrice - (priceRange / gridRows) * r
            drawText(
                textMeasurer = textMeasurer,
                text = Formatters.formatPrice(p, spec),
                style = labelStyle,
                topLeft = Offset(chartW + 6f, (y - 6f).coerceIn(2f, mainH - 16f))
            )
        }
        drawLine(colors.borderSubtle, Offset(chartW, 0f), Offset(chartW, totalH), strokeWidth = 1f)

        // 2. Bollinger Bands shaded fill + lines
        if (IndicatorType.BOLL in chartState.activeIndicators && indicators != null) {
            drawIndicatorLine(indicators.bollUpper, startIdx, endIdx, colors.indicatorViolet.copy(alpha = 0.7f), ::globalIdxToX, ::priceToY)
            drawIndicatorLine(indicators.bollMid, startIdx, endIdx, colors.indicatorViolet.copy(alpha = 0.45f), ::globalIdxToX, ::priceToY)
            drawIndicatorLine(indicators.bollLower, startIdx, endIdx, colors.indicatorViolet.copy(alpha = 0.7f), ::globalIdxToX, ::priceToY)
        }

        // 3. Candlesticks
        val slotW = chartW / visible.size.toFloat()
        val bodyW = (slotW * 0.64f).coerceIn(2f, 16f)
        visible.forEachIndexed { localIdx, c ->
            val xCenter = (localIdx + 0.5f) * slotW
            val isBull = c.close >= c.open
            val cColor = if (isBull) colors.bullGreen else colors.bearRed
            val yHigh = priceToY(c.high)
            val yLow = priceToY(c.low)
            val yOpen = priceToY(c.open)
            val yClose = priceToY(c.close)

            drawLine(cColor, Offset(xCenter, yHigh), Offset(xCenter, yLow), strokeWidth = 1.6f)
            val top = min(yOpen, yClose)
            val height = max(2f, abs(yClose - yOpen))
            drawRect(
                color = cColor,
                topLeft = Offset(xCenter - bodyW / 2f, top),
                size = Size(bodyW, height)
            )
        }

        // 4. MA & EMA overlays
        if (IndicatorType.MA in chartState.activeIndicators && indicators != null) {
            drawIndicatorLine(indicators.ma7, startIdx, endIdx, colors.warningAmber, ::globalIdxToX, ::priceToY)
            drawIndicatorLine(indicators.ma25, startIdx, endIdx, colors.indicatorViolet, ::globalIdxToX, ::priceToY)
        }
        if (IndicatorType.EMA in chartState.activeIndicators && indicators != null) {
            drawIndicatorLine(indicators.ema12, startIdx, endIdx, colors.markCyan, ::globalIdxToX, ::priceToY)
            drawIndicatorLine(indicators.ema26, startIdx, endIdx, Color(0xFFFF7043), ::globalIdxToX, ::priceToY)
        }

        // 5. User Drawings (Trendlines, H-Rays, Fib Retracements)
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
        chartState.drawings.filter { it.symbol == spec.symbol }.forEach { d ->
            when (d.tool) {
                DrawingTool.HORIZONTAL_LINE -> {
                    val y = priceToY(d.startPrice)
                    if (y in 0f..mainH) {
                        drawLine(colors.markCyan, Offset(0f, y), Offset(chartW, y), strokeWidth = 2f, pathEffect = dashEffect)
                        drawText(
                            textMeasurer = textMeasurer,
                            text = "H ${Formatters.formatPrice(d.startPrice, spec)}",
                            style = labelStyle.copy(color = colors.markCyan),
                            topLeft = Offset(6f, (y - 14f).coerceAtLeast(2f))
                        )
                    }
                }
                DrawingTool.TRENDLINE -> {
                    val x1 = globalIdxToX(d.startIndex)
                    val y1 = priceToY(d.startPrice)
                    val x2 = globalIdxToX(d.endIndex)
                    val y2 = priceToY(d.endPrice)
                    drawLine(colors.warningAmber, Offset(x1, y1), Offset(x2, y2), strokeWidth = 2.5f)
                    drawCircle(colors.warningAmber, 4f, Offset(x1, y1))
                    drawCircle(colors.warningAmber, 4f, Offset(x2, y2))
                }
                DrawingTool.FIB_RETRACEMENT -> {
                    val fibRatios = listOf(0.0, 0.236, 0.382, 0.5, 0.618, 0.786, 1.0)
                    val diff = d.endPrice - d.startPrice
                    val xLeft = min(globalIdxToX(d.startIndex), globalIdxToX(d.endIndex)).coerceIn(0f, chartW)
                    val xRight = max(globalIdxToX(d.startIndex), globalIdxToX(d.endIndex)).coerceIn(xLeft + 40f, chartW)
                    fibRatios.forEach { r ->
                        val levelPrice = d.endPrice - diff * r
                        val y = priceToY(levelPrice)
                        if (y in 0f..mainH) {
                            drawLine(
                                colors.indicatorViolet.copy(alpha = 0.8f),
                                Offset(xLeft, y),
                                Offset(xRight, y),
                                strokeWidth = 1.5f,
                                pathEffect = dashEffect
                            )
                            drawText(
                                textMeasurer = textMeasurer,
                                text = "${"%.1f".format(r * 100)}%",
                                style = labelStyle.copy(color = colors.indicatorViolet),
                                topLeft = Offset(xLeft + 4f, (y - 12f).coerceAtLeast(2f))
                            )
                        }
                    }
                }
                DrawingTool.CROSSHAIR -> Unit
            }
        }

        // 6. Active Position Entry / Liq / TP / SL lines + Mark & Last price lines
        positions.forEach { pm ->
            val pos = pm.position
            val yEntry = priceToY(pos.entryPrice)
            if (yEntry in 0f..mainH) {
                drawLine(colors.bullGreen, Offset(0f, yEntry), Offset(chartW, yEntry), strokeWidth = 1.5f, pathEffect = dashEffect)
                drawText(textMeasurer = textMeasurer, text = "ENTRY", style = labelStyle.copy(color = colors.bullGreen), topLeft = Offset(6f, (yEntry - 13f).coerceAtLeast(2f)))
            }
            if (pm.effectiveLiqPrice > 0.0) {
                val yLiq = priceToY(pm.effectiveLiqPrice)
                if (yLiq in 0f..mainH) {
                    drawLine(colors.bearRed, Offset(0f, yLiq), Offset(chartW, yLiq), strokeWidth = 1.5f, pathEffect = dashEffect)
                    drawText(textMeasurer = textMeasurer, text = "LIQ", style = labelStyle.copy(color = colors.bearRed), topLeft = Offset(6f, (yLiq - 13f).coerceAtLeast(2f)))
                }
            }
            pos.takeProfitPrice?.let { tp ->
                val yTp = priceToY(tp)
                if (yTp in 0f..mainH) {
                    drawLine(colors.bullGreen.copy(alpha = 0.7f), Offset(0f, yTp), Offset(chartW, yTp), strokeWidth = 1.2f, pathEffect = dashEffect)
                }
            }
            pos.stopLossPrice?.let { sl ->
                val ySl = priceToY(sl)
                if (ySl in 0f..mainH) {
                    drawLine(colors.warningAmber.copy(alpha = 0.8f), Offset(0f, ySl), Offset(chartW, ySl), strokeWidth = 1.2f, pathEffect = dashEffect)
                }
            }
        }

        ticker?.let { tk ->
            val yLast = priceToY(tk.lastPrice).coerceIn(4f, mainH - 16f)
            drawLine(colors.markCyan, Offset(0f, yLast), Offset(chartW, yLast), strokeWidth = 1.4f, pathEffect = dashEffect)
            drawRect(colors.markCyan, Offset(chartW + 2f, yLast - 9f), Size(rightAxisWidthPx - 4f, 18f))
            drawText(
                textMeasurer = textMeasurer,
                text = Formatters.formatPrice(tk.lastPrice, spec),
                style = labelStyle.copy(color = colors.voidBg, fontWeight = FontWeight.Bold),
                topLeft = Offset(chartW + 6f, yLast - 6f)
            )
        }

        // 7. Crosshair overlay
        crosshairIndex?.let { gIdx ->
            if (gIdx in startIdx until endIdx) {
                val x = globalIdxToX(gIdx)
                val y = priceToY(candles[gIdx].close).coerceIn(0f, mainH)
                drawLine(colors.textSecondary.copy(alpha = 0.65f), Offset(x, 0f), Offset(x, mainH), strokeWidth = 1f, pathEffect = dashEffect)
                drawLine(colors.textSecondary.copy(alpha = 0.65f), Offset(0f, y), Offset(chartW, y), strokeWidth = 1f, pathEffect = dashEffect)
                drawCircle(colors.textPrimary, 4f, Offset(x, y))
            }
        }

        // 8. Sub-panes (VOL, RSI, MACD)
        var currentTop = mainH
        if (showVol) {
            drawLine(colors.borderSubtle, Offset(0f, currentTop), Offset(chartW, currentTop), strokeWidth = 1f)
            val maxVol = visible.maxOfOrNull { it.volume }?.coerceAtLeast(1e-9) ?: 1.0
            visible.forEachIndexed { i, c ->
                val xCenter = (i + 0.5f) * slotW
                val h = ((c.volume / maxVol) * (subUnitH - 8f)).toFloat()
                val vColor = if (c.close >= c.open) colors.bullGreen.copy(alpha = 0.55f) else colors.bearRed.copy(alpha = 0.55f)
                drawRect(vColor, Offset(xCenter - bodyW / 2f, currentTop + subUnitH - h), Size(bodyW, h))
            }
            drawText(textMeasurer = textMeasurer, text = "VOL", style = labelStyle, topLeft = Offset(4f, currentTop + 2f))
            currentTop += subUnitH
        }

        if (showRsi && indicators != null) {
            drawLine(colors.borderSubtle, Offset(0f, currentTop), Offset(chartW, currentTop), strokeWidth = 1f)
            val y70 = currentTop + subUnitH * 0.3f
            val y30 = currentTop + subUnitH * 0.7f
            drawLine(colors.bearRed.copy(alpha = 0.35f), Offset(0f, y70), Offset(chartW, y70), strokeWidth = 1f, pathEffect = dashEffect)
            drawLine(colors.bullGreen.copy(alpha = 0.35f), Offset(0f, y30), Offset(chartW, y30), strokeWidth = 1f, pathEffect = dashEffect)
            drawIndicatorLine(
                indicators.rsi14, startIdx, endIdx, colors.bullGreen,
                ::globalIdxToX
            ) { v -> (currentTop + subUnitH - (v / 100.0) * subUnitH).toFloat() }
            drawText(textMeasurer = textMeasurer, text = "RSI(14)", style = labelStyle.copy(color = colors.bullGreen), topLeft = Offset(4f, currentTop + 2f))
            currentTop += subUnitH
        }

        if (showMacd && indicators != null) {
            drawLine(colors.borderSubtle, Offset(0f, currentTop), Offset(chartW, currentTop), strokeWidth = 1f)
            val visibleMacd = (startIdx until endIdx).mapNotNull { indicators.macdLine.getOrNull(it) } +
                (startIdx until endIdx).mapNotNull { indicators.macdSignal.getOrNull(it) }
            val maxAbs = visibleMacd.maxOfOrNull { abs(it) }?.coerceAtLeast(1e-6) ?: 1.0
            val midY = currentTop + subUnitH / 2f
            drawLine(colors.borderSubtle.copy(alpha = 0.5f), Offset(0f, midY), Offset(chartW, midY), strokeWidth = 1f)
            for (i in startIdx until endIdx) {
                val hVal = indicators.macdHist.getOrNull(i) ?: continue
                val xCenter = globalIdxToX(i)
                val barH = ((abs(hVal) / maxAbs) * (subUnitH * 0.42f)).toFloat()
                val topY = if (hVal >= 0) midY - barH else midY
                val hColor = if (hVal >= 0) colors.bullGreen.copy(alpha = 0.6f) else colors.bearRed.copy(alpha = 0.6f)
                drawRect(hColor, Offset(xCenter - bodyW / 2f, topY), Size(bodyW, barH))
            }
            drawIndicatorLine(
                indicators.macdLine, startIdx, endIdx, colors.markCyan,
                ::globalIdxToX
            ) { v -> (midY - (v / maxAbs) * (subUnitH * 0.42f)).toFloat() }
            drawIndicatorLine(
                indicators.macdSignal, startIdx, endIdx, colors.warningAmber,
                ::globalIdxToX
            ) { v -> (midY - (v / maxAbs) * (subUnitH * 0.42f)).toFloat() }
            drawText(textMeasurer = textMeasurer, text = "MACD", style = labelStyle.copy(color = colors.markCyan), topLeft = Offset(4f, currentTop + 2f))
        }
    }
}

private fun DrawScope.drawIndicatorLine(
    series: List<Double?>,
    startIdx: Int,
    endIdx: Int,
    color: Color,
    idxToX: (Int) -> Float,
    valToY: (Double) -> Float
) {
    val path = Path()
    var started = false
    for (i in startIdx until endIdx) {
        val v = series.getOrNull(i)
        if (v == null) {
            started = false
            continue
        }
        val x = idxToX(i)
        val y = valToY(v)
        if (!started) {
            path.moveTo(x, y)
            started = true
        } else {
            path.lineTo(x, y)
        }
    }
    if (started) {
        drawPath(path, color, style = Stroke(width = 2.2f))
    }
}

@Composable
private fun DepthChartCanvasView(
    spec: ContractSpec,
    orderBook: OrderBookSnapshot?,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    val textMeasurer = rememberTextMeasurer()

    if (orderBook == null || orderBook.bids.isEmpty() || orderBook.asks.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("Loading market depth...", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    val bids = orderBook.bids.sortedBy { it.price } // low -> high (closest to mid at right)
    val asks = orderBook.asks.sortedBy { it.price } // low -> high (closest to mid at left)
    val maxCum = max(bids.maxOf { it.total }, asks.maxOf { it.total }).coerceAtLeast(1e-6)
    val minPrice = bids.first().price
    val maxPrice = asks.last().price
    val priceSpan = (maxPrice - minPrice).coerceAtLeast(1e-9)

    val labelStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = 9.sp,
        color = colors.textMuted
    )

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Bid Depth: ${Formatters.formatQty(orderBook.bids.last().total, spec.qtyDecimals)} ${spec.baseAsset}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.bullGreen
            )
            Text(
                "Spread: ${Formatters.formatPrice(orderBook.spread, spec)} (${"%.3f".format(orderBook.spreadPercent)}%)",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            Text(
                "Ask Depth: ${Formatters.formatQty(orderBook.asks.first().total, spec.qtyDecimals)} ${spec.baseAsset}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.bearRed
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.voidBg, RoundedCornerShape(10.dp))
                .padding(8.dp)
        ) {
            val w = size.width
            val h = size.height - 20f

            fun pxToX(p: Double): Float = (((p - minPrice) / priceSpan) * w).toFloat().coerceIn(0f, w)
            fun totToY(t: Double): Float = (h - (t / maxCum) * (h * 0.9f)).toFloat()

            // Bids cumulative area (from bestBid outward to minPrice)
            val bidSortedDesc = orderBook.bids.sortedByDescending { it.price }
            val bidLine = Path()
            val bidFill = Path()
            bidSortedDesc.forEachIndexed { idx, lvl ->
                val x = pxToX(lvl.price)
                val y = totToY(lvl.total)
                if (idx == 0) {
                    bidLine.moveTo(x, y)
                    bidFill.moveTo(x, h)
                    bidFill.lineTo(x, y)
                } else {
                    bidLine.lineTo(x, y)
                    bidFill.lineTo(x, y)
                }
            }
            bidFill.lineTo(pxToX(bidSortedDesc.last().price), h)
            bidFill.close()
            drawPath(bidFill, colors.bullGreen.copy(alpha = 0.22f))
            drawPath(bidLine, colors.bullGreen, style = Stroke(width = 3f))

            // Asks cumulative area (from bestAsk outward to maxPrice)
            val askSortedAsc = orderBook.asks.sortedBy { it.price }
            val askLine = Path()
            val askFill = Path()
            askSortedAsc.forEachIndexed { idx, lvl ->
                val x = pxToX(lvl.price)
                val y = totToY(lvl.total)
                if (idx == 0) {
                    askLine.moveTo(x, y)
                    askFill.moveTo(x, h)
                    askFill.lineTo(x, y)
                } else {
                    askLine.lineTo(x, y)
                    askFill.lineTo(x, y)
                }
            }
            askFill.lineTo(pxToX(askSortedAsc.last().price), h)
            askFill.close()
            drawPath(askFill, colors.bearRed.copy(alpha = 0.22f))
            drawPath(askLine, colors.bearRed, style = Stroke(width = 3f))

            // Axis labels
            drawText(textMeasurer = textMeasurer, text = Formatters.formatPrice(minPrice, spec), style = labelStyle, topLeft = Offset(4f, h + 4f))
            val midPx = (orderBook.bestBid + orderBook.bestAsk) / 2.0
            drawText(textMeasurer = textMeasurer, text = Formatters.formatPrice(midPx, spec), style = labelStyle.copy(color = colors.markCyan), topLeft = Offset((w / 2f) - 24f, h + 4f))
            drawText(textMeasurer = textMeasurer, text = Formatters.formatPrice(maxPrice, spec), style = labelStyle, topLeft = Offset((w - 64f).coerceAtLeast(0f), h + 4f))
        }
    }
}

private object PaperTradingCalculatorShim {
    fun roundToTick(v: Double, t: Double): Double {
        if (t <= 0.0) return v
        return (v / t).roundToInt() * t
    }
}
