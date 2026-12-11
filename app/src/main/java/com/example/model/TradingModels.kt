package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class OrderSide { BUY, SELL }
enum class PositionSide { LONG, SHORT }
enum class MarginMode { ISOLATED, CROSS }
enum class OrderType { MARKET, LIMIT, STOP_MARKET, STOP_LIMIT }
enum class TimeInForce { GTC, IOC, FOK }
enum class OrderStatus { OPEN, PARTIALLY_FILLED, FILLED, CANCELLED, REJECTED }
enum class LiquidityRole { MAKER, TAKER }
enum class TransactionType {
    VIRTUAL_DEPOSIT,
    REALIZED_PNL,
    TRADING_FEE,
    FUNDING,
    LIQUIDATION,
    MARGIN_ADJUST
}

enum class ChartTimeframe(val label: String, val intervalMs: Long) {
    M1("1m", 60_000L),
    M5("5m", 300_000L),
    M15("15m", 900_000L),
    H1("1h", 3_600_000L),
    H4("4h", 14_400_000L),
    D1("1D", 86_400_000L)
}

enum class DrawingTool(val label: String) {
    CROSSHAIR("Crosshair"),
    TRENDLINE("Trendline"),
    HORIZONTAL_LINE("H-Ray"),
    FIB_RETRACEMENT("Fib")
}

enum class IndicatorType(val label: String) {
    MA("MA(7/25)"),
    EMA("EMA(12/26)"),
    BOLL("BOLL(20)"),
    VOL("VOL"),
    RSI("RSI(14)"),
    MACD("MACD")
}

inline fun <reified T : Enum<T>> safeEnumValueOf(raw: String?, default: T): T {
    return enumValues<T>().firstOrNull { it.name == raw } ?: default
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val walletBalance: Double = 100_000.0,
    val realizedPnlTotal: Double = 0.0,
    val totalFeesPaid: Double = 0.0,
    val totalFundingNet: Double = 0.0,
    val favoriteSymbols: List<String> = listOf("BTC-PERP", "ETH-PERP", "SOL-PERP"),
    val selectedSymbol: String = "BTC-PERP",
    val defaultMarginMode: String = MarginMode.ISOLATED.name,
    val defaultLeverage: Long = 10L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun marginModeEnum(): MarginMode = safeEnumValueOf(defaultMarginMode, MarginMode.ISOLATED)
}

@Keep
@IgnoreExtraProperties
data class Position(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val side: String = PositionSide.LONG.name,
    val marginMode: String = MarginMode.ISOLATED.name,
    val leverage: Long = 10L,
    val size: Double = 0.0,
    val entryPrice: Double = 0.0,
    val isolatedMargin: Double = 0.0,
    val maintenanceMarginRate: Double = 0.005,
    val liquidationPrice: Double = 0.0,
    val takeProfitPrice: Double? = null,
    val stopLossPrice: Double? = null,
    val trailingStopPercent: Double? = null,
    val trailingWaterMarkPrice: Double? = null,
    val realizedPnl: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun positionSideEnum(): PositionSide = safeEnumValueOf(side, PositionSide.LONG)
    fun marginModeEnum(): MarginMode = safeEnumValueOf(marginMode, MarginMode.ISOLATED)
}

@Keep
@IgnoreExtraProperties
data class Order(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val side: String = OrderSide.BUY.name,
    val orderType: String = OrderType.LIMIT.name,
    val timeInForce: String = TimeInForce.GTC.name,
    val marginMode: String = MarginMode.ISOLATED.name,
    val leverage: Long = 10L,
    val quantity: Double = 0.0,
    val filledQuantity: Double = 0.0,
    val limitPrice: Double? = null,
    val triggerPrice: Double? = null,
    val avgFillPrice: Double? = null,
    val frozenMargin: Double = 0.0,
    val postOnly: Boolean = false,
    val reduceOnly: Boolean = false,
    val takeProfitPrice: Double? = null,
    val stopLossPrice: Double? = null,
    val trailingStopPercent: Double? = null,
    val status: String = OrderStatus.OPEN.name,
    val rejectReason: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun sideEnum(): OrderSide = safeEnumValueOf(side, OrderSide.BUY)
    fun orderTypeEnum(): OrderType = safeEnumValueOf(orderType, OrderType.LIMIT)
    fun timeInForceEnum(): TimeInForce = safeEnumValueOf(timeInForce, TimeInForce.GTC)
    fun marginModeEnum(): MarginMode = safeEnumValueOf(marginMode, MarginMode.ISOLATED)
    fun statusEnum(): OrderStatus = safeEnumValueOf(status, OrderStatus.OPEN)
}

@Keep
@IgnoreExtraProperties
data class TradeFill(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderId: String = "",
    val symbol: String = "",
    val side: String = OrderSide.BUY.name,
    val positionSide: String = PositionSide.LONG.name,
    val price: Double = 0.0,
    val quantity: Double = 0.0,
    val notionalValue: Double = 0.0,
    val fee: Double = 0.0,
    val liquidityRole: String = LiquidityRole.TAKER.name,
    val realizedPnl: Double = 0.0,
    val closingTrade: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun sideEnum(): OrderSide = safeEnumValueOf(side, OrderSide.BUY)
    fun positionSideEnum(): PositionSide = safeEnumValueOf(positionSide, PositionSide.LONG)
    fun liquidityRoleEnum(): LiquidityRole = safeEnumValueOf(liquidityRole, LiquidityRole.TAKER)
}

