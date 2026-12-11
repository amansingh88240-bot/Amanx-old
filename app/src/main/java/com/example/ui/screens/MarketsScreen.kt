package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ContractSpec
import com.example.model.MarketTicker
import com.example.ui.components.Formatters
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAmanxColors

@Composable
fun MarketsScreen(
    contracts: List<ContractSpec>,
    tickers: Map<String, MarketTicker>,
    favoriteSymbols: List<String>,
    selectedSymbol: String,
    onSelectSymbol: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAmanxColors.current
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("All") }

    val categories = listOf("All", "Favorites", "Layer 1", "DeFi", "Layer 2", "Payments", "Meme")
    val filtered = remember(contracts, query, categoryFilter, favoriteSymbols) {
        contracts.filter { spec ->
            val matchesQuery = query.isBlank() ||
                spec.symbol.contains(query, ignoreCase = true) ||
                spec.baseAsset.contains(query, ignoreCase = true)
            val matchesCat = when (categoryFilter) {
                "All" -> true
                "Favorites" -> spec.symbol in favoriteSymbols
                else -> spec.category == categoryFilter
            }
            matchesQuery && matchesCat
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Perpetual Markets & Watchlist", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text("Simulated market data • Tap any contract to trade", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search BTC, ETH, SOL...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.textSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.markCyan,
                unfocusedBorderColor = colors.borderSubtle,
                focusedContainerColor = colors.panelSurface,
                unfocusedContainerColor = colors.panelSurface
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("markets_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                val selected = categoryFilter == cat
                Surface(
                    modifier = Modifier.clickable { categoryFilter = cat },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) colors.markCyanBg else colors.panelSurface,
                    border = BorderStroke(1.dp, if (selected) colors.markCyan else colors.borderSubtle)
                ) {
                    Text(
                        text = if (cat == "Favorites") "★ Favorites (${favoriteSymbols.size})" else cat,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) colors.markCyan else colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.symbol }) { spec ->
                val ticker = tickers[spec.symbol]
                val isFav = spec.symbol in favoriteSymbols
                val isSelected = spec.symbol == selectedSymbol
                val change = ticker?.change24hPercent ?: 0.0
                val changeColor = if (change >= 0.0) colors.bullGreen else colors.bearRed

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSymbol(spec.symbol) }
                        .testTag("market_row_${spec.symbol}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) colors.elevatedSurface else colors.panelSurface,
                    border = BorderStroke(1.dp, if (isSelected) colors.markCyan else colors.borderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onToggleFavorite(spec.symbol) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = if (isFav) "Remove from favorites" else "Add to favorites",
                                tint = if (isFav) colors.warningAmber else colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1.3f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(spec.symbol, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                                Surface(shape = RoundedCornerShape(4.dp), color = colors.voidBg) {
                                    Text("${spec.maxLeverage}x", style = MaterialTheme.typography.labelSmall, color = colors.warningAmber, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                }
                            }
                            Text(
                                "Vol ${Formatters.formatCompactUsdt(ticker?.volume24hUsdt ?: 0.0)} • Fund ${Formatters.formatFundingRate(ticker?.fundingRate ?: 0.0)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Formatters.formatPrice(ticker?.lastPrice ?: spec.initialPrice, spec),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = colors.textPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (change >= 0.0) colors.bullGreenBg else colors.bearRedBg
                            ) {
                                Text(
                                    text = Formatters.formatPercent(change),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = changeColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
