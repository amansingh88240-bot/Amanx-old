package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ContractSpec
import com.example.model.MarginMode
import com.example.model.Order
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.OrderType
import com.example.model.Position
import com.example.model.PositionMetrics
import com.example.model.PositionSide
import com.example.model.TradeFill
import com.example.model.TransactionType
import com.example.model.WalletTransaction
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAmanxColors

@Composable
fun PositionsAndOrdersSection(
    positions: List<PositionMetrics>,
    orders: List<Order>,
    trades: List<TradeFill>,
    transactions: List<WalletTransaction>,
    contractLookup: (String) -> ContractSpec,
    onSelectSymbol: (String) -> Unit,
    onClosePosition: (Position, Double, Boolean, Double?) -> Unit,
    onUpdateProtection: (Position, Double?, Double?, Double?) -> Unit,
    onAdjustMargin: (Position, Double) -> Unit,
    onModifyOrder: (Order, Double?, Double?, Double) -> Unit,
    onCancelOrder: (String) -> Unit,
    onCancelAllOrders: () -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    val openOrders = remember(orders) {
        orders.filter {
            val st = it.statusEnum()
            st == OrderStatus.OPEN || st == OrderStatus.PARTIALLY_FILLED
        }
    }
    val historyOrders = remember(orders) {
        orders.filter {
            val st = it.statusEnum()
            st != OrderStatus.OPEN && st != OrderStatus.PARTIALLY_FILLED
        }
    }

    var closeTarget by remember { mutableStateOf<PositionMetrics?>(null) }
    var protectionTarget by remember { mutableStateOf<PositionMetrics?>(null) }
    var marginTarget by remember { mutableStateOf<PositionMetrics?>(null) }
    var modifyOrderTarget by remember { mutableStateOf<Order?>(null) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.panelSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionTab("Positions (${positions.size})", selectedTab == 0) { selectedTab = 0 }
                SectionTab("Open Orders (${openOrders.size})", selectedTab == 1) { selectedTab = 1 }
                SectionTab("Order History (${historyOrders.size})", selectedTab == 2) { selectedTab = 2 }
                SectionTab("Fills (${trades.size})", selectedTab == 3) { selectedTab = 3 }
                SectionTab("Ledger (${transactions.size})", selectedTab == 4) { selectedTab = 4 }
            }

            when (selectedTab) {
                0 -> {
                    if (positions.isEmpty()) {
                        EmptyPortfolioPlaceholder(
                            "No Open Positions",
                            "Submit a Market, Limit, or Stop order in the ticket to open a simulated Long or Short derivatives position."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            positions.forEach { pm ->
                                PositionCard(
                                    metrics = pm,
                                    spec = contractLookup(pm.position.symbol),
                                    onSelectSymbol = { onSelectSymbol(pm.position.symbol) },
                                    onClickClose = { closeTarget = pm },
                                    onClickTpSl = { protectionTarget = pm },
                                    onClickAdjustMargin = { marginTarget = pm }
                                )
                            }
                        }
                    }
                }

                1 -> {
                    if (openOrders.isEmpty()) {
                        EmptyPortfolioPlaceholder(
                            "No Open Orders",
                            "Resting Limit, Stop Market, and Stop Limit orders appear here until triggered or cancelled."
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onCancelAllOrders,
                                modifier = Modifier.testTag("cancel_all_orders_button")
                            ) {
                                Text("Cancel All (${openOrders.size})", color = colors.bearRed, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            openOrders.forEach { ord ->
                                OpenOrderCard(
                                    order = ord,
                                    spec = contractLookup(ord.symbol),
                                    onModify = { modifyOrderTarget = ord },
                                    onCancel = { onCancelOrder(ord.id) }
                                )
                            }
                        }
                    }
                }

                2 -> {
                    if (historyOrders.isEmpty()) {
                        EmptyPortfolioPlaceholder("No Order History", "Filled, cancelled, and rejected orders are recorded here.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            historyOrders.take(50).forEach { ord ->
                                HistoryOrderCard(order = ord, spec = contractLookup(ord.symbol))
                            }
                        }
                    }
                }

                3 -> {
                    if (trades.isEmpty()) {
                        EmptyPortfolioPlaceholder("No Trade Fills", "Individual maker and taker executions appear here.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            trades.take(60).forEach { fill ->
                                TradeFillCard(fill = fill, spec = contractLookup(fill.symbol))
                            }
                        }
                    }
                }

                4 -> {
                    if (transactions.isEmpty()) {
                        EmptyPortfolioPlaceholder("No Wallet Transactions", "Deposits, fees, realized PnL, and funding settlements appear here.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            transactions.take(60).forEach { tx ->
                                TransactionCard(tx = tx)
                            }
                        }
                    }
                }
            }
        }
    }

    closeTarget?.let { target ->
        PartialCloseDialog(
            metrics = target,
            spec = contractLookup(target.position.symbol),
            onDismiss = { closeTarget = null },
            onConfirm = { qty, isLimit, limitPx ->
                onClosePosition(target.position, qty, isLimit, limitPx)
                closeTarget = null
            }
        )
    }

    protectionTarget?.let { target ->
        TpSlTrailingDialog(
            metrics = target,
            spec = contractLookup(target.position.symbol),
            onDismiss = { protectionTarget = null },
            onConfirm = { tp, sl, trailing ->
                onUpdateProtection(target.position, tp, sl, trailing)
                protectionTarget = null
            }
        )
    }

    marginTarget?.let { target ->
        AdjustIsolatedMarginDialog(
            metrics = target,
            spec = contractLookup(target.position.symbol),
            onDismiss = { marginTarget = null },
            onConfirm = { delta ->
                onAdjustMargin(target.position, delta)
                marginTarget = null
            }
        )
    }

    modifyOrderTarget?.let { ord ->
        ModifyOrderDialog(
            order = ord,
            spec = contractLookup(ord.symbol),
            onDismiss = { modifyOrderTarget = null },
            onConfirm = { lp, tp, qty ->
                onModifyOrder(ord, lp, tp, qty)
                modifyOrderTarget = null
            }
        )
    }
}

