package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.TradingRepository
import com.example.engine.MarketDataEngine
import com.example.engine.PaperTradingCalculator
import com.example.model.AccountSummary
import com.example.model.Candle
import com.example.model.ChartDrawing
import com.example.model.ChartTimeframe
import com.example.model.ContractSpec
import com.example.model.DrawingTool
import com.example.model.IndicatorType
import com.example.model.LiquidityRole
import com.example.model.MarginMode
import com.example.model.MarketTicker
import com.example.model.MarketTrade
import com.example.model.Order
import com.example.model.OrderBookSnapshot
import com.example.model.OrderRequest
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.OrderType
import com.example.model.OrderValidationResult
import com.example.model.PortfolioAnalytics
import com.example.model.Position
import com.example.model.PositionMetrics
import com.example.model.PositionSide
import com.example.model.TechnicalIndicatorData
import com.example.model.TimeInForce
import com.example.model.TradeFill
import com.example.model.UserAccount
import com.example.model.WalletTransaction
import com.example.ui.components.Formatters
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

sealed interface TerminalLoadState {
    data object Loading : TerminalLoadState
    data object Ready : TerminalLoadState
    data class Error(val message: String) : TerminalLoadState
}

data class OrderTicketInput(
    val side: OrderSide = OrderSide.BUY,
    val orderType: OrderType = OrderType.MARKET,
    val timeInForce: TimeInForce = TimeInForce.GTC,
    val marginMode: MarginMode = MarginMode.ISOLATED,
    val leverage: Int = 10,
    val quantityText: String = "0.05",
    val limitPriceText: String = "",
    val triggerPriceText: String = "",
    val postOnly: Boolean = false,
    val reduceOnly: Boolean = false,
    val enableTpSl: Boolean = false,
    val takeProfitText: String = "",
    val stopLossText: String = "",
    val trailingStopText: String = ""
)

data class ChartUiState(
    val timeframe: ChartTimeframe = ChartTimeframe.M15,
    val showDepthChart: Boolean = false,
    val activeIndicators: Set<IndicatorType> = setOf(IndicatorType.MA, IndicatorType.VOL),
    val activeTool: DrawingTool = DrawingTool.CROSSHAIR,
    val drawings: List<ChartDrawing> = emptyList(),
    val pendingStartPoint: Pair<Int, Double>? = null,
    val zoomCount: Int = 60,
    val scrollOffset: Int = 0
)

data class TerminalUiState(
    val loadState: TerminalLoadState = TerminalLoadState.Loading,
    val account: UserAccount = UserAccount(),
    val selectedSymbol: String = "BTC-PERP",
    val selectedSpec: ContractSpec,
    val contracts: List<ContractSpec> = emptyList(),
    val tickers: Map<String, MarketTicker> = emptyMap(),
    val currentOrderBook: OrderBookSnapshot? = null,
    val currentRecentTrades: List<MarketTrade> = emptyList(),
    val currentCandles: List<Candle> = emptyList(),
    val currentIndicators: TechnicalIndicatorData? = null,
    val fundingCountdownSeconds: Long = 0L,
    val positions: List<PositionMetrics> = emptyList(),
    val orders: List<Order> = emptyList(),
    val trades: List<TradeFill> = emptyList(),
    val transactions: List<WalletTransaction> = emptyList(),
    val accountSummary: AccountSummary,
    val analytics: PortfolioAnalytics = PortfolioAnalytics(),
    val ticket: OrderTicketInput = OrderTicketInput(),
    val ticketValidation: OrderValidationResult = OrderValidationResult(false),
    val chartState: ChartUiState = ChartUiState(),
    val isSubmittingOrder: Boolean = false,
    val darkTheme: Boolean = true
)

private data class FirestoreBundle(
    val account: UserAccount?,
    val positions: List<Position>,
    val orders: List<Order>,
    val trades: List<TradeFill>,
    val transactions: List<WalletTransaction>
)

private data class MarketBundle(
    val tickers: Map<String, MarketTicker>,
    val books: Map<String, OrderBookSnapshot>,
    val recentTrades: Map<String, List<MarketTrade>>,
    val candles: Map<Pair<String, ChartTimeframe>, List<Candle>>,
    val countdown: Long
)

