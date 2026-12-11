package com.example

import com.example.engine.MarketDataEngine
import com.example.engine.PaperTradingCalculator
import com.example.model.AccountSummary
import com.example.model.ContractSpec
import com.example.model.LiquidityRole
import com.example.model.MarginMode
import com.example.model.MarketTicker
import com.example.model.OrderBookLevel
import com.example.model.OrderBookSnapshot
import com.example.model.OrderRequest
import com.example.model.OrderSide
import com.example.model.OrderType
import com.example.model.Position
import com.example.model.PositionSide
import com.example.model.TimeInForce
import com.example.model.TradeFill
import com.example.model.UserAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperTradingCalculatorTest {

    private val btcSpec = ContractSpec(
        symbol = "BTC-PERP",
        baseAsset = "BTC",
        quoteAsset = "USDT",
        category = "Layer 1",
        maxLeverage = 100,
        tickSize = 0.5,
        stepSize = 0.001,
        mmrBase = 0.004,
        initialPrice = 95_000.0,
        volatilityPerTick = 0.0005,
        priceDecimals = 1,
        qtyDecimals = 3
    )

    private val sampleTicker = MarketTicker(
        symbol = "BTC-PERP",
        lastPrice = 95_000.0,
        markPrice = 95_010.0,
        indexPrice = 95_005.0,
        open24h = 94_000.0,
        high24h = 96_000.0,
        low24h = 93_500.0,
        volume24hUsdt = 500_000_000.0,
        openInterestUsdt = 120_000_000.0,
        fundingRate = 0.0001,
        nextFundingTimeMs = System.currentTimeMillis() + 3_600_000L
    )

    private val sampleBook = OrderBookSnapshot(
        symbol = "BTC-PERP",
        asks = listOf(
            OrderBookLevel(95_005.0, 2.0, 2.0, 0.5f),
            OrderBookLevel(95_010.0, 5.0, 7.0, 1.0f)
        ),
        bids = listOf(
            OrderBookLevel(94_995.0, 2.0, 2.0, 0.5f),
            OrderBookLevel(94_990.0, 5.0, 7.0, 1.0f)
        ),
        bestAsk = 95_005.0,
        bestBid = 94_995.0,
        spread = 10.0,
        spreadPercent = 0.0105,
        tickGrouping = 0.5
    )

    @Test
    fun `initial margin, fees, and unrealized PnL calculations are accurate`() {
        val margin = PaperTradingCalculator.calculateInitialMargin(notionalUsdt = 95_000.0, leverage = 50)
        assertEquals(1_900.0, margin, 1e-6)

        val makerFee = PaperTradingCalculator.calculateFee(10_000.0, LiquidityRole.MAKER)
        val takerFee = PaperTradingCalculator.calculateFee(10_000.0, LiquidityRole.TAKER)
        assertEquals(2.0, makerFee, 1e-6)
        assertEquals(5.0, takerFee, 1e-6)

        val longPnl = PaperTradingCalculator.calculateUnrealizedPnl(PositionSide.LONG, 2.0, 95_000.0, 96_500.0)
        assertEquals(3_000.0, longPnl, 1e-6)

        val shortPnl = PaperTradingCalculator.calculateUnrealizedPnl(PositionSide.SHORT, 2.0, 95_000.0, 94_000.0)
        assertEquals(2_000.0, shortPnl, 1e-6)
    }

    @Test
    fun `isolated and cross liquidation prices behave monotonically with margin`() {
        val liqLong10x = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
            side = PositionSide.LONG,
            entryPrice = 100_000.0,
            size = 1.0,
            isolatedMargin = 10_000.0,
            mmr = 0.005
        )
        val liqLong50x = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
            side = PositionSide.LONG,
            entryPrice = 100_000.0,
            size = 1.0,
            isolatedMargin = 2_000.0,
            mmr = 0.005
        )
        assertTrue(liqLong50x > liqLong10x)
        assertTrue(liqLong10x < 100_000.0)

        val liqShort = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
            side = PositionSide.SHORT,
            entryPrice = 100_000.0,
            size = 1.0,
            isolatedMargin = 10_000.0,
            mmr = 0.005
        )
        assertTrue(liqShort > 100_000.0)
    }

    @Test
    fun `order validation enforces postOnly, reduceOnly, FOK liquidity, and margin sufficiency`() {
        val accountSummary = AccountSummary(10_000.0, 10_000.0, 10_000.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)

        // Post Only crossing bestAsk must be rejected
        val badPostOnly = PaperTradingCalculator.validateOrder(
            OrderRequest(
                symbol = "BTC-PERP",
                side = OrderSide.BUY,
                orderType = OrderType.LIMIT,
                timeInForce = TimeInForce.GTC,
                marginMode = MarginMode.ISOLATED,
                leverage = 10,
                quantity = 0.1,
                limitPrice = 95_010.0,
                postOnly = true
            ),
            btcSpec, sampleTicker, sampleBook, accountSummary, emptyList()
        )
        assertFalse(badPostOnly.valid)

        // Reduce Only without open opposite position must be rejected
        val badReduceOnly = PaperTradingCalculator.validateOrder(
            OrderRequest(
                symbol = "BTC-PERP",
                side = OrderSide.SELL,
                orderType = OrderType.MARKET,
                timeInForce = TimeInForce.GTC,
                marginMode = MarginMode.ISOLATED,
                leverage = 10,
                quantity = 0.1,
                reduceOnly = true
            ),
            btcSpec, sampleTicker, sampleBook, accountSummary, emptyList()
        )
        assertFalse(badReduceOnly.valid)

        // FOK exceeding book liquidity (asks have 7.0 total) must be rejected
        val badFok = PaperTradingCalculator.validateOrder(
            OrderRequest(
                symbol = "BTC-PERP",
                side = OrderSide.BUY,
                orderType = OrderType.LIMIT,
                timeInForce = TimeInForce.FOK,
                marginMode = MarginMode.ISOLATED,
                leverage = 100,
                quantity = 10.0,
                limitPrice = 95_010.0
            ),
            btcSpec, sampleTicker, sampleBook, accountSummary, emptyList()
        )
        assertFalse(badFok.valid)

        // Valid 100x Market Buy within available margin
        val valid100x = PaperTradingCalculator.validateOrder(
            OrderRequest(
                symbol = "BTC-PERP",
                side = OrderSide.BUY,
                orderType = OrderType.MARKET,
                timeInForce = TimeInForce.GTC,
                marginMode = MarginMode.ISOLATED,
                leverage = 100,
                quantity = 0.5,
                takeProfitPrice = 98_000.0,
                stopLossPrice = 94_200.0
            ),
            btcSpec, sampleTicker, sampleBook, accountSummary, emptyList()
        )
        assertTrue(valid100x.valid)
        assertTrue(valid100x.willExecuteImmediately)
        assertTrue(valid100x.estimatedLiquidationPrice in 90_000.0..95_000.0)
    }

    @Test
    fun `market engine seeds candles and technical indicators cleanly`() {
        val engine = MarketDataEngine()
        val candles = engine.candles.value["BTC-PERP" to com.example.model.ChartTimeframe.M15]
        assertNotNull(candles)
        assertEquals(180, candles!!.size)

        val indicators = MarketDataEngine.computeTechnicalIndicators(candles)
        assertNotNull(indicators.ma7.last())
        assertNotNull(indicators.ma25.last())
        assertNotNull(indicators.bollUpper.last())
        assertNotNull(indicators.rsi14.last())
        assertNotNull(indicators.macdLine.last())
    }

    @Test
    fun `portfolio analytics computes win rate and profit factor accurately`() {
        val trades = listOf(
            TradeFill(symbol = "BTC-PERP", realizedPnl = 500.0, closingTrade = true),
            TradeFill(symbol = "ETH-PERP", realizedPnl = -200.0, closingTrade = true),
            TradeFill(symbol = "SOL-PERP", realizedPnl = 300.0, closingTrade = true)
        )
        val analytics = PaperTradingCalculator.computePortfolioAnalytics(
            initialDeposit = 100_000.0,
            account = UserAccount(walletBalance = 100_600.0),
            positions = listOf(
                Position(symbol = "BTC-PERP", side = "LONG", size = 0.1, entryPrice = 95_000.0)
            ),
            trades = trades,
            transactions = emptyList(),
            tickers = mapOf("BTC-PERP" to sampleTicker)
        )
        assertEquals(2, analytics.winningTrades)
        assertEquals(1, analytics.losingTrades)
        assertEquals(66.666, analytics.winRatePercent, 0.1)
        assertEquals(4.0, analytics.profitFactor, 0.01)
    }
}