@Composable
private fun SectionTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAmanxColors.current
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) colors.markCyanBg else colors.elevatedSurface,
        border = BorderStroke(1.dp, if (selected) colors.markCyan else colors.borderSubtle)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.markCyan else colors.textSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun PositionCard(
    metrics: PositionMetrics,
    spec: ContractSpec,
    onSelectSymbol: () -> Unit,
    onClickClose: () -> Unit,
    onClickTpSl: () -> Unit,
    onClickAdjustMargin: () -> Unit
) {
    val colors = LocalAmanxColors.current
    val pos = metrics.position
    val isLong = pos.positionSideEnum() == PositionSide.LONG
    val sideColor = if (isLong) colors.bullGreen else colors.bearRed
    val pnlColor = if (metrics.unrealizedPnl >= 0.0) colors.bullGreen else colors.bearRed

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.elevatedSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable(onClick = onSelectSymbol)
                ) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (isLong) colors.bullGreenBg else colors.bearRedBg
                    ) {
                        Text(
                            text = pos.side,
                            style = MaterialTheme.typography.labelSmall,
                            color = sideColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = pos.symbol,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = colors.voidBg
                    ) {
                        Text(
                            text = "${pos.marginMode} ${pos.leverage}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.warningAmber,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = Formatters.formatUsdt(metrics.unrealizedPnl, showSign = true),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = pnlColor
                    )
                    Text(
                        text = "ROE ${Formatters.formatPercent(metrics.roePercent)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = pnlColor
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell("Size (${spec.baseAsset})", Formatters.formatQty(pos.size, spec.qtyDecimals), Modifier.weight(1f))
                MetricCell("Entry Price", Formatters.formatPrice(pos.entryPrice, spec), Modifier.weight(1f))
                MetricCell("Mark Price", Formatters.formatPrice(metrics.markPrice, spec), Modifier.weight(1f))
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell("Margin", Formatters.formatUsdt(metrics.effectiveMargin), Modifier.weight(1f))
                MetricCell("Margin Ratio", "${"%.2f".format(metrics.marginRatioPercent)}%", Modifier.weight(1f))
                MetricCell(
                    "Liq. Price",
                    if (metrics.effectiveLiqPrice > 0.0) Formatters.formatPrice(metrics.effectiveLiqPrice, spec) else "--",
                    Modifier.weight(1f),
                    valueColor = colors.warningAmber
                )
            }

            // Protection badges if set
            if (pos.takeProfitPrice != null || pos.stopLossPrice != null || pos.trailingStopPercent != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pos.takeProfitPrice?.let { tp ->
                        ProtectionTag("TP ${Formatters.formatPrice(tp, spec)}", colors.bullGreen)
                    }
                    pos.stopLossPrice?.let { sl ->
                        ProtectionTag("SL ${Formatters.formatPrice(sl, spec)}", colors.bearRed)
                    }
                    pos.trailingStopPercent?.let { ts ->
                        ProtectionTag("Trail ${"%.1f".format(ts)}% (WM ${Formatters.formatPrice(pos.trailingWaterMarkPrice ?: pos.entryPrice, spec)})", colors.markCyan)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onClickTpSl,
                    modifier = Modifier.weight(1f).height(36.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = colors.markCyan, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("TP/SL/Trail", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                }

                if (pos.marginModeEnum() == MarginMode.ISOLATED) {
                    OutlinedButton(
                        onClick = onClickAdjustMargin,
                        modifier = Modifier.weight(1f).height(36.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = colors.warningAmber, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Margin", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                    }
                }

                Button(
                    onClick = onClickClose,
                    modifier = Modifier.weight(1f).height(36.dp).testTag("close_position_btn_${pos.symbol}"),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.bearRedBg, contentColor = colors.bearRed),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Close", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ProtectionTag(text: String, color: Color) {
    val colors = LocalAmanxColors.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = colors.voidBg,
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color? = null) {
    val colors = LocalAmanxColors.current
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 12.sp,
            color = valueColor ?: colors.textPrimary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun OpenOrderCard(
    order: Order,
    spec: ContractSpec,
    onModify: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalAmanxColors.current
    val isBuy = order.sideEnum() == OrderSide.BUY
    val sideColor = if (isBuy) colors.bullGreen else colors.bearRed

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = colors.elevatedSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(order.symbol, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                    Text("${order.orderType} ${order.side}", style = MaterialTheme.typography.labelSmall, color = sideColor)
                    Text("${order.timeInForce}", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                    if (order.postOnly) Text("POST", style = MaterialTheme.typography.labelSmall, color = colors.markCyan)
                    if (order.reduceOnly) Text("REDUCE", style = MaterialTheme.typography.labelSmall, color = colors.warningAmber)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        modifier = Modifier.clickable(onClick = onModify),
                        shape = RoundedCornerShape(6.dp),
                        color = colors.markCyanBg
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Edit, contentDescription = "Modify order", tint = colors.markCyan, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Modify", style = MaterialTheme.typography.labelSmall, color = colors.markCyan)
                        }
                    }
                    Surface(
                        modifier = Modifier.clickable(onClick = onCancel),
                        shape = RoundedCornerShape(6.dp),
                        color = colors.bearRedBg
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel order", tint = colors.bearRed, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Cancel", style = MaterialTheme.typography.labelSmall, color = colors.bearRed)
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell("Qty", Formatters.formatQty(order.quantity, spec.qtyDecimals), Modifier.weight(1f))
                MetricCell(
                    "Limit",
                    order.limitPrice?.let { Formatters.formatPrice(it, spec) } ?: "Market",
                    Modifier.weight(1f)
                )
                MetricCell(
                    "Trigger",
                    order.triggerPrice?.let { Formatters.formatPrice(it, spec) } ?: "--",
                    Modifier.weight(1f)
                )
                MetricCell("Margin", Formatters.formatUsdt(order.frozenMargin), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HistoryOrderCard(order: Order, spec: ContractSpec) {
    val colors = LocalAmanxColors.current
    val statusColor = when (order.statusEnum()) {
        OrderStatus.FILLED -> colors.bullGreen
        OrderStatus.CANCELLED, OrderStatus.REJECTED -> colors.bearRed
        else -> colors.warningAmber
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = colors.elevatedSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${order.symbol} • ${order.orderType} ${order.side} (${order.timeInForce})",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(order.status, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "Filled ${Formatters.formatQty(order.filledQuantity, spec.qtyDecimals)} / ${Formatters.formatQty(order.quantity, spec.qtyDecimals)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                Text(
                    order.avgFillPrice?.let { "@ ${Formatters.formatPrice(it, spec)}" }
                        ?: order.limitPrice?.let { "Lmt ${Formatters.formatPrice(it, spec)}" } ?: "--",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textPrimary
                )
            }
            order.rejectReason?.let { reason ->
                Text(reason, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            }
        }
    }
}

@Composable
private fun TradeFillCard(fill: TradeFill, spec: ContractSpec) {
    val colors = LocalAmanxColors.current
    val pnlColor = if (fill.realizedPnl >= 0.0) colors.bullGreen else colors.bearRed
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = colors.elevatedSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${fill.symbol} ${fill.side} (${fill.liquidityRole})",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (fill.sideEnum() == OrderSide.BUY) colors.bullGreen else colors.bearRed,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    Formatters.formatDateTime(fill.createdAt?.toDate()?.time ?: System.currentTimeMillis()),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${Formatters.formatQty(fill.quantity, spec.qtyDecimals)} @ ${Formatters.formatPrice(fill.price, spec)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textPrimary
                )
                Text(
                    "Fee ${Formatters.formatUsdt(fill.fee)} • PnL ${Formatters.formatUsdt(fill.realizedPnl, showSign = true)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (fill.closingTrade) pnlColor else colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun TransactionCard(tx: WalletTransaction) {
    val colors = LocalAmanxColors.current
    val amtColor = if (tx.amount >= 0.0) colors.bullGreen else colors.bearRed
    val typeColor = when (tx.txTypeEnum()) {
        TransactionType.VIRTUAL_DEPOSIT -> colors.markCyan
        TransactionType.REALIZED_PNL -> amtColor
        TransactionType.FUNDING -> colors.warningAmber
        TransactionType.LIQUIDATION -> colors.bearRed
        else -> colors.textSecondary
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = colors.elevatedSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${tx.txType} • ${tx.symbol}", style = MaterialTheme.typography.labelMedium, color = typeColor, fontWeight = FontWeight.Bold)
                Text(
                    Formatters.formatUsdt(tx.amount, showSign = true),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    color = amtColor,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(tx.note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    Formatters.formatDateTime(tx.createdAt?.toDate()?.time ?: System.currentTimeMillis()),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
                Text("Bal ${Formatters.formatUsdt(tx.balanceAfter)}", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            }
        }
    }
}

@Composable
private fun EmptyPortfolioPlaceholder(title: String, body: String) {
    val colors = LocalAmanxColors.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
        Text(body, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
}

@Composable
private fun PartialCloseDialog(
    metrics: PositionMetrics,
    spec: ContractSpec,
    onDismiss: () -> Unit,
    onConfirm: (Double, Boolean, Double?) -> Unit
) {
    val colors = LocalAmanxColors.current
    val pos = metrics.position
    var qtyText by remember { mutableStateOf("%.4f".format(pos.size).trimEnd('0').trimEnd('.')) }
    var isLimit by remember { mutableStateOf(false) }
    var limitText by remember { mutableStateOf("%.${spec.priceDecimals}f".format(metrics.markPrice)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelSurface,
        title = { Text("Close ${pos.symbol} (${pos.side})", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { isLimit = false },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, if (!isLimit) colors.markCyan else colors.borderSubtle)
                    ) { Text("Market", color = if (!isLimit) colors.markCyan else colors.textSecondary) }
                    OutlinedButton(
                        onClick = { isLimit = true },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, if (isLimit) colors.markCyan else colors.borderSubtle)
                    ) { Text("Limit", color = if (isLimit) colors.markCyan else colors.textSecondary) }
                }

                if (isLimit) {
                    OutlinedTextField(
                        value = limitText,
                        onValueChange = { limitText = it },
                        label = { Text("Close Limit Price (USDT)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }

                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Close Quantity (Max ${Formatters.formatQty(pos.size, spec.qtyDecimals)})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25, 50, 75, 100).forEach { pct ->
                        OutlinedButton(
                            onClick = {
                                val q = pos.size * (pct / 100.0)
                                qtyText = "%.${spec.qtyDecimals}f".format(q)
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("$pct%", fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val q = qtyText.toDoubleOrNull() ?: 0.0
            val lp = limitText.toDoubleOrNull()
            Button(
                onClick = { onConfirm(q.coerceIn(0.0, pos.size), isLimit, lp) },
                enabled = q > 0.0 && (!isLimit || (lp != null && lp > 0.0)),
                colors = ButtonDefaults.buttonColors(containerColor = colors.bearRed, contentColor = Color.White)
            ) {
                Text("Confirm Close")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TpSlTrailingDialog(
    metrics: PositionMetrics,
    spec: ContractSpec,
    onDismiss: () -> Unit,
    onConfirm: (Double?, Double?, Double?) -> Unit
) {
    val colors = LocalAmanxColors.current
    val pos = metrics.position
    var tpText by remember { mutableStateOf(pos.takeProfitPrice?.let { "%.${spec.priceDecimals}f".format(it) } ?: "") }
    var slText by remember { mutableStateOf(pos.stopLossPrice?.let { "%.${spec.priceDecimals}f".format(it) } ?: "") }
    var trailText by remember { mutableStateOf(pos.trailingStopPercent?.let { "%.2f".format(it) } ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelSurface,
        title = { Text("TP / SL / Trailing Stop", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Mark: ${Formatters.formatPrice(metrics.markPrice, spec)} • Entry: ${Formatters.formatPrice(pos.entryPrice, spec)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                OutlinedTextField(
                    value = tpText,
                    onValueChange = { tpText = it },
                    label = { Text("Take Profit Price (blank to clear)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = slText,
                    onValueChange = { slText = it },
                    label = { Text("Stop Loss Price (blank to clear)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = trailText,
                    onValueChange = { trailText = it },
                    label = { Text("Trailing Stop Callback % (e.g. 1.5)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        tpText.toDoubleOrNull()?.takeIf { it > 0.0 },
                        slText.toDoubleOrNull()?.takeIf { it > 0.0 },
                        trailText.toDoubleOrNull()?.takeIf { it > 0.0 }
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.markCyan, contentColor = colors.voidBg)
            ) {
                Text("Save Protection")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AdjustIsolatedMarginDialog(
    metrics: PositionMetrics,
    spec: ContractSpec,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    val colors = LocalAmanxColors.current
    val pos = metrics.position
    var amountText by remember { mutableStateOf("500") }
    var isAdd by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelSurface,
        title = { Text("Adjust Isolated Margin", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Current Margin: ${Formatters.formatUsdt(pos.isolatedMargin)} • Liq: ${Formatters.formatPrice(metrics.effectiveLiqPrice, spec)}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { isAdd = true }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, if (isAdd) colors.bullGreen else colors.borderSubtle)) {
                        Text("+ Add", color = if (isAdd) colors.bullGreen else colors.textSecondary)
                    }
                    OutlinedButton(onClick = { isAdd = false }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, if (!isAdd) colors.bearRed else colors.borderSubtle)) {
                        Text("- Remove", color = if (!isAdd) colors.bearRed else colors.textSecondary)
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Margin Delta (USDT)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            val amt = amountText.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onConfirm(if (isAdd) amt else -amt) },
                enabled = amt > 0.0,
                colors = ButtonDefaults.buttonColors(containerColor = colors.markCyan, contentColor = colors.voidBg)
            ) { Text("Apply Margin") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ModifyOrderDialog(
    order: Order,
    spec: ContractSpec,
    onDismiss: () -> Unit,
    onConfirm: (Double?, Double?, Double) -> Unit
) {
    val colors = LocalAmanxColors.current
    var limitText by remember { mutableStateOf(order.limitPrice?.let { "%.${spec.priceDecimals}f".format(it) } ?: "") }
    var triggerText by remember { mutableStateOf(order.triggerPrice?.let { "%.${spec.priceDecimals}f".format(it) } ?: "") }
    var qtyText by remember { mutableStateOf("%.${spec.qtyDecimals}f".format(order.quantity)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelSurface,
        title = { Text("Modify ${order.symbol} Order", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (order.orderTypeEnum() == OrderType.STOP_MARKET || order.orderTypeEnum() == OrderType.STOP_LIMIT) {
                    OutlinedTextField(
                        value = triggerText,
                        onValueChange = { triggerText = it },
                        label = { Text("Trigger Price") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                if (order.orderTypeEnum() == OrderType.LIMIT || order.orderTypeEnum() == OrderType.STOP_LIMIT) {
                    OutlinedTextField(
                        value = limitText,
                        onValueChange = { limitText = it },
                        label = { Text("Limit Price") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Quantity (${spec.baseAsset})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            val q = qtyText.toDoubleOrNull() ?: 0.0
            Button(
                onClick = {
                    onConfirm(
                        limitText.toDoubleOrNull(),
                        triggerText.toDoubleOrNull(),
                        q
                    )
                },
                enabled = q > 0.0,
                colors = ButtonDefaults.buttonColors(containerColor = colors.markCyan, contentColor = colors.voidBg)
            ) { Text("Update Order") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
