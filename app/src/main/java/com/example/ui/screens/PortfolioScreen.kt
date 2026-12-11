package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AccountSummary
import com.example.model.PortfolioAnalytics
import com.example.model.UserAccount
import com.example.ui.components.Formatters
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAmanxColors
import kotlin.math.max

@Composable
fun PortfolioScreen(
    account: UserAccount,
    summary: AccountSummary,
    analytics: PortfolioAnalytics,
    fundingCountdownSeconds: Long,
    onSimulateFunding: () -> Unit,
    onTopUpVirtualFunds: () -> Unit,
    onResetAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Virtual Balance & Margin Health Header Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.panelSurface,
            border = BorderStroke(1.dp, colors.borderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("TOTAL EQUITY (VIRTUAL USDT)", style = MaterialTheme.typography.labelMedium, color = colors.textMuted)
                        Text(
                            text = Formatters.formatUsdt(summary.totalEquity),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.warningAmberBg,
                        border = BorderStroke(1.dp, colors.warningAmber.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "PAPER SIM",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.warningAmber,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard("Wallet Balance", Formatters.formatUsdt(summary.walletBalance), colors.textPrimary, Modifier.weight(1f))
                    BalanceMiniCard("Available Margin", Formatters.formatUsdt(summary.availableBalance), colors.bullGreen, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard("Used Margin", Formatters.formatUsdt(summary.usedMargin), colors.markCyan, Modifier.weight(1f))
                    BalanceMiniCard("Maint. Margin", Formatters.formatUsdt(summary.maintenanceMargin), colors.warningAmber, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard(
                        "Unrealized PnL",
                        Formatters.formatUsdt(summary.totalUnrealizedPnl, showSign = true),
                        if (summary.totalUnrealizedPnl >= 0) colors.bullGreen else colors.bearRed,
                        Modifier.weight(1f)
                    )
                    BalanceMiniCard(
                        "Realized PnL",
                        Formatters.formatUsdt(account.realizedPnlTotal, showSign = true),
                        if (account.realizedPnlTotal >= 0) colors.bullGreen else colors.bearRed,
                        Modifier.weight(1f)
                    )
                }

                // Margin Ratio Meter
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Account Margin Ratio", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        val mr = summary.marginRatioPercent
                        val mrColor = when {
                            mr > 70 -> colors.bearRed
                            mr > 40 -> colors.warningAmber
                            else -> colors.bullGreen
                        }
                        Text("${"%.2f".format(mr)}%", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = mrColor, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { (summary.marginRatioPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = when {
                            summary.marginRatioPercent > 70 -> colors.bearRed
                            summary.marginRatioPercent > 40 -> colors.warningAmber
                            else -> colors.bullGreen
                        },
                        trackColor = colors.voidBg
                    )
                }

                // Virtual Account Controls
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSimulateFunding,
                        modifier = Modifier.weight(1f).testTag("simulate_funding_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.elevatedSurface, contentColor = colors.warningAmber),
                        border = BorderStroke(1.dp, colors.warningAmber.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sim Funding (${Formatters.formatCountdown(fundingCountdownSeconds)})", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onTopUpVirtualFunds,
                        modifier = Modifier.weight(1f).testTag("topup_virtual_button"),
                        border = BorderStroke(1.dp, colors.markCyan),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = colors.markCyan, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("+$25K Virtual", style = MaterialTheme.typography.labelMedium, color = colors.markCyan)
                    }
                    OutlinedButton(
                        onClick = onResetAccount,
                        modifier = Modifier.weight(1f).testTag("reset_account_button"),
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset $100K", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                    }
                }
            }
        }

        // Equity Curve Chart
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.panelSurface,
            border = BorderStroke(1.dp, colors.borderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Account Equity Curve", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                EquityCurveCanvas(
                    points = analytics.equityCurve,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .background(colors.voidBg, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                )
            }
        }

        // Trading Performance Analytics
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.panelSurface,
            border = BorderStroke(1.dp, colors.borderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Trading Performance Analytics", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard("Win Rate", "${"%.1f".format(analytics.winRatePercent)}%", colors.bullGreen, Modifier.weight(1f))
                    BalanceMiniCard("Profit Factor", "${"%.2f".format(analytics.profitFactor)}", colors.markCyan, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard("Total Fills / Closed", "${analytics.totalTrades} / ${analytics.closingTradesCount}", colors.textPrimary, Modifier.weight(1f))
                    BalanceMiniCard("Wins / Losses", "${analytics.winningTrades} / ${analytics.losingTrades}", colors.textPrimary, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard("Avg Win", Formatters.formatUsdt(analytics.avgWin, true), colors.bullGreen, Modifier.weight(1f))
                    BalanceMiniCard("Avg Loss", Formatters.formatUsdt(analytics.avgLoss, true), colors.bearRed, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard("Best Trade", Formatters.formatUsdt(analytics.bestTrade, true), colors.bullGreen, Modifier.weight(1f))
                    BalanceMiniCard("Worst Trade", Formatters.formatUsdt(analytics.worstTrade, true), colors.bearRed, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceMiniCard("Max Drawdown", "${"%.2f".format(analytics.maxDrawdownPercent)}%", colors.warningAmber, Modifier.weight(1f))
                    BalanceMiniCard("Sim. Fees Paid", Formatters.formatUsdt(-account.totalFeesPaid), colors.bearRed, Modifier.weight(1f))
                }
                BalanceMiniCard(
                    "Net Simulated Funding",
                    Formatters.formatUsdt(account.totalFundingNet, showSign = true),
                    if (account.totalFundingNet >= 0) colors.bullGreen else colors.bearRed,
                    Modifier.fillMaxWidth()
                )
            }
        }

        // Long vs Short Exposure
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.panelSurface,
            border = BorderStroke(1.dp, colors.borderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Notional Exposure Breakdown", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                val totalExp = (analytics.longExposureUsdt + analytics.shortExposureUsdt).coerceAtLeast(1e-9)
                val longFrac = if (analytics.longExposureUsdt + analytics.shortExposureUsdt > 0) {
                    (analytics.longExposureUsdt / totalExp).toFloat()
                } else 0.5f

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Long: ${Formatters.formatUsdt(analytics.longExposureUsdt)}", style = MaterialTheme.typography.labelSmall, color = colors.bullGreen)
                    Text("Short: ${Formatters.formatUsdt(analytics.shortExposureUsdt)}", style = MaterialTheme.typography.labelSmall, color = colors.bearRed)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .background(colors.bearRed, RoundedCornerShape(5.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(longFrac)
                            .height(10.dp)
                            .background(colors.bullGreen, RoundedCornerShape(5.dp))
                    )
                }

                analytics.symbolExposure.entries.sortedByDescending { it.value }.forEach { (sym, exp) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(sym, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                        Text(Formatters.formatUsdt(exp), fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun BalanceMiniCard(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val colors = LocalAmanxColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = colors.elevatedSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Text(value, fontFamily = JetBrainsMonoFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = valueColor)
        }
    }
}

@Composable
private fun EquityCurveCanvas(
    points: List<Pair<Long, Double>>,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    if (points.size < 2) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("Execute trades to plot your equity curve.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        return
    }
    val values = points.map { it.second }
    val minVal = values.min()
    val maxVal = values.max()
    val span = max(maxVal - minVal, 10.0)
    val isProfit = values.last() >= values.first()
    val lineColor = if (isProfit) colors.bullGreen else colors.bearRed

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val linePath = Path()
        val fillPath = Path()

        values.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (values.size - 1).coerceAtLeast(1)) * w
            val y = (h - ((v - minVal) / span) * (h * 0.84f) - h * 0.08f).toFloat()
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawLine(colors.borderSubtle.copy(alpha = 0.5f), Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1f)
        drawPath(fillPath, lineColor.copy(alpha = 0.18f))
        drawPath(linePath, lineColor, style = Stroke(width = 3f))
    }
}