class TradingViewModel(
    private val repository: TradingRepository,
    private val marketEngine: MarketDataEngine,
    private val currentUserId: String
) : ViewModel() {

    private val _selectedSymbol = MutableStateFlow("BTC-PERP")
    private val _ticket = MutableStateFlow(OrderTicketInput())
    private val _chartState = MutableStateFlow(ChartUiState())
    private val _isSubmitting = MutableStateFlow(false)
    private val _darkTheme = MutableStateFlow(true)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val triggeredOrderIds = mutableSetOf<String>()
    private val processingLock = MutableStateFlow(false)

    private fun <T> Flow<T>.unwrapFirestoreErrors(fallbackMsg: String): Flow<Result<T>> =
        map<T, Result<T>> { Result.success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, fallbackMsg, root)
                emit(Result.failure(root))
            }

    private val firestoreBundleFlow: Flow<Result<FirestoreBundle>> = combine(
        repository.observeAccount(currentUserId).unwrapFirestoreErrors("Account stream error"),
        repository.observePositions(currentUserId).unwrapFirestoreErrors("Positions stream error"),
        repository.observeOrders(currentUserId).unwrapFirestoreErrors("Orders stream error"),
        repository.observeTrades(currentUserId).unwrapFirestoreErrors("Trades stream error"),
        repository.observeTransactions(currentUserId).unwrapFirestoreErrors("Transactions stream error")
    ) { accRes, posRes, ordRes, trRes, txRes ->
        val firstFailure = listOf(accRes, posRes, ordRes, trRes, txRes).firstOrNull { it.isFailure }
        if (firstFailure != null) {
            Result.failure(firstFailure.exceptionOrNull() ?: Exception("Firestore error"))
        } else {
            Result.success(
                FirestoreBundle(
                    account = accRes.getOrNull(),
                    positions = posRes.getOrNull().orEmpty(),
                    orders = ordRes.getOrNull().orEmpty(),
                    trades = trRes.getOrNull().orEmpty(),
                    transactions = txRes.getOrNull().orEmpty()
                )
            )
        }
    }

    private val marketBundleFlow = combine(
        marketEngine.tickers,
        marketEngine.orderBooks,
        marketEngine.recentTrades,
        marketEngine.candles,
        marketEngine.fundingCountdownSeconds
    ) { tickers, books, recent, candles, countdown ->
        MarketBundle(tickers, books, recent, candles, countdown)
    }

    private val localUiBundleFlow = combine(
        _selectedSymbol,
        _ticket,
        _chartState,
        _isSubmitting,
        _darkTheme
    ) { sym, ticket, chart, submitting, dark ->
        LocalUiBundle(sym, ticket, chart, submitting, dark)
    }

    private data class LocalUiBundle(
        val symbol: String,
        val ticket: OrderTicketInput,
        val chart: ChartUiState,
        val submitting: Boolean,
        val dark: Boolean
    )

    val uiState: StateFlow<TerminalUiState> = combine(
        firestoreBundleFlow,
        marketBundleFlow,
        localUiBundleFlow
    ) { fsResult, market, local ->
        val spec = marketEngine.getContract(local.symbol)
        val ticker = market.tickers[local.symbol]
        val book = market.books[local.symbol]
        val candleList = market.candles[local.symbol to local.chart.timeframe].orEmpty()
        val indicators = if (candleList.isNotEmpty()) {
            MarketDataEngine.computeTechnicalIndicators(candleList)
        } else null

        if (fsResult.isFailure) {
            val errMsg = fsResult.exceptionOrNull()?.localizedMessage ?: "Failed to sync cloud trading state"
            val emptySummary = AccountSummary(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
            return@combine TerminalUiState(
                loadState = TerminalLoadState.Error(errMsg),
                selectedSymbol = local.symbol,
                selectedSpec = spec,
                contracts = marketEngine.contracts,
                tickers = market.tickers,
                currentOrderBook = book,
                currentRecentTrades = market.recentTrades[local.symbol].orEmpty(),
                currentCandles = candleList,
                currentIndicators = indicators,
                fundingCountdownSeconds = market.countdown,
                accountSummary = emptySummary,
                ticket = local.ticket,
                chartState = local.chart,
                isSubmittingOrder = local.submitting,
                darkTheme = local.dark
            )
        }

        val fs = fsResult.getOrNull()!!
        val account = fs.account ?: UserAccount(userId = currentUserId)
        val loadState = if (fs.account == null) TerminalLoadState.Loading else TerminalLoadState.Ready

        val summary = PaperTradingCalculator.calculateAccountSummary(
            account = account,
            positions = fs.positions,
            openOrders = fs.orders,
            tickers = market.tickers
        )

        val crossBuffer = (summary.availableBalance).coerceAtLeast(0.0)
        val positionMetrics = fs.positions.map { pos ->
            val mark = market.tickers[pos.symbol]?.markPrice ?: pos.entryPrice
            PaperTradingCalculator.calculatePositionMetrics(pos, mark, crossBuffer)
        }

        val validation = if (ticker != null && book != null) {
            val req = buildOrderRequest(local.symbol, local.ticket, ticker.lastPrice)
            if (req != null) {
                PaperTradingCalculator.validateOrder(
                    request = req,
                    spec = spec,
                    ticker = ticker,
                    orderBook = book,
                    accountSummary = summary,
                    existingPositions = fs.positions
                )
            } else {
                OrderValidationResult(false, "Enter valid quantity and price.")
            }
        } else {
            OrderValidationResult(false, "Waiting for simulated market feed...")
        }

        val analytics = PaperTradingCalculator.computePortfolioAnalytics(
            initialDeposit = 100_000.0,
            account = account,
            positions = fs.positions,
            trades = fs.trades,
            transactions = fs.transactions,
            tickers = market.tickers
        )

        TerminalUiState(
            loadState = loadState,
            account = account,
            selectedSymbol = local.symbol,
            selectedSpec = spec,
            contracts = marketEngine.contracts,
            tickers = market.tickers,
            currentOrderBook = book,
            currentRecentTrades = market.recentTrades[local.symbol].orEmpty(),
            currentCandles = candleList,
            currentIndicators = indicators,
            fundingCountdownSeconds = market.countdown,
            positions = positionMetrics,
            orders = fs.orders,
            trades = fs.trades,
            transactions = fs.transactions,
            accountSummary = summary,
            analytics = analytics,
            ticket = local.ticket,
            ticketValidation = validation,
            chartState = local.chart,
            isSubmittingOrder = local.submitting,
            darkTheme = local.dark
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = TerminalUiState(
            loadState = TerminalLoadState.Loading,
            selectedSymbol = "BTC-PERP",
            selectedSpec = marketEngine.getContract("BTC-PERP"),
            contracts = marketEngine.contracts,
            accountSummary = AccountSummary(
                100_000.0, 100_000.0, 100_000.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0
            )
        )
    )

    init {
        marketEngine.start(viewModelScope)
        viewModelScope.launch {
            repository.ensureAccountInitialized(currentUserId)
                .onFailure { _events.tryEmit("Account init failed: ${it.localizedMessage}") }
        }
        // Observe market ticks to run automated Limit/Stop/TP/SL/Trailing/Liquidation engine
        viewModelScope.launch {
            marketEngine.tickers.collect { tickers ->
                evaluateAutomatedTriggers(tickers)
            }
        }
        // Observe funding countdown reaching 0
        viewModelScope.launch {
            marketEngine.fundingCountdownSeconds.collect { secs ->
                if (secs <= 1L) {
                    simulateFundingSettlement(silentIfNoPositions = true)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        marketEngine.stop()
    }

    fun selectSymbol(symbol: String) {
        val spec = marketEngine.getContract(symbol)
        val price = marketEngine.tickers.value[symbol]?.lastPrice ?: spec.initialPrice
        _selectedSymbol.value = symbol
        _chartState.update { it.copy(pendingStartPoint = null, scrollOffset = 0) }
        _ticket.update {
            it.copy(
                leverage = it.leverage.coerceAtMost(spec.maxLeverage),
                limitPriceText = "%.${spec.priceDecimals}f".format(price),
                triggerPriceText = "%.${spec.priceDecimals}f".format(price)
            )
        }
        viewModelScope.launch {
            repository.updatePreferences(currentUserId, selectedSymbol = symbol)
        }
    }

    fun toggleFavorite(symbol: String) {
        val currentFavs = uiState.value.account.favoriteSymbols
        val updated = if (symbol in currentFavs) currentFavs - symbol else currentFavs + symbol
        viewModelScope.launch {
            repository.updatePreferences(currentUserId, favoriteSymbols = updated)
                .onFailure { _events.tryEmit("Failed to update watchlist: ${it.localizedMessage}") }
        }
    }

    fun toggleTheme() {
        _darkTheme.update { !it }
    }

    fun updateTicket(transform: (OrderTicketInput) -> OrderTicketInput) {
        _ticket.update { old ->
            val updated = transform(old)
            val maxLev = uiState.value.selectedSpec.maxLeverage
            updated.copy(leverage = updated.leverage.coerceIn(1, maxLev))
        }
    }

    fun prefillLimitPriceFromBook(price: Double) {
        val dec = uiState.value.selectedSpec.priceDecimals
        val formatted = "%.${dec}f".format(price)
        _ticket.update {
            val nextType = if (it.orderType == OrderType.MARKET) OrderType.LIMIT else it.orderType
            it.copy(orderType = nextType, limitPriceText = formatted)
        }
        _events.tryEmit("Price $formatted pre-filled in Order Ticket")
    }

    fun applyTicketPercent(percent: Int) {
        val state = uiState.value
        val available = state.accountSummary.availableBalance
        val spec = state.selectedSpec
        val refPrice = when (state.ticket.orderType) {
            OrderType.MARKET -> state.tickers[state.selectedSymbol]?.lastPrice ?: spec.initialPrice
            OrderType.LIMIT -> state.ticket.limitPriceText.toDoubleOrNull()
                ?: state.tickers[state.selectedSymbol]?.lastPrice ?: spec.initialPrice
            OrderType.STOP_MARKET -> state.ticket.triggerPriceText.toDoubleOrNull()
                ?: state.tickers[state.selectedSymbol]?.markPrice ?: spec.initialPrice
            OrderType.STOP_LIMIT -> state.ticket.limitPriceText.toDoubleOrNull()
                ?: state.tickers[state.selectedSymbol]?.lastPrice ?: spec.initialPrice
        }.coerceAtLeast(spec.tickSize)

        val qty = if (state.ticket.reduceOnly) {
            val oppSide = if (state.ticket.side == OrderSide.BUY) PositionSide.SHORT else PositionSide.LONG
            val posSize = state.positions.firstOrNull {
                it.position.symbol == state.selectedSymbol && it.position.positionSideEnum() == oppSide
            }?.position?.size ?: 0.0
            posSize * (percent / 100.0)
        } else {
            val marginToUse = available * (percent / 100.0) * 0.995 // keep small fee buffer
            val notional = marginToUse * state.ticket.leverage
            notional / refPrice
        }

        val rounded = PaperTradingCalculator.roundToTick(qty, spec.stepSize)
        _ticket.update { it.copy(quantityText = "%.${spec.qtyDecimals}f".format(rounded.coerceAtLeast(0.0))) }
    }

    fun setTickGrouping(grouping: Double) {
        marketEngine.setTickGrouping(uiState.value.selectedSymbol, grouping)
    }

    fun getAvailableTickGroupings(): List<Double> =
        marketEngine.getAvailableTickGroupings(uiState.value.selectedSpec)

    // Chart Controls
    fun selectTimeframe(tf: ChartTimeframe) {
        _chartState.update { it.copy(timeframe = tf, pendingStartPoint = null, scrollOffset = 0) }
    }

    fun toggleDepthChart(showDepth: Boolean) {
        _chartState.update { it.copy(showDepthChart = showDepth) }
    }

    fun toggleIndicator(indicator: IndicatorType) {
        _chartState.update { state ->
            val next = if (indicator in state.activeIndicators) state.activeIndicators - indicator
            else state.activeIndicators + indicator
            state.copy(activeIndicators = next)
        }
    }

    fun selectDrawingTool(tool: DrawingTool) {
        _chartState.update { it.copy(activeTool = tool, pendingStartPoint = null) }
    }

    fun onChartTapForDrawing(candleIndex: Int, price: Double) {
        val state = _chartState.value
        val sym = _selectedSymbol.value
        when (state.activeTool) {
            DrawingTool.CROSSHAIR -> Unit
            DrawingTool.HORIZONTAL_LINE -> {
                val drawing = ChartDrawing(
                    id = "drw_${System.nanoTime()}",
                    symbol = sym,
                    tool = DrawingTool.HORIZONTAL_LINE,
                    startIndex = candleIndex,
                    startPrice = price,
                    endIndex = candleIndex,
                    endPrice = price
                )
                _chartState.update { it.copy(drawings = it.drawings + drawing) }
            }
            DrawingTool.TRENDLINE, DrawingTool.FIB_RETRACEMENT -> {
                val pending = state.pendingStartPoint
                if (pending == null) {
                    _chartState.update { it.copy(pendingStartPoint = candleIndex to price) }
                } else {
                    val drawing = ChartDrawing(
                        id = "drw_${System.nanoTime()}",
                        symbol = sym,
                        tool = state.activeTool,
                        startIndex = pending.first,
                        startPrice = pending.second,
                        endIndex = candleIndex,
                        endPrice = price
                    )
                    _chartState.update {
                        it.copy(drawings = it.drawings + drawing, pendingStartPoint = null)
                    }
                }
            }
        }
    }

    fun undoLastDrawing() {
        val sym = _selectedSymbol.value
        _chartState.update { state ->
            val idx = state.drawings.indexOfLast { it.symbol == sym }
            if (idx >= 0) {
                state.copy(drawings = state.drawings.toMutableList().apply { removeAt(idx) })
            } else state.copy(pendingStartPoint = null)
        }
    }

    fun clearDrawingsForCurrentSymbol() {
        val sym = _selectedSymbol.value
        _chartState.update { state ->
            state.copy(
                drawings = state.drawings.filterNot { it.symbol == sym },
                pendingStartPoint = null
            )
        }
    }

    fun adjustChartZoom(delta: Int) {
        _chartState.update {
            it.copy(zoomCount = (it.zoomCount + delta).coerceIn(20, 160))
        }
    }

    fun panChart(deltaCandles: Int) {
        val total = uiState.value.currentCandles.size
        _chartState.update {
            val maxScroll = (total - it.zoomCount).coerceAtLeast(0)
            it.copy(scrollOffset = (it.scrollOffset + deltaCandles).coerceIn(0, maxScroll))
        }
    }

    // Order Submission
    fun submitOrder() {
        val state = uiState.value
        val spec = state.selectedSpec
        val ticker = state.tickers[state.selectedSymbol]
        val book = state.currentOrderBook
        if (ticker == null || book == null) {
            _events.tryEmit("Market feed not ready yet.")
            return
        }
        val req = buildOrderRequest(state.selectedSymbol, state.ticket, ticker.lastPrice)
        if (req == null) {
            _events.tryEmit("Please enter a valid quantity and price.")
            return
        }
        val validation = PaperTradingCalculator.validateOrder(
            request = req,
            spec = spec,
            ticker = ticker,
            orderBook = book,
            accountSummary = state.accountSummary,
            existingPositions = state.positions.map { it.position }
        )
        if (!validation.valid) {
            _events.tryEmit(validation.errorMessage ?: "Order validation failed.")
            return
        }

        val immediateFillPrice = if (validation.willExecuteImmediately) validation.estimatedFillPrice else null
        val availableLiqAtLimit = if (req.orderType == OrderType.LIMIT && req.limitPrice != null) {
            val levels = if (req.side == OrderSide.BUY) book.asks else book.bids
            levels.filter {
                if (req.side == OrderSide.BUY) it.price <= req.limitPrice else it.price >= req.limitPrice
            }.sumOf { it.size }
        } else null

        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.placeOrderAndExecute(
                userId = currentUserId,
                request = req,
                spec = spec,
                account = state.account,
                existingPositions = state.positions.map { it.position },
                immediateFillPrice = immediateFillPrice,
                availableLiquidityAtLimit = availableLiqAtLimit
            )
            _isSubmitting.value = false
            result.onSuccess { msg ->
                if (immediateFillPrice != null) {
                    marketEngine.recordUserMarketPrint(spec.symbol, immediateFillPrice, req.quantity, req.side)
                }
                _events.tryEmit(msg)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Order submission failed.")
            }
        }
    }

    fun modifyOrder(order: Order, newLimitPrice: Double?, newTriggerPrice: Double?, newQty: Double) {
        viewModelScope.launch {
            repository.modifyOpenOrder(currentUserId, order, newLimitPrice, newTriggerPrice, newQty)
                .onSuccess { _events.tryEmit("Order modified successfully") }
                .onFailure { _events.tryEmit("Modify failed: ${it.localizedMessage}") }
        }
    }

    fun cancelOrder(orderId: String) {
        viewModelScope.launch {
            repository.cancelOrder(currentUserId, orderId)
                .onSuccess { _events.tryEmit("Order cancelled") }
                .onFailure { _events.tryEmit("Cancel failed: ${it.localizedMessage}") }
        }
    }

    fun cancelAllOrders() {
        val open = uiState.value.orders.filter {
            it.statusEnum() == OrderStatus.OPEN || it.statusEnum() == OrderStatus.PARTIALLY_FILLED
        }
        viewModelScope.launch {
            repository.cancelAllOpenOrders(currentUserId, open)
                .onSuccess { count -> _events.tryEmit("Cancelled $count open order(s)") }
                .onFailure { _events.tryEmit("Batch cancel failed: ${it.localizedMessage}") }
        }
    }

    fun closePosition(
        position: Position,
        closeQty: Double,
        isLimitClose: Boolean,
        limitPrice: Double?
    ) {
        val state = uiState.value
        val spec = marketEngine.getContract(position.symbol)
        val ticker = state.tickers[position.symbol] ?: return
        val book = marketEngine.orderBooks.value[position.symbol]
        val closeSide = if (position.positionSideEnum() == PositionSide.LONG) OrderSide.SELL else OrderSide.BUY
        val execPrice = if (isLimitClose && limitPrice != null && limitPrice > 0.0) {
            limitPrice
        } else if (book != null) {
            PaperTradingCalculator.estimateMarketExecutionPrice(closeSide, closeQty, book, ticker.lastPrice).first
        } else {
            ticker.lastPrice
        }

        viewModelScope.launch {
            repository.closePosition(
                userId = currentUserId,
                position = position,
                spec = spec,
                account = state.account,
                allPositions = state.positions.map { it.position },
                closeQuantity = closeQty,
                executionPrice = execPrice,
                isLimitClose = isLimitClose
            ).onSuccess { msg ->
                if (!isLimitClose) {
                    marketEngine.recordUserMarketPrint(spec.symbol, execPrice, closeQty, closeSide)
                }
                _events.tryEmit(msg)
            }.onFailure { err ->
                _events.tryEmit("Close failed: ${err.localizedMessage}")
            }
        }
    }

    fun updatePositionProtection(
        position: Position,
        takeProfit: Double?,
        stopLoss: Double?,
        trailingPercent: Double?
    ) {
        val mark = uiState.value.tickers[position.symbol]?.markPrice ?: position.entryPrice
        val side = position.positionSideEnum()
        if (takeProfit != null) {
            if ((side == PositionSide.LONG && takeProfit <= mark) ||
                (side == PositionSide.SHORT && takeProfit >= mark)
            ) {
                _events.tryEmit("Take Profit must be on the profitable side of Mark Price.")
                return
            }
        }
        if (stopLoss != null) {
            if ((side == PositionSide.LONG && stopLoss >= mark) ||
                (side == PositionSide.SHORT && stopLoss <= mark)
            ) {
                _events.tryEmit("Stop Loss must be on the protective side of Mark Price.")
                return
            }
        }
        if (trailingPercent != null && (trailingPercent <= 0.0 || trailingPercent > 50.0)) {
            _events.tryEmit("Trailing Stop % must be between 0.1% and 50%.")
            return
        }

        viewModelScope.launch {
            repository.updatePositionProtection(
                userId = currentUserId,
                position = position,
                takeProfitPrice = takeProfit,
                stopLossPrice = stopLoss,
                trailingStopPercent = trailingPercent,
                currentMarkPrice = mark
            ).onSuccess {
                _events.tryEmit("TP / SL / Trailing Stop updated for ${position.symbol}")
            }.onFailure {
                _events.tryEmit("Failed to update protection: ${it.localizedMessage}")
            }
        }
    }

    fun adjustIsolatedMargin(position: Position, delta: Double) {
        val state = uiState.value
        if (delta > state.accountSummary.availableBalance) {
            _events.tryEmit("Insufficient available balance to add ${"%.2f".format(delta)} USDT.")
            return
        }
        viewModelScope.launch {
            repository.adjustIsolatedMargin(currentUserId, position, state.account, delta)
                .onSuccess { _events.tryEmit("Isolated margin updated") }
                .onFailure { _events.tryEmit(it.localizedMessage ?: "Margin adjustment failed") }
        }
    }

    fun simulateFundingSettlement(silentIfNoPositions: Boolean = false) {
        val state = uiState.value
        val openPositions = state.positions.map { it.position }
        if (openPositions.isEmpty()) {
            if (!silentIfNoPositions) {
                _events.tryEmit("Open a position first to receive or pay simulated 8h funding.")
            }
            return
        }
        val rates = state.tickers.mapValues { it.value.fundingRate }
        val marks = state.tickers.mapValues { it.value.markPrice }
        viewModelScope.launch {
            repository.settleSimulatedFunding(currentUserId, state.account, openPositions, rates, marks)
                .onSuccess { net ->
                    marketEngine.resetFundingCountdown()
                    val sign = if (net >= 0) "+" else ""
                    _events.tryEmit("Simulated Funding Settled: $sign${"%.2f".format(net)} USDT")
                }
                .onFailure { _events.tryEmit("Funding settlement error: ${it.localizedMessage}") }
        }
    }

    fun topUpVirtualFunds() {
        val state = uiState.value
        viewModelScope.launch {
            repository.topUpOrResetVirtualFunds(
                userId = currentUserId,
                account = state.account,
                positions = state.positions.map { it.position },
                openOrders = state.orders.filter { it.statusEnum() == OrderStatus.OPEN },
                resetAll = false
            ).onSuccess { _events.tryEmit("Added +$25,000.00 Virtual USDT") }
                .onFailure { _events.tryEmit("Top-up failed: ${it.localizedMessage}") }
        }
    }

    fun resetPaperAccount() {
        val state = uiState.value
        viewModelScope.launch {
            repository.topUpOrResetVirtualFunds(
                userId = currentUserId,
                account = state.account,
                positions = state.positions.map { it.position },
                openOrders = state.orders.filter {
                    it.statusEnum() == OrderStatus.OPEN || it.statusEnum() == OrderStatus.PARTIALLY_FILLED
                },
                resetAll = true
            ).onSuccess {
                triggeredOrderIds.clear()
                _events.tryEmit("Paper account reset to $100,000.00 Virtual USDT")
            }.onFailure { _events.tryEmit("Reset failed: ${it.localizedMessage}") }
        }
    }

    private fun buildOrderRequest(
        symbol: String,
        input: OrderTicketInput,
        currentLastPrice: Double
    ): OrderRequest? {
        val qty = input.quantityText.toDoubleOrNull() ?: return null
        if (qty <= 0.0) return null
        val limitPx = if (input.orderType == OrderType.LIMIT || input.orderType == OrderType.STOP_LIMIT) {
            input.limitPriceText.toDoubleOrNull() ?: return null
        } else null
        val triggerPx = if (input.orderType == OrderType.STOP_MARKET || input.orderType == OrderType.STOP_LIMIT) {
            input.triggerPriceText.toDoubleOrNull() ?: return null
        } else null

        val tp = if (input.enableTpSl) input.takeProfitText.toDoubleOrNull()?.takeIf { it > 0.0 } else null
        val sl = if (input.enableTpSl) input.stopLossText.toDoubleOrNull()?.takeIf { it > 0.0 } else null
        val ts = if (input.enableTpSl) input.trailingStopText.toDoubleOrNull()?.takeIf { it > 0.0 } else null

        return OrderRequest(
            symbol = symbol,
            side = input.side,
            orderType = input.orderType,
            timeInForce = input.timeInForce,
            marginMode = input.marginMode,
            leverage = input.leverage,
            quantity = qty,
            limitPrice = limitPx,
            triggerPrice = triggerPx,
            postOnly = input.postOnly,
            reduceOnly = input.reduceOnly,
            takeProfitPrice = tp,
            stopLossPrice = sl,
            trailingStopPercent = ts
        )
    }

    private suspend fun evaluateAutomatedTriggers(tickers: Map<String, MarketTicker>) {
        if (processingLock.value) return
        val state = uiState.value
        if (state.loadState != TerminalLoadState.Ready) return

        processingLock.value = true
        try {
            val allPositions = state.positions.map { it.position }

            // 1. Check Liquidation, TP, SL, and Trailing Stop on Open Positions
            for (pm in state.positions) {
                val pos = pm.position
                if (pos.id in triggeredOrderIds) continue
                val ticker = tickers[pos.symbol] ?: continue
                val spec = marketEngine.getContract(pos.symbol)
                val mark = ticker.markPrice
                val side = pos.positionSideEnum()

                // Liquidation check
                val isLiquidated = pm.effectiveLiqPrice > 0.0 && (
                    (side == PositionSide.LONG && mark <= pm.effectiveLiqPrice) ||
                        (side == PositionSide.SHORT && mark >= pm.effectiveLiqPrice)
                    )
                if (isLiquidated) {
                    triggeredOrderIds.add(pos.id)
                    repository.liquidatePosition(currentUserId, pos, state.account, mark)
                        .onSuccess {
                            _events.tryEmit("LIQUIDATED: ${pos.symbol} ${pos.side} @ ${Formatters.formatPrice(mark, spec)}")
                        }
                    return
                }

                // Take Profit check
                val tp = pos.takeProfitPrice
                if (tp != null && ((side == PositionSide.LONG && mark >= tp) || (side == PositionSide.SHORT && mark <= tp))) {
                    triggeredOrderIds.add(pos.id)
                    repository.closePosition(
                        userId = currentUserId,
                        position = pos,
                        spec = spec,
                        account = state.account,
                        allPositions = allPositions,
                        closeQuantity = pos.size,
                        executionPrice = ticker.lastPrice,
                        isLimitClose = false,
                        noteReason = "Take Profit"
                    ).onSuccess {
                        _events.tryEmit("Take Profit Triggered: ${pos.symbol} closed @ ${Formatters.formatPrice(ticker.lastPrice, spec)}")
                    }
                    return
                }

                // Stop Loss check
                val sl = pos.stopLossPrice
                if (sl != null && ((side == PositionSide.LONG && mark <= sl) || (side == PositionSide.SHORT && mark >= sl))) {
                    triggeredOrderIds.add(pos.id)
                    repository.closePosition(
                        userId = currentUserId,
                        position = pos,
                        spec = spec,
                        account = state.account,
                        allPositions = allPositions,
                        closeQuantity = pos.size,
                        executionPrice = ticker.lastPrice,
                        isLimitClose = false,
                        noteReason = "Stop Loss"
                    ).onSuccess {
                        _events.tryEmit("Stop Loss Triggered: ${pos.symbol} closed @ ${Formatters.formatPrice(ticker.lastPrice, spec)}")
                    }
                    return
                }

                // Trailing Stop check
                val tsPct = pos.trailingStopPercent
                if (tsPct != null && tsPct > 0.0) {
                    val prevWm = pos.trailingWaterMarkPrice ?: pos.entryPrice
                    val newWm = if (side == PositionSide.LONG) max(prevWm, mark) else min(prevWm, mark)
                    val triggerThreshold = if (side == PositionSide.LONG) {
                        newWm * (1.0 - tsPct / 100.0)
                    } else {
                        newWm * (1.0 + tsPct / 100.0)
                    }
                    val hitTrailing = (side == PositionSide.LONG && mark <= triggerThreshold) ||
                        (side == PositionSide.SHORT && mark >= triggerThreshold)

                    if (hitTrailing) {
                        triggeredOrderIds.add(pos.id)
                        repository.closePosition(
                            userId = currentUserId,
                            position = pos,
                            spec = spec,
                            account = state.account,
                            allPositions = allPositions,
                            closeQuantity = pos.size,
                            executionPrice = ticker.lastPrice,
                            isLimitClose = false,
                            noteReason = "Trailing Stop (${tsPct}%)"
                        ).onSuccess {
                            _events.tryEmit("Trailing Stop Triggered: ${pos.symbol} @ ${Formatters.formatPrice(ticker.lastPrice, spec)}")
                        }
                        return
                    } else if ((side == PositionSide.LONG && newWm > prevWm * 1.0005) ||
                        (side == PositionSide.SHORT && newWm < prevWm * 0.9995)
                    ) {
                        repository.updateTrailingWaterMark(currentUserId, pos.id, newWm)
                    }
                }
            }

            // 2. Check Open Limit, Stop Market, Stop Limit Orders
            val openOrders = state.orders.filter {
                val st = it.statusEnum()
                (st == OrderStatus.OPEN || st == OrderStatus.PARTIALLY_FILLED) && it.id !in triggeredOrderIds
            }
            for (ord in openOrders) {
                val ticker = tickers[ord.symbol] ?: continue
                val spec = marketEngine.getContract(ord.symbol)
                val side = ord.sideEnum()

                if (ord.reduceOnly) {
                    val opp = allPositions.firstOrNull {
                        it.symbol == ord.symbol &&
                            ((side == OrderSide.BUY && it.positionSideEnum() == PositionSide.SHORT) ||
                                (side == OrderSide.SELL && it.positionSideEnum() == PositionSide.LONG))
                    }
                    if (opp == null) {
                        triggeredOrderIds.add(ord.id)
                        repository.cancelOrder(currentUserId, ord.id, "Reduce-only cancelled: no opposite position")
                        return
                    }
                }

                when (ord.orderTypeEnum()) {
                    OrderType.LIMIT -> {
                        val lp = ord.limitPrice ?: continue
                        val shouldFill = (side == OrderSide.BUY && ticker.lastPrice <= lp) ||
                            (side == OrderSide.SELL && ticker.lastPrice >= lp)
                        if (shouldFill) {
                            triggeredOrderIds.add(ord.id)
                            repository.fillTriggeredOrder(
                                userId = currentUserId,
                                order = ord,
                                spec = spec,
                                account = state.account,
                                existingPositions = allPositions,
                                fillPrice = lp,
                                role = LiquidityRole.MAKER
                            ).onSuccess {
                                marketEngine.recordUserMarketPrint(spec.symbol, lp, ord.quantity, side)
                                _events.tryEmit("Limit Filled: ${ord.side} ${ord.quantity} ${spec.baseAsset} @ ${Formatters.formatPrice(lp, spec)}")
                            }
                            return
                        }
                    }
                    OrderType.STOP_MARKET -> {
                        val trig = ord.triggerPrice ?: continue
                        val triggered = (side == OrderSide.BUY && ticker.markPrice >= trig) ||
                            (side == OrderSide.SELL && ticker.markPrice <= trig)
                        if (triggered) {
                            triggeredOrderIds.add(ord.id)
                            repository.fillTriggeredOrder(
                                userId = currentUserId,
                                order = ord,
                                spec = spec,
                                account = state.account,
                                existingPositions = allPositions,
                                fillPrice = ticker.lastPrice,
                                role = LiquidityRole.TAKER
                            ).onSuccess {
                                marketEngine.recordUserMarketPrint(spec.symbol, ticker.lastPrice, ord.quantity, side)
                                _events.tryEmit("Stop Market Triggered: ${ord.side} ${ord.quantity} ${spec.baseAsset} @ ${Formatters.formatPrice(ticker.lastPrice, spec)}")
                            }
                            return
                        }
                    }
                    OrderType.STOP_LIMIT -> {
                        val trig = ord.triggerPrice ?: continue
                        val lp = ord.limitPrice ?: trig
                        val triggered = (side == OrderSide.BUY && ticker.markPrice >= trig) ||
                            (side == OrderSide.SELL && ticker.markPrice <= trig)
                        val limitCrossed = (side == OrderSide.BUY && ticker.lastPrice <= lp) ||
                            (side == OrderSide.SELL && ticker.lastPrice >= lp)
                        if (triggered && limitCrossed) {
                            triggeredOrderIds.add(ord.id)
                            repository.fillTriggeredOrder(
                                userId = currentUserId,
                                order = ord,
                                spec = spec,
                                account = state.account,
                                existingPositions = allPositions,
                                fillPrice = lp,
                                role = LiquidityRole.MAKER
                            ).onSuccess {
                                marketEngine.recordUserMarketPrint(spec.symbol, lp, ord.quantity, side)
                                _events.tryEmit("Stop Limit Filled: ${ord.side} ${ord.quantity} ${spec.baseAsset} @ ${Formatters.formatPrice(lp, spec)}")
                            }
                            return
                        }
                    }
                    OrderType.MARKET -> Unit
                }
            }
        } finally {
            processingLock.value = false
        }
    }

    private companion object {
        const val TAG = "TradingVM"
    }
}
