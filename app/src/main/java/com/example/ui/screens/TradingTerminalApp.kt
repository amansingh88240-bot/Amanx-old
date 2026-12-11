package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.signOutUser
import com.example.data.TradingRepository
import com.example.engine.MarketDataEngine
import com.example.model.ContractSpec
import com.example.model.MarketTicker
import com.example.ui.components.ChartAndDepthSection
import com.example.ui.components.Formatters
import com.example.ui.components.OrderBookAndTradesSection
import com.example.ui.components.OrderEntryTicket
import com.example.ui.components.PositionsAndOrdersSection
import com.example.ui.theme.AmanxTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAmanxColors
import com.example.ui.viewmodel.TerminalLoadState
import com.example.ui.viewmodel.TerminalUiState
import com.example.ui.viewmodel.TradingViewModel
import com.google.firebase.firestore.FirebaseFirestore

enum class TerminalNavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TRADE("Trade", Icons.Filled.CandlestickChart, Icons.Outlined.CandlestickChart),
    MARKETS("Markets", Icons.AutoMirrored.Filled.ShowChart, Icons.AutoMirrored.Outlined.ShowChart),
    ORDERS("Orders", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
    PORTFOLIO("Portfolio", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet)
}

@Composable
fun AmanxTerminalRoot(currentUserId: String) {
    val marketEngine = remember { MarketDataEngine() }
    val viewModel: TradingViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                TradingViewModel(TradingRepository(db), marketEngine, currentUserId)
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    AmanxTheme(darkTheme = uiState.darkTheme) {
        AmanxTerminalScaffold(
            state = uiState,
            snackbarHostState = snackbarHostState,
            viewModel = viewModel
        )
    }
}

@Composable
private fun AmanxTerminalScaffold(
    state: TerminalUiState,
    snackbarHostState: SnackbarHostState,
    viewModel: TradingViewModel
) {
    val colors = LocalAmanxColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var activeTab by remember { mutableStateOf(TerminalNavTab.TRADE) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    if (activeTab != TerminalNavTab.TRADE) {
        BackHandler { activeTab = TerminalNavTab.TRADE }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.voidBg)
    ) {
        val isExpanded = maxWidth >= 840.dp

        Scaffold(
            containerColor = colors.voidBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isExpanded) {
                    NavigationBar(
                        containerColor = colors.panelSurface,
                        contentColor = colors.textPrimary,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        TerminalNavTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colors.markCyan,
                                    selectedTextColor = colors.markCyan,
                                    indicatorColor = colors.markCyanBg,
                                    unselectedIconColor = colors.textSecondary,
                                    unselectedTextColor = colors.textSecondary
                                ),
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = colors.panelSurface,
                        contentColor = colors.textPrimary
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Image(
                            painter = painterResource(id = R.drawable.ic_amanx_logo_1796970777364),
                            contentDescription = "AMANX",
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        TerminalNavTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = colors.markCyan,
                                    selectedTextColor = colors.markCyan,
                                    indicatorColor = colors.markCyanBg,
                                    unselectedIconColor = colors.textSecondary,
                                    unselectedTextColor = colors.textSecondary
                                ),
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    TerminalTopHeader(
                        state = state,
                        onOpenMarkets = { activeTab = TerminalNavTab.MARKETS },
                        onSelectSymbol = viewModel::selectSymbol,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onToggleTheme = viewModel::toggleTheme,
                        onClickSignOut = { showSignOutDialog = true }
                    )

                    when (state.loadState) {
                        is TerminalLoadState.Loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(color = colors.markCyan)
                                    Text(
                                        "Syncing AMANX paper trading account...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }

                        is TerminalLoadState.Error -> {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.bearRedBg,
                                    border = BorderStroke(1.dp, colors.bearRed)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("Terminal Sync Error", style = MaterialTheme.typography.titleMedium, color = colors.bearRed)
                                        Text(state.loadState.message, style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
                                    }
                                }
                            }
                        }

                        is TerminalLoadState.Ready -> {
                            when (activeTab) {
                                TerminalNavTab.TRADE -> {
                                    if (isExpanded) {
                                        ExpandedTradeWorkspace(state = state, viewModel = viewModel)
                                    } else {
                                        CompactTradeWorkspace(state = state, viewModel = viewModel)
                                    }
                                }

                                TerminalNavTab.MARKETS -> {
                                    MarketsScreen(
                                        contracts = state.contracts,
                                        tickers = state.tickers,
                                        favoriteSymbols = state.account.favoriteSymbols,
                                        selectedSymbol = state.selectedSymbol,
                                        onSelectSymbol = { sym ->
                                            viewModel.selectSymbol(sym)
                                            activeTab = TerminalNavTab.TRADE
                                        },
                                        onToggleFavorite = viewModel::toggleFavorite
                                    )
                                }

                                TerminalNavTab.ORDERS -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(12.dp)
                                    ) {
                                        PositionsAndOrdersSection(
                                            positions = state.positions,
                                            orders = state.orders,
                                            trades = state.trades,
                                            transactions = state.transactions,
                                            contractLookup = { sym ->
                                                state.contracts.firstOrNull { it.symbol == sym } ?: state.selectedSpec
                                            },
                                            onSelectSymbol = { sym ->
                                                viewModel.selectSymbol(sym)
                                                activeTab = TerminalNavTab.TRADE
                                            },
                                            onClosePosition = viewModel::closePosition,
                                            onUpdateProtection = viewModel::updatePositionProtection,
                                            onAdjustMargin = viewModel::adjustIsolatedMargin,
                                            onModifyOrder = viewModel::modifyOrder,
                                            onCancelOrder = viewModel::cancelOrder,
                                            onCancelAllOrders = viewModel::cancelAllOrders,
                                            initialTab = 1
                                        )
                                    }
                                }

                                TerminalNavTab.PORTFOLIO -> {
                                    PortfolioScreen(
                                        account = state.account,
                                        summary = state.accountSummary,
                                        analytics = state.analytics,
                                        fundingCountdownSeconds = state.fundingCountdownSeconds,
                                        onSimulateFunding = { viewModel.simulateFundingSettlement(false) },
                                        onTopUpVirtualFunds = viewModel::topUpVirtualFunds,
                                        onResetAccount = viewModel::resetPaperAccount
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            containerColor = colors.panelSurface,
            title = { Text("Sign Out of AMANX?", color = colors.textPrimary) },
            text = {
                Text(
                    "Your simulated positions, open orders, and paper balance remain safely saved in your account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        signOutUser(credentialManager, scope)
                    }
                ) { Text("Sign Out") }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) { Text("Stay") }
            }
        )
    }
}

