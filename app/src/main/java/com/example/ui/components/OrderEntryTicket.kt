package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.example.model.AccountSummary
import com.example.model.ContractSpec
import com.example.model.MarginMode
import com.example.model.MarketTicker
import com.example.model.OrderSide
import com.example.model.OrderType
import com.example.model.OrderValidationResult
import com.example.model.TimeInForce
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAmanxColors
import com.example.ui.viewmodel.OrderTicketInput
import kotlin.math.roundToInt

@Composable
fun OrderEntryTicket(
    spec: ContractSpec,
    ticker: MarketTicker?,
    accountSummary: AccountSummary,
    ticket: OrderTicketInput,
    validation: OrderValidationResult,
    isSubmitting: Boolean,
    onUpdateTicket: ((OrderTicketInput) -> OrderTicketInput) -> Unit,
    onApplyPercent: (Int) -> Unit,
    onSubmitOrder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    var showLeverageDialog by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.panelSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Margin Mode + Leverage Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clickable {
                            val next = if (ticket.marginMode == MarginMode.ISOLATED) MarginMode.CROSS else MarginMode.ISOLATED
                            onUpdateTicket { it.copy(marginMode = next) }
                        }
                        .testTag("margin_mode_toggle"),
                    shape = RoundedCornerShape(8.dp),
                    color = colors.elevatedSurface,
                    border = BorderStroke(1.dp, colors.borderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Margin", style = MaterialTheme.typography.labelMedium, color = colors.textMuted)
                        Text(
                            text = ticket.marginMode.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.markCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clickable { showLeverageDialog = true }
                        .testTag("leverage_selector_button"),
                    shape = RoundedCornerShape(8.dp),
                    color = colors.elevatedSurface,
                    border = BorderStroke(1.dp, colors.markCyan.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Leverage", style = MaterialTheme.typography.labelMedium, color = colors.textMuted)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${ticket.leverage}x",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colors.warningAmber
                            )
                            Icon(Icons.Default.Tune, contentDescription = "Adjust leverage", tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Long / Short Segmented Control
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isBuy = ticket.side == OrderSide.BUY
                SideButton(
                    text = "Buy / Long",
                    selected = isBuy,
                    activeColor = colors.bullGreen,
                    onClick = { onUpdateTicket { it.copy(side = OrderSide.BUY) } },
                    modifier = Modifier.weight(1f).testTag("side_buy_button")
                )
                SideButton(
                    text = "Sell / Short",
                    selected = !isBuy,
                    activeColor = colors.bearRed,
                    onClick = { onUpdateTicket { it.copy(side = OrderSide.SELL) } },
                    modifier = Modifier.weight(1f).testTag("side_sell_button")
                )
            }

            // Order Types: Market, Limit, Stop Market, Stop Limit
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OrderTypeChip("Market", OrderType.MARKET, ticket.orderType) {
                    onUpdateTicket { it.copy(orderType = OrderType.MARKET, postOnly = false) }
                }
                OrderTypeChip("Limit", OrderType.LIMIT, ticket.orderType) {
                    val lastStr = ticker?.let { "%.${spec.priceDecimals}f".format(it.lastPrice) } ?: ""
                    onUpdateTicket {
                        it.copy(
                            orderType = OrderType.LIMIT,
                            limitPriceText = it.limitPriceText.ifBlank { lastStr }
                        )
                    }
                }
                OrderTypeChip("Stop Market", OrderType.STOP_MARKET, ticket.orderType) {
                    val markStr = ticker?.let { "%.${spec.priceDecimals}f".format(it.markPrice) } ?: ""
                    onUpdateTicket {
                        it.copy(
                            orderType = OrderType.STOP_MARKET,
                            triggerPriceText = it.triggerPriceText.ifBlank { markStr },
                            postOnly = false
                        )
                    }
                }
                OrderTypeChip("Stop Limit", OrderType.STOP_LIMIT, ticket.orderType) {
                    val lastStr = ticker?.let { "%.${spec.priceDecimals}f".format(it.lastPrice) } ?: ""
                    onUpdateTicket {
                        it.copy(
                            orderType = OrderType.STOP_LIMIT,
                            triggerPriceText = it.triggerPriceText.ifBlank { lastStr },
                            limitPriceText = it.limitPriceText.ifBlank { lastStr }
                        )
                    }
                }
            }

            // Trigger Price Input (for Stop Market / Stop Limit)
            if (ticket.orderType == OrderType.STOP_MARKET || ticket.orderType == OrderType.STOP_LIMIT) {
                NumericTicketField(
                    label = "Trigger Price (Mark)",
                    value = ticket.triggerPriceText,
                    suffix = spec.quoteAsset,
                    onValueChange = { txt -> onUpdateTicket { it.copy(triggerPriceText = txt) } },
                    quickActionLabel = "Mark",
                    onQuickAction = {
                        ticker?.let { tk ->
                            onUpdateTicket { it.copy(triggerPriceText = "%.${spec.priceDecimals}f".format(tk.markPrice)) }
                        }
                    },
                    testTag = "trigger_price_input"
                )
            }

            // Limit Price Input (for Limit / Stop Limit)
            if (ticket.orderType == OrderType.LIMIT || ticket.orderType == OrderType.STOP_LIMIT) {
                NumericTicketField(
                    label = "Limit Price",
                    value = ticket.limitPriceText,
                    suffix = spec.quoteAsset,
                    onValueChange = { txt -> onUpdateTicket { it.copy(limitPriceText = txt) } },
                    quickActionLabel = "Last",
                    onQuickAction = {
                        ticker?.let { tk ->
                            onUpdateTicket { it.copy(limitPriceText = "%.${spec.priceDecimals}f".format(tk.lastPrice)) }
                        }
                    },
                    testTag = "limit_price_input"
                )
            }

            // Quantity Input
            NumericTicketField(
                label = "Size (${spec.baseAsset})",
                value = ticket.quantityText,
                suffix = spec.baseAsset,
                onValueChange = { txt -> onUpdateTicket { it.copy(quantityText = txt) } },
                quickActionLabel = null,
                onQuickAction = {},
                testTag = "quantity_input"
            )

            // % Allocation Quick Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(25, 50, 75, 100).forEach { pct ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onApplyPercent(pct) }
                            .testTag("pct_btn_$pct"),
                        shape = RoundedCornerShape(6.dp),
                        color = colors.elevatedSurface,
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Text(
                            text = "$pct%",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(vertical = 6.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            // Order Settings: Post Only, Reduce Only, TIF (GTC / IOC / FOK)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ticket.orderType == OrderType.LIMIT || ticket.orderType == OrderType.STOP_LIMIT) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                onUpdateTicket { it.copy(postOnly = !it.postOnly) }
                            }
                        ) {
                            Checkbox(
                                checked = ticket.postOnly,
                                onCheckedChange = { checked -> onUpdateTicket { it.copy(postOnly = checked) } },
                                modifier = Modifier.size(20.dp),
                                colors = CheckboxDefaults.colors(checkedColor = colors.markCyan)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Post Only", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            onUpdateTicket { it.copy(reduceOnly = !it.reduceOnly) }
                        }
                    ) {
                        Checkbox(
                            checked = ticket.reduceOnly,
                            onCheckedChange = { checked -> onUpdateTicket { it.copy(reduceOnly = checked) } },
                            modifier = Modifier.size(20.dp),
                            colors = CheckboxDefaults.colors(checkedColor = colors.markCyan)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reduce Only", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    }
                }

                if (ticket.orderType == OrderType.LIMIT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TimeInForce.entries.forEach { tif ->
                            val selected = ticket.timeInForce == tif
                            Surface(
                                modifier = Modifier.clickable { onUpdateTicket { it.copy(timeInForce = tif) } },
                                shape = RoundedCornerShape(5.dp),
                                color = if (selected) colors.markCyanBg else colors.elevatedSurface,
                                border = BorderStroke(1.dp, if (selected) colors.markCyan else colors.borderSubtle)
                            ) {
                                Text(
                                    text = tif.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) colors.markCyan else colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            // TP / SL / Trailing Stop Expandable Row
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onUpdateTicket { it.copy(enableTpSl = !it.enableTpSl) } },
                shape = RoundedCornerShape(8.dp),
                color = colors.elevatedSurface,
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "TP / SL / Trailing Stop Protection",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (ticket.enableTpSl) colors.markCyan else colors.textSecondary
                    )
                    Icon(
                        imageVector = if (ticket.enableTpSl) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = ticket.enableTpSl) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumericTicketField(
                            label = "Take Profit",
                            value = ticket.takeProfitText,
                            suffix = "USDT",
                            onValueChange = { txt -> onUpdateTicket { it.copy(takeProfitText = txt) } },
                            quickActionLabel = null,
                            onQuickAction = {},
                            modifier = Modifier.weight(1f),
                            testTag = "tp_input"
                        )
                        NumericTicketField(
                            label = "Stop Loss",
                            value = ticket.stopLossText,
                            suffix = "USDT",
                            onValueChange = { txt -> onUpdateTicket { it.copy(stopLossText = txt) } },
                            quickActionLabel = null,
                            onQuickAction = {},
                            modifier = Modifier.weight(1f),
                            testTag = "sl_input"
                        )
                    }
                    NumericTicketField(
                        label = "Trailing Stop Callback (%)",
                        value = ticket.trailingStopText,
                        suffix = "%",
                        onValueChange = { txt -> onUpdateTicket { it.copy(trailingStopText = txt) } },
                        quickActionLabel = null,
                        onQuickAction = {},
                        testTag = "trailing_stop_input"
                    )
                }
            }

            // Pre-Trade Margin & Liquidation Summary
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = colors.voidBg,
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SummaryMetricRow("Available", Formatters.formatUsdt(accountSummary.availableBalance))
                    SummaryMetricRow("Order Margin", Formatters.formatUsdt(validation.requiredInitialMargin))
                    SummaryMetricRow("Notional Value", Formatters.formatUsdt(validation.notionalUsdt))
                    SummaryMetricRow("Sim. Fee", Formatters.formatUsdt(validation.estimatedFee))
                    SummaryMetricRow(
                        "Est. Liq. Price",
                        if (validation.estimatedLiquidationPrice > 0.0) Formatters.formatPrice(validation.estimatedLiquidationPrice, spec) else "--",
                        valueColor = colors.warningAmber
                    )
                }
            }

            if (!validation.valid && validation.errorMessage != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = colors.bearRedBg,
                    border = BorderStroke(1.dp, colors.bearRed.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = validation.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.bearRed,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            // Submit Button
            val isBuy = ticket.side == OrderSide.BUY
            val ctaColor = if (isBuy) colors.bullGreen else colors.bearRed
            Button(
                onClick = onSubmitOrder,
                enabled = !isSubmitting && validation.valid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("submit_order_button"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ctaColor,
                    contentColor = colors.voidBg,
                    disabledContainerColor = ctaColor.copy(alpha = 0.25f),
                    disabledContentColor = colors.textMuted
                )
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.voidBg, strokeWidth = 2.dp)
                } else {
                    Text(
                        text = "${if (isBuy) "Buy / Long" else "Sell / Short"} ${spec.baseAsset}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showLeverageDialog) {
        LeveragePickerDialog(
            currentLeverage = ticket.leverage,
            maxLeverage = spec.maxLeverage,
            onDismiss = { showLeverageDialog = false },
            onConfirm = { newLev ->
                onUpdateTicket { it.copy(leverage = newLev) }
                showLeverageDialog = false
            }
        )
    }
}

@Composable
private fun SideButton(
    text: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    Surface(
        modifier = modifier
            .height(40.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) activeColor.copy(alpha = 0.2f) else colors.elevatedSurface,
        border = BorderStroke(1.5.dp, if (selected) activeColor else colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) activeColor else colors.textSecondary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun OrderTypeChip(
    label: String,
    type: OrderType,
    selectedType: OrderType,
    onClick: () -> Unit
) {
    val colors = LocalAmanxColors.current
    val selected = type == selectedType
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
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
private fun NumericTicketField(
    label: String,
    value: String,
    suffix: String,
    onValueChange: (String) -> Unit,
    quickActionLabel: String?,
    onQuickAction: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = LocalAmanxColors.current
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val filtered = raw.filter { it.isDigit() || it == '.' }
            if (filtered.count { it == '.' } <= 1) onValueChange(filtered)
        },
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = JetBrainsMonoFontFamily,
            color = colors.textPrimary
        ),
        trailingIcon = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (quickActionLabel != null) {
                    Surface(
                        modifier = Modifier.clickable(onClick = onQuickAction),
                        shape = RoundedCornerShape(4.dp),
                        color = colors.markCyanBg
                    ) {
                        Text(
                            text = quickActionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.markCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(suffix, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.markCyan,
            unfocusedBorderColor = colors.borderSubtle,
            focusedContainerColor = colors.voidBg,
            unfocusedContainerColor = colors.voidBg,
            focusedLabelColor = colors.markCyan,
            unfocusedLabelColor = colors.textMuted
        ),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
private fun SummaryMetricRow(label: String, value: String, valueColor: Color? = null) {
    val colors = LocalAmanxColors.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Text(
            value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = valueColor ?: colors.textPrimary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun LeveragePickerDialog(
    currentLeverage: Int,
    maxLeverage: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val colors = LocalAmanxColors.current
    var sliderLev by remember { mutableIntStateOf(currentLeverage) }
    val presets = listOf(1, 5, 10, 25, 50, 75, 100).filter { it <= maxLeverage }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelSurface,
        title = { Text("Adjust Leverage (Max ${maxLeverage}x)", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "${sliderLev}x",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.warningAmber
                )
                Slider(
                    value = sliderLev.toFloat(),
                    onValueChange = { sliderLev = it.roundToInt().coerceIn(1, maxLeverage) },
                    valueRange = 1f..maxLeverage.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.warningAmber,
                        activeTrackColor = colors.warningAmber,
                        inactiveTrackColor = colors.borderSubtle
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { p ->
                        OutlinedButton(
                            onClick = { sliderLev = p },
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                            border = BorderStroke(1.dp, if (sliderLev == p) colors.warningAmber else colors.borderSubtle)
                        ) {
                            Text("${p}x", fontSize = 11.sp, color = if (sliderLev == p) colors.warningAmber else colors.textSecondary)
                        }
                    }
                }
                Text(
                    text = "Higher leverage narrows liquidation distance. Maintain sufficient margin to avoid simulated liquidation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(sliderLev) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.markCyan, contentColor = colors.voidBg)
            ) {
                Text("Confirm ${sliderLev}x")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) }
        }
    )
}
