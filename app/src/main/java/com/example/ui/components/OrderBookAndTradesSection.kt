package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ContractSpec
import com.example.model.MarketTicker
import com.example.model.MarketTrade
import com.example.model.OrderBookLevel
import com.example.model.OrderBookSnapshot
import com.example.model.OrderSide
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAmanxColors

@Composable
fun OrderBookAndTradesSection(
    spec: ContractSpec,
    ticker: MarketTicker?,
    orderBook: OrderBookSnapshot?,
    recentTrades: List<MarketTrade>,
    availableGroupings: List<Double>,
    onSelectPrice: (Double) -> Unit,
    onSelectTickGrouping: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Order Book, 1 = Recent Trades
    var groupingMenuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.panelSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TabPill("Order Book", activeTab == 0, { activeTab = 0 }, "tab_order_book")
                    TabPill("Recent Trades", activeTab == 1, { activeTab = 1 }, "tab_recent_trades")
                }

                if (activeTab == 0 && orderBook != null) {
                    Box {
                        Surface(
                            modifier = Modifier.clickable { groupingMenuOpen = true },
                            shape = RoundedCornerShape(6.dp),
                            color = colors.elevatedSurface,
                            border = BorderStroke(1.dp, colors.borderSubtle)
                        ) {
                            Text(
                                text = "Tick ${Formatters.formatPrice(orderBook.tickGrouping, spec)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = groupingMenuOpen,
                            onDismissRequest = { groupingMenuOpen = false }
                        ) {
                            availableGroupings.forEach { g ->
                                DropdownMenuItem(
                                    text = { Text(Formatters.formatPrice(g, spec), fontFamily = JetBrainsMonoFontFamily) },
                                    onClick = {
                                        groupingMenuOpen = false
                                        onSelectTickGrouping(g)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (activeTab == 0) {
                if (orderBook == null) {
                    Text("Loading order book...", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                } else {
                    // Header
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                        Text("Price (${spec.quoteAsset})", style = MaterialTheme.typography.labelSmall, color = colors.textMuted, modifier = Modifier.weight(1.1f))
                        Text("Size (${spec.baseAsset})", style = MaterialTheme.typography.labelSmall, color = colors.textMuted, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                        Text("Total", style = MaterialTheme.typography.labelSmall, color = colors.textMuted, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                    }

                    // Asks (top 8 levels closest to spread)
                    val shownAsks = orderBook.asks.takeLast(8)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        shownAsks.forEach { lvl ->
                            OrderBookRow(
                                level = lvl,
                                spec = spec,
                                isAsk = true,
                                onClick = { onSelectPrice(lvl.price) }
                            )
                        }
                    }

                    // Mid / Mark / Spread Bar
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = colors.elevatedSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val lastPx = ticker?.lastPrice ?: orderBook.bestBid
                            val markPx = ticker?.markPrice ?: lastPx
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = Formatters.formatPrice(lastPx, spec),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Mark ${Formatters.formatPrice(markPx, spec)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = colors.markCyan
                                )
                            }
                            Text(
                                text = "Spread ${Formatters.formatPrice(orderBook.spread, spec)} (${"%.2f".format(orderBook.spreadPercent)}%)",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = colors.textSecondary
                            )
                        }
                    }

                    // Bids (top 8 levels closest to spread)
                    val shownBids = orderBook.bids.take(8)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        shownBids.forEach { lvl ->
                            OrderBookRow(
                                level = lvl,
                                spec = spec,
                                isAsk = false,
                                onClick = { onSelectPrice(lvl.price) }
                            )
                        }
                    }
                }
            } else {
                // Recent Market Trades Tape
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Text("Price (${spec.quoteAsset})", style = MaterialTheme.typography.labelSmall, color = colors.textMuted, modifier = Modifier.weight(1.1f))
                    Text("Size (${spec.baseAsset})", style = MaterialTheme.typography.labelSmall, color = colors.textMuted, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                    Text("Time", style = MaterialTheme.typography.labelSmall, color = colors.textMuted, modifier = Modifier.weight(0.9f), textAlign = TextAlign.End)
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    recentTrades.take(18).forEach { trade ->
                        val sideColor = if (trade.side == OrderSide.BUY) colors.bullGreen else colors.bearRed
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPrice(trade.price) }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = Formatters.formatPrice(trade.price, spec),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = sideColor,
                                modifier = Modifier.weight(1.1f)
                            )
                            Text(
                                text = Formatters.formatQty(trade.size, spec.qtyDecimals),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = colors.textPrimary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = Formatters.formatTime(trade.timestampMs),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = colors.textSecondary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean, onClick: () -> Unit, tag: String) {
    val colors = LocalAmanxColors.current
    Surface(
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) colors.elevatedSurface else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, colors.borderSubtle) else null
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun OrderBookRow(
    level: OrderBookLevel,
    spec: ContractSpec,
    isAsk: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalAmanxColors.current
    val textColor = if (isAsk) colors.bearRed else colors.bullGreen
    val barColor = if (isAsk) colors.bearRedBg else colors.bullGreenBg

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(level.depthRatio)
                .fillMaxHeight()
                .background(barColor, RoundedCornerShape(3.dp))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = Formatters.formatPrice(level.price, spec),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = textColor,
                modifier = Modifier.weight(1.1f)
            )
            Text(
                text = Formatters.formatQty(level.size, spec.qtyDecimals),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.5.sp,
                color = colors.textPrimary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = Formatters.formatQty(level.total, spec.qtyDecimals),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