@Composable
private fun TerminalTopHeader(
    state: TerminalUiState,
    onOpenMarkets: () -> Unit,
    onSelectSymbol: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onClickSignOut: () -> Unit
) {
    val colors = LocalAmanxColors.current
    val spec = state.selectedSpec
    val ticker = state.tickers[state.selectedSymbol]
    val isFav = state.selectedSymbol in state.account.favoriteSymbols
    val change = ticker?.change24hPercent ?: 0.0
    val changeColor = if (change >= 0.0) colors.bullGreen else colors.bearRed

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.panelSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        modifier = Modifier
                            .clickable(onClick = onOpenMarkets)
                            .testTag("pair_selector_chip"),
                        shape = RoundedCornerShape(8.dp),
                        color = colors.elevatedSurface,
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(spec.symbol, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Switch contract", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }

                    IconButton(onClick = { onToggleFavorite(spec.symbol) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Favorite contract",
                            tint = if (isFav) colors.warningAmber else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Surface(shape = RoundedCornerShape(5.dp), color = colors.warningAmberBg) {
                        Text(
                            text = "SIMULATED PAPER",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.warningAmber,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleTheme, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (state.darkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Toggle theme",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onClickSignOut, modifier = Modifier.size(36.dp).testTag("sign_out_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Sign out",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Live Last / Mark / Index / 24h / Funding strip
            if (ticker != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = Formatters.formatPrice(ticker.lastPrice, spec),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = changeColor
                        )
                        Text(
                            text = "${Formatters.formatPercent(change)} 24h",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = changeColor
                        )
                    }

                    HeaderStat("Mark", Formatters.formatPrice(ticker.markPrice, spec), colors.markCyan)
                    HeaderStat("Index", Formatters.formatPrice(ticker.indexPrice, spec), colors.textPrimary)
                    HeaderStat(
                        "Funding / ${Formatters.formatCountdown(state.fundingCountdownSeconds)}",
                        Formatters.formatFundingRate(ticker.fundingRate),
                        colors.warningAmber
                    )
                    HeaderStat("24h Vol", Formatters.formatCompactUsdt(ticker.volume24hUsdt), colors.textSecondary)
                    HeaderStat("Avail Bal", Formatters.formatUsdt(state.accountSummary.availableBalance), colors.bullGreen)
                }
            }

            // Favorite Watchlist Quick Switcher
            if (state.account.favoriteSymbols.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.account.favoriteSymbols.forEach { fav ->
                        val favTicker = state.tickers[fav]
                        val favSpec = state.contracts.firstOrNull { it.symbol == fav }
                        val selected = fav == state.selectedSymbol
                        val pct = favTicker?.change24hPercent ?: 0.0
                        Surface(
                            modifier = Modifier.clickable { onSelectSymbol(fav) },
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) colors.markCyanBg else colors.elevatedSurface,
                            border = BorderStroke(1.dp, if (selected) colors.markCyan else colors.borderSubtle)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = fav.removeSuffix("-PERP"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) colors.markCyan else colors.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                if (favTicker != null && favSpec != null) {
                                    Text(
                                        text = Formatters.formatPercent(pct),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (pct >= 0) colors.bullGreen else colors.bearRed
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderStat(label: String, value: String, valueColor: Color) {
    val colors = LocalAmanxColors.current
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Text(value, fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

@Composable
private fun CompactTradeWorkspace(
    state: TerminalUiState,
    viewModel: TradingViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ChartAndDepthSection(
            spec = state.selectedSpec,
            ticker = state.tickers[state.selectedSymbol],
            candles = state.currentCandles,
            indicators = state.currentIndicators,
            orderBook = state.currentOrderBook,
            positions = state.positions,
            chartState = state.chartState,
            onSelectTimeframe = viewModel::selectTimeframe,
            onToggleDepth = viewModel::toggleDepthChart,
            onToggleIndicator = viewModel::toggleIndicator,
            onSelectDrawingTool = viewModel::selectDrawingTool,
            onChartTapForDrawing = viewModel::onChartTapForDrawing,
            onUndoDrawing = viewModel::undoLastDrawing,
            onClearDrawings = viewModel::clearDrawingsForCurrentSymbol,
            onAdjustZoom = viewModel::adjustChartZoom,
            onPanChart = viewModel::panChart
        )

        OrderEntryTicket(
            spec = state.selectedSpec,
            ticker = state.tickers[state.selectedSymbol],
            accountSummary = state.accountSummary,
            ticket = state.ticket,
            validation = state.ticketValidation,
            isSubmitting = state.isSubmittingOrder,
            onUpdateTicket = viewModel::updateTicket,
            onApplyPercent = viewModel::applyTicketPercent,
            onSubmitOrder = viewModel::submitOrder
        )

        OrderBookAndTradesSection(
            spec = state.selectedSpec,
            ticker = state.tickers[state.selectedSymbol],
            orderBook = state.currentOrderBook,
            recentTrades = state.currentRecentTrades,
            availableGroupings = viewModel.getAvailableTickGroupings(),
            onSelectPrice = viewModel::prefillLimitPriceFromBook,
            onSelectTickGrouping = viewModel::setTickGrouping
        )

        PositionsAndOrdersSection(
            positions = state.positions,
            orders = state.orders,
            trades = state.trades,
            transactions = state.transactions,
            contractLookup = { sym ->
                state.contracts.firstOrNull { it.symbol == sym } ?: state.selectedSpec
            },
            onSelectSymbol = viewModel::selectSymbol,
            onClosePosition = viewModel::closePosition,
            onUpdateProtection = viewModel::updatePositionProtection,
            onAdjustMargin = viewModel::adjustIsolatedMargin,
            onModifyOrder = viewModel::modifyOrder,
            onCancelOrder = viewModel::cancelOrder,
            onCancelAllOrders = viewModel::cancelAllOrders
        )
    }
}

@Composable
private fun ExpandedTradeWorkspace(
    state: TerminalUiState,
    viewModel: TradingViewModel
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Left/Center Column: Chart + Positions/Orders
        Column(
            modifier = Modifier
                .weight(1.45f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ChartAndDepthSection(
                spec = state.selectedSpec,
                ticker = state.tickers[state.selectedSymbol],
                candles = state.currentCandles,
                indicators = state.currentIndicators,
                orderBook = state.currentOrderBook,
                positions = state.positions,
                chartState = state.chartState,
                onSelectTimeframe = viewModel::selectTimeframe,
                onToggleDepth = viewModel::toggleDepthChart,
                onToggleIndicator = viewModel::toggleIndicator,
                onSelectDrawingTool = viewModel::selectDrawingTool,
                onChartTapForDrawing = viewModel::onChartTapForDrawing,
                onUndoDrawing = viewModel::undoLastDrawing,
                onClearDrawings = viewModel::clearDrawingsForCurrentSymbol,
                onAdjustZoom = viewModel::adjustChartZoom,
                onPanChart = viewModel::panChart
            )

            PositionsAndOrdersSection(
                positions = state.positions,
                orders = state.orders,
                trades = state.trades,
                transactions = state.transactions,
                contractLookup = { sym ->
                    state.contracts.firstOrNull { it.symbol == sym } ?: state.selectedSpec
                },
                onSelectSymbol = viewModel::selectSymbol,
                onClosePosition = viewModel::closePosition,
                onUpdateProtection = viewModel::updatePositionProtection,
                onAdjustMargin = viewModel::adjustIsolatedMargin,
                onModifyOrder = viewModel::modifyOrder,
                onCancelOrder = viewModel::cancelOrder,
                onCancelAllOrders = viewModel::cancelAllOrders
            )
        }

        // Middle Column: Order Book & Recent Trades
        Column(
            modifier = Modifier
                .weight(0.85f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            OrderBookAndTradesSection(
                spec = state.selectedSpec,
                ticker = state.tickers[state.selectedSymbol],
                orderBook = state.currentOrderBook,
                recentTrades = state.currentRecentTrades,
                availableGroupings = viewModel.getAvailableTickGroupings(),
                onSelectPrice = viewModel::prefillLimitPriceFromBook,
                onSelectTickGrouping = viewModel::setTickGrouping
            )
        }

        // Right Column: Order Entry Ticket
        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            OrderEntryTicket(
                spec = state.selectedSpec,
                ticker = state.tickers[state.selectedSymbol],
                accountSummary = state.accountSummary,
                ticket = state.ticket,
                validation = state.ticketValidation,
                isSubmitting = state.isSubmittingOrder,
                onUpdateTicket = viewModel::updateTicket,
                onApplyPercent = viewModel::applyTicketPercent,
                onSubmitOrder = viewModel::submitOrder
            )
        }
    }
}