@Keep
@IgnoreExtraProperties
data class WalletTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val txType: String = TransactionType.VIRTUAL_DEPOSIT.name,
    val amount: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun txTypeEnum(): TransactionType = safeEnumValueOf(txType, TransactionType.VIRTUAL_DEPOSIT)
}

data class ContractSpec(
    val symbol: String,
    val baseAsset: String,
    val quoteAsset: String = "USDT",
    val category: String,
    val maxLeverage: Int,
    val tickSize: Double,
    val stepSize: Double,
    val mmrBase: Double,
    val initialPrice: Double,
    val volatilityPerTick: Double,
    val priceDecimals: Int,
    val qtyDecimals: Int
)

data class MarketTicker(
    val symbol: String,
    val lastPrice: Double,
    val markPrice: Double,
    val indexPrice: Double,
    val open24h: Double,
    val high24h: Double,
    val low24h: Double,
    val volume24hUsdt: Double,
    val openInterestUsdt: Double,
    val fundingRate: Double,
    val nextFundingTimeMs: Long
) {
    val change24hPercent: Double
        get() = if (open24h > 0.0) ((lastPrice - open24h) / open24h) * 100.0 else 0.0
}

data class OrderBookLevel(
    val price: Double,
    val size: Double,
    val total: Double,
    val depthRatio: Float
)

data class OrderBookSnapshot(
    val symbol: String,
    val asks: List<OrderBookLevel>,
    val bids: List<OrderBookLevel>,
    val bestAsk: Double,
    val bestBid: Double,
    val spread: Double,
    val spreadPercent: Double,
    val tickGrouping: Double
)

data class MarketTrade(
    val id: String,
    val symbol: String,
    val price: Double,
    val size: Double,
    val side: OrderSide,
    val timestampMs: Long
)

data class Candle(
    val timeMs: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

data class ChartDrawing(
    val id: String,
    val symbol: String,
    val tool: DrawingTool,
    val startIndex: Int,
    val startPrice: Double,
    val endIndex: Int,
    val endPrice: Double
)

data class TechnicalIndicatorData(
    val ma7: List<Double?>,
    val ma25: List<Double?>,
    val ema12: List<Double?>,
    val ema26: List<Double?>,
    val bollUpper: List<Double?>,
    val bollMid: List<Double?>,
    val bollLower: List<Double?>,
    val rsi14: List<Double?>,
    val macdLine: List<Double?>,
    val macdSignal: List<Double?>,
    val macdHist: List<Double?>
)

data class AccountSummary(
    val walletBalance: Double,
    val totalEquity: Double,
    val availableBalance: Double,
    val usedMargin: Double,
    val maintenanceMargin: Double,
    val marginRatioPercent: Double,
    val totalUnrealizedPnl: Double,
    val isolatedUsedMargin: Double,
    val crossUsedMargin: Double,
    val frozenOrderMargin: Double
)

data class PositionMetrics(
    val position: Position,
    val markPrice: Double,
    val unrealizedPnl: Double,
    val roePercent: Double,
    val notionalUsdt: Double,
    val effectiveMargin: Double,
    val effectiveLiqPrice: Double,
    val maintenanceMargin: Double,
    val marginRatioPercent: Double
)

data class OrderRequest(
    val symbol: String,
    val side: OrderSide,
    val orderType: OrderType,
    val timeInForce: TimeInForce,
    val marginMode: MarginMode,
    val leverage: Int,
    val quantity: Double,
    val limitPrice: Double? = null,
    val triggerPrice: Double? = null,
    val postOnly: Boolean = false,
    val reduceOnly: Boolean = false,
    val takeProfitPrice: Double? = null,
    val stopLossPrice: Double? = null,
    val trailingStopPercent: Double? = null
)

data class OrderValidationResult(
    val valid: Boolean,
    val errorMessage: String? = null,
    val estimatedFillPrice: Double = 0.0,
    val notionalUsdt: Double = 0.0,
    val requiredInitialMargin: Double = 0.0,
    val estimatedFee: Double = 0.0,
    val estimatedLiquidationPrice: Double = 0.0,
    val willExecuteImmediately: Boolean = false
)

data class PortfolioAnalytics(
    val totalTrades: Int = 0,
    val closingTradesCount: Int = 0,
    val winningTrades: Int = 0,
    val losingTrades: Int = 0,
    val winRatePercent: Double = 0.0,
    val profitFactor: Double = 0.0,
    val avgWin: Double = 0.0,
    val avgLoss: Double = 0.0,
    val bestTrade: Double = 0.0,
    val worstTrade: Double = 0.0,
    val maxDrawdownPercent: Double = 0.0,
    val longExposureUsdt: Double = 0.0,
    val shortExposureUsdt: Double = 0.0,
    val symbolExposure: Map<String, Double> = emptyMap(),
    val equityCurve: List<Pair<Long, Double>> = emptyList()
)
