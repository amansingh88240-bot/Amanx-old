package com.example.engine

import com.example.model.Candle
import com.example.model.ChartTimeframe
import com.example.model.ContractSpec
import com.example.model.MarketTicker
import com.example.model.MarketTrade
import com.example.model.OrderBookLevel
import com.example.model.OrderBookSnapshot
import com.example.model.OrderSide
import com.example.model.TechnicalIndicatorData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Simulated Real-Time Derivatives Market Data Engine.
 * Clearly identified as simulated paper-trading market data, order book depth, and funding ticks.
 */
class MarketDataEngine {

    val contracts: List<ContractSpec> = listOf(
        ContractSpec("BTC-PERP", "BTC", "USDT", "Layer 1", 100, 0.5, 0.001, 0.004, 96420.0, 0.00055, 1, 3),
        ContractSpec("ETH-PERP", "ETH", "USDT", "Layer 1", 100, 0.1, 0.01, 0.0045, 3485.0, 0.00075, 2, 2),
        ContractSpec("SOL-PERP", "SOL", "USDT", "Layer 1", 75, 0.05, 0.1, 0.006, 218.40, 0.0011, 2, 1),
        ContractSpec("XRP-PERP", "XRP", "USDT", "Payments", 50, 0.0005, 1.0, 0.008, 2.4150, 0.0012, 4, 0),
        ContractSpec("DOGE-PERP", "DOGE", "USDT", "Meme", 50, 0.0001, 10.0, 0.01, 0.3840, 0.0015, 4, 0),
        ContractSpec("AVAX-PERP", "AVAX", "USDT", "Layer 1", 50, 0.01, 0.1, 0.008, 44.65, 0.0012, 2, 1),
        ContractSpec("LINK-PERP", "LINK", "USDT", "DeFi", 50, 0.005, 0.1, 0.008, 23.85, 0.0011, 3, 1),
        ContractSpec("ARB-PERP", "ARB", "USDT", "Layer 2", 50, 0.0005, 1.0, 0.01, 1.0850, 0.0014, 4, 0)
    )

    private val contractMap = contracts.associateBy { it.symbol }
    private val rng = Random(42069L)

    private val _tickers = MutableStateFlow<Map<String, MarketTicker>>(emptyMap())
    val tickers: StateFlow<Map<String, MarketTicker>> = _tickers.asStateFlow()

    private val _orderBooks = MutableStateFlow<Map<String, OrderBookSnapshot>>(emptyMap())
    val orderBooks: StateFlow<Map<String, OrderBookSnapshot>> = _orderBooks.asStateFlow()

    private val _recentTrades = MutableStateFlow<Map<String, List<MarketTrade>>>(emptyMap())
    val recentTrades: StateFlow<Map<String, List<MarketTrade>>> = _recentTrades.asStateFlow()

    private val _candles = MutableStateFlow<Map<Pair<String, ChartTimeframe>, List<Candle>>>(emptyMap())
    val candles: StateFlow<Map<Pair<String, ChartTimeframe>, List<Candle>>> = _candles.asStateFlow()

    private val _tickGrouping = MutableStateFlow<Map<String, Double>>(emptyMap())
    val tickGrouping: StateFlow<Map<String, Double>> = _tickGrouping.asStateFlow()

    private val _fundingCountdownSeconds = MutableStateFlow(8 * 3600L - 1245L)
    val fundingCountdownSeconds: StateFlow<Long> = _fundingCountdownSeconds.asStateFlow()

    private var feedJob: Job? = null

    init {
        seedInitialMarkets()
    }

    fun getContract(symbol: String): ContractSpec = contractMap[symbol] ?: contracts.first()

    fun setTickGrouping(symbol: String, grouping: Double) {
        _tickGrouping.update { it + (symbol to grouping) }
        val ticker = _tickers.value[symbol] ?: return
        val spec = getContract(symbol)
        _orderBooks.update { it + (symbol to generateOrderBook(spec, ticker.lastPrice, grouping)) }
    }

    fun getAvailableTickGroupings(spec: ContractSpec): List<Double> {
        return listOf(spec.tickSize, spec.tickSize * 2.0, spec.tickSize * 5.0, spec.tickSize * 10.0)
    }

    private fun seedInitialMarkets() {
        val now = System.currentTimeMillis()
        val initialTickers = mutableMapOf<String, MarketTicker>()
        val initialBooks = mutableMapOf<String, OrderBookSnapshot>()
        val initialTrades = mutableMapOf<String, List<MarketTrade>>()
        val initialCandles = mutableMapOf<Pair<String, ChartTimeframe>, List<Candle>>()
        val initialGrouping = mutableMapOf<String, Double>()

        val nextFunding = now + _fundingCountdownSeconds.value * 1000L

        for (spec in contracts) {
            initialGrouping[spec.symbol] = spec.tickSize

            // Seed 180 candles per timeframe ending at initialPrice
            for (tf in ChartTimeframe.entries) {
                initialCandles[spec.symbol to tf] = generateHistoricalCandles(spec, tf, now, 180)
            }

            val h1Candles = initialCandles[spec.symbol to ChartTimeframe.H1] ?: emptyList()
            val last24h = h1Candles.takeLast(24)
            val currentPrice = h1Candles.lastOrNull()?.close ?: spec.initialPrice
            val open24 = last24h.firstOrNull()?.open ?: (currentPrice * 0.985)
            val high24 = max(last24h.maxOfOrNull { it.high } ?: currentPrice, currentPrice)
            val low24 = min(last24h.minOfOrNull { it.low } ?: currentPrice, currentPrice)
            val vol24 = last24h.sumOf { it.volume * it.close }

            val indexPrice = roundToTick(currentPrice * (1.0 + rng.nextDouble(-0.0004, 0.0004)), spec.tickSize)
            val fundingRate = rng.nextDouble(-0.00018, 0.00032)
            val markPrice = roundToTick(indexPrice * (1.0 + fundingRate * 0.65), spec.tickSize)

            initialTickers[spec.symbol] = MarketTicker(
                symbol = spec.symbol,
                lastPrice = currentPrice,
                markPrice = markPrice,
                indexPrice = indexPrice,
                open24h = open24,
                high24h = high24,
                low24h = low24,
                volume24hUsdt = vol24.coerceAtLeast(15_000_000.0),
                openInterestUsdt = vol24 * 0.42,
                fundingRate = fundingRate,
                nextFundingTimeMs = nextFunding
            )

            initialBooks[spec.symbol] = generateOrderBook(spec, currentPrice, spec.tickSize)

            val tradesList = (0 until 24).map { idx ->
                val side = if (rng.nextBoolean()) OrderSide.BUY else OrderSide.SELL
                val px = roundToTick(
                    currentPrice * (1.0 + rng.nextDouble(-0.0006, 0.0006)),
                    spec.tickSize
                )
                val qty = roundQty(spec, rng.nextDouble(0.05, 3.5) * (1000.0 / spec.initialPrice).coerceAtLeast(0.01))
                MarketTrade(
                    id = "seed_${spec.symbol}_$idx",
                    symbol = spec.symbol,
                    price = px,
                    size = qty,
                    side = side,
                    timestampMs = now - (24 - idx) * 1800L
                )
            }.reversed()
            initialTrades[spec.symbol] = tradesList
        }

        _tickGrouping.value = initialGrouping
        _tickers.value = initialTickers
        _orderBooks.value = initialBooks
        _recentTrades.value = initialTrades
        _candles.value = initialCandles
    }

    fun start(scope: CoroutineScope) {
        if (feedJob?.isActive == true) return
        feedJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(850L)
                stepMarketTick()
            }
        }
    }

    fun stop() {
        feedJob?.cancel()
        feedJob = null
    }

    fun resetFundingCountdown() {
        _fundingCountdownSeconds.value = 8 * 3600L
    }

    /**
     * Allows user or paper engine to record an executed trade in the simulated tape.
     */
    fun recordUserMarketPrint(symbol: String, price: Double, size: Double, side: OrderSide) {
        val trade = MarketTrade(
            id = "usr_${System.nanoTime()}",
            symbol = symbol,
            price = price,
            size = size,
            side = side,
            timestampMs = System.currentTimeMillis()
        )
        _recentTrades.update { map ->
            val current = map[symbol].orEmpty()
            map + (symbol to (listOf(trade) + current).take(40))
        }
    }

    private fun stepMarketTick() {
        val now = System.currentTimeMillis()
        _fundingCountdownSeconds.update { if (it <= 1L) 8 * 3600L else it - 1L }

        val nextTickers = _tickers.value.toMutableMap()
        val nextBooks = _orderBooks.value.toMutableMap()
        val nextTrades = _recentTrades.value.toMutableMap()
        val nextCandles = _candles.value.toMutableMap()

        for (spec in contracts) {
            val prev = nextTickers[spec.symbol] ?: continue
            // Correlated slight mean reversion + random walk shock
            val drift = (spec.initialPrice - prev.lastPrice) / spec.initialPrice * 0.012
            val shock = (rng.nextDouble(-1.0, 1.0) + rng.nextDouble(-1.0, 1.0)) * 0.5 * spec.volatilityPerTick
            val rawNew = (prev.lastPrice * (1.0 + drift + shock)).coerceAtLeast(spec.tickSize * 10)
            val newLast = roundToTick(rawNew, spec.tickSize)

            val newIndex = roundToTick(
                prev.indexPrice * 0.72 + newLast * 0.28 + rng.nextDouble(-spec.tickSize, spec.tickSize),
                spec.tickSize
            )
            val newFunding = (prev.fundingRate + rng.nextDouble(-0.000012, 0.000012))
                .coerceIn(-0.00075, 0.00075)
            val basis = (newLast - newIndex) * 0.25
            val newMark = roundToTick((newIndex + basis).coerceAtLeast(spec.tickSize * 10), spec.tickSize)

            val tradeSide = if (newLast >= prev.lastPrice) OrderSide.BUY else OrderSide.SELL
            val tradeSize = roundQty(spec, rng.nextDouble(0.08, 4.2) * (1200.0 / spec.initialPrice).coerceAtLeast(0.005))
            val tickVolumeUsdt = newLast * tradeSize

            nextTickers[spec.symbol] = prev.copy(
                lastPrice = newLast,
                markPrice = newMark,
                indexPrice = newIndex,
                high24h = max(prev.high24h, newLast),
                low24h = min(prev.low24h, newLast),
                volume24hUsdt = prev.volume24hUsdt + tickVolumeUsdt,
                fundingRate = newFunding,
                nextFundingTimeMs = now + _fundingCountdownSeconds.value * 1000L
            )

            val grouping = _tickGrouping.value[spec.symbol] ?: spec.tickSize
            nextBooks[spec.symbol] = generateOrderBook(spec, newLast, grouping)

            if (rng.nextDouble() < 0.75) {
                val print = MarketTrade(
                    id = "mk_${spec.symbol}_${now}_${rng.nextInt(1000)}",
                    symbol = spec.symbol,
                    price = newLast,
                    size = tradeSize,
                    side = tradeSide,
                    timestampMs = now
                )
                nextTrades[spec.symbol] = (listOf(print) + nextTrades[spec.symbol].orEmpty()).take(40)
            }

            // Update all timeframes live candle
            for (tf in ChartTimeframe.entries) {
                val key = spec.symbol to tf
                val list = nextCandles[key] ?: continue
                if (list.isEmpty()) continue
                val lastCandle = list.last()
                val bucketStart = (now / tf.intervalMs) * tf.intervalMs
                if (bucketStart > lastCandle.timeMs) {
                    val newCandle = Candle(
                        timeMs = bucketStart,
                        open = lastCandle.close,
                        high = max(lastCandle.close, newLast),
                        low = min(lastCandle.close, newLast),
                        close = newLast,
                        volume = tradeSize
                    )
                    nextCandles[key] = (list.drop(1) + newCandle)
                } else {
                    val updated = lastCandle.copy(
                        high = max(lastCandle.high, newLast),
                        low = min(lastCandle.low, newLast),
                        close = newLast,
                        volume = lastCandle.volume + tradeSize
                    )
                    nextCandles[key] = list.dropLast(1) + updated
                }
            }
        }

        _tickers.value = nextTickers
        _orderBooks.value = nextBooks
        _recentTrades.value = nextTrades
        _candles.value = nextCandles
    }

    private fun generateHistoricalCandles(
        spec: ContractSpec,
        tf: ChartTimeframe,
        nowMs: Long,
        count: Int
    ): List<Candle> {
        val bucketNow = (nowMs / tf.intervalMs) * tf.intervalMs
        val tfVolMultiplier = sqrt(tf.intervalMs.toDouble() / 60_000.0).coerceIn(1.0, 14.0)
        val stepVol = spec.volatilityPerTick * 2.2 * tfVolMultiplier

        // Walk backward from initialPrice then reverse so latest candle sits near initialPrice
        val closes = DoubleArray(count)
        var price = spec.initialPrice
        for (i in count - 1 downTo 0) {
            closes[i] = roundToTick(price, spec.tickSize)
            val shock = (rng.nextDouble(-1.0, 1.0) + rng.nextDouble(-0.8, 0.8)) * stepVol
            price = (price / (1.0 + shock)).coerceAtLeast(spec.tickSize * 20)
        }

        val candles = ArrayList<Candle>(count)
        for (i in 0 until count) {
            val open = if (i == 0) roundToTick(closes[0] * (1.0 - stepVol * 0.3), spec.tickSize) else closes[i - 1]
            val close = closes[i]
            val wickUp = abs(rng.nextDouble()) * stepVol * close * 1.15
            val wickDown = abs(rng.nextDouble()) * stepVol * close * 1.15
            val high = roundToTick(max(open, close) + wickUp, spec.tickSize)
            val low = roundToTick((min(open, close) - wickDown).coerceAtLeast(spec.tickSize * 5), spec.tickSize)
            val baseVol = (200_000.0 / spec.initialPrice) * tfVolMultiplier * rng.nextDouble(0.45, 2.1)
            val candleTime = bucketNow - (count - 1 - i) * tf.intervalMs
            candles.add(Candle(candleTime, open, high, low, close, baseVol))
        }
        return candles
    }

    private fun generateOrderBook(
        spec: ContractSpec,
        midPrice: Double,
        grouping: Double
    ): OrderBookSnapshot {
        val levelsCount = 12
        val effectiveStep = max(spec.tickSize, grouping)
        val baseAsk = roundToTick(midPrice + effectiveStep * 0.5, effectiveStep)
        val baseBid = roundToTick(midPrice - effectiveStep * 0.5, effectiveStep).coerceAtLeast(effectiveStep)

        val asksRaw = mutableListOf<Pair<Double, Double>>()
        var askCum = 0.0
        for (i in 0 until levelsCount) {
            val px = roundToTick(baseAsk + i * effectiveStep, effectiveStep)
            val sizeBase = (1800.0 / spec.initialPrice).coerceAtLeast(0.05) *
                rng.nextDouble(0.4, 2.8) * (1.0 + i * 0.16)
            val sz = roundQty(spec, sizeBase)
            askCum += sz
            asksRaw.add(px to sz)
        }

        val bidsRaw = mutableListOf<Pair<Double, Double>>()
        var bidCum = 0.0
        for (i in 0 until levelsCount) {
            val px = roundToTick((baseBid - i * effectiveStep).coerceAtLeast(effectiveStep), effectiveStep)
            val sizeBase = (1800.0 / spec.initialPrice).coerceAtLeast(0.05) *
                rng.nextDouble(0.4, 2.8) * (1.0 + i * 0.16)
            val sz = roundQty(spec, sizeBase)
            bidCum += sz
            bidsRaw.add(px to sz)
        }

        val maxCum = max(askCum, bidCum).coerceAtLeast(1e-9)

        var runningAsk = 0.0
        val asks = asksRaw.map { (px, sz) ->
            runningAsk += sz
            OrderBookLevel(px, sz, runningAsk, (runningAsk / maxCum).toFloat().coerceIn(0.04f, 1f))
        }.reversed() // Highest ask at top, best ask closest to mid

        var runningBid = 0.0
        val bids = bidsRaw.map { (px, sz) ->
            runningBid += sz
            OrderBookLevel(px, sz, runningBid, (runningBid / maxCum).toFloat().coerceIn(0.04f, 1f))
        }

        val bestAsk = asksRaw.first().first
        val bestBid = bidsRaw.first().first
        val spread = (bestAsk - bestBid).coerceAtLeast(0.0)
        val spreadPct = if (midPrice > 0.0) (spread / midPrice) * 100.0 else 0.0

        return OrderBookSnapshot(
            symbol = spec.symbol,
            asks = asks,
            bids = bids,
            bestAsk = bestAsk,
            bestBid = bestBid,
            spread = spread,
            spreadPercent = spreadPct,
            tickGrouping = effectiveStep
        )
    }

    private fun roundToTick(price: Double, tick: Double): Double {
        if (tick <= 0.0) return price
        return round(price / tick) * tick
    }

    private fun roundQty(spec: ContractSpec, qty: Double): Double {
        val factor = 1.0 / spec.stepSize
        return (round(qty * factor) / factor).coerceAtLeast(spec.stepSize)
    }

    companion object {
        fun computeTechnicalIndicators(candles: List<Candle>): TechnicalIndicatorData {
            val closes = candles.map { it.close }
            val n = closes.size

            fun sma(period: Int): List<Double?> {
                val out = MutableList<Double?>(n) { null }
                var sum = 0.0
                for (i in closes.indices) {
                    sum += closes[i]
                    if (i >= period) sum -= closes[i - period]
                    if (i >= period - 1) out[i] = sum / period
                }
                return out
            }

            fun ema(period: Int): List<Double?> {
                val out = MutableList<Double?>(n) { null }
                if (n < period) return out
                val k = 2.0 / (period + 1.0)
                var prev = closes.take(period).average()
                out[period - 1] = prev
                for (i in period until n) {
                    prev = closes[i] * k + prev * (1.0 - k)
                    out[i] = prev
                }
                return out
            }

            val ma7 = sma(7)
            val ma25 = sma(25)
            val ema12 = ema(12)
            val ema26 = ema(26)

            // Bollinger Bands (20, 2)
            val bollMid = sma(20)
            val bollUpper = MutableList<Double?>(n) { null }
            val bollLower = MutableList<Double?>(n) { null }
            for (i in 19 until n) {
                val mean = bollMid[i] ?: continue
                var sq = 0.0
                for (j in i - 19..i) {
                    val d = closes[j] - mean
                    sq += d * d
                }
                val sd = sqrt(sq / 20.0)
                bollUpper[i] = mean + 2.0 * sd
                bollLower[i] = mean - 2.0 * sd
            }

            // RSI (14)
            val rsi14 = MutableList<Double?>(n) { null }
            if (n > 14) {
                var avgGain = 0.0
                var avgLoss = 0.0
                for (i in 1..14) {
                    val diff = closes[i] - closes[i - 1]
                    if (diff > 0) avgGain += diff else avgLoss += -diff
                }
                avgGain /= 14.0
                avgLoss /= 14.0
                rsi14[14] = if (avgLoss == 0.0) 100.0 else 100.0 - (100.0 / (1.0 + avgGain / avgLoss))
                for (i in 15 until n) {
                    val diff = closes[i] - closes[i - 1]
                    val gain = if (diff > 0) diff else 0.0
                    val loss = if (diff < 0) -diff else 0.0
                    avgGain = (avgGain * 13.0 + gain) / 14.0
                    avgLoss = (avgLoss * 13.0 + loss) / 14.0
                    rsi14[i] = if (avgLoss == 0.0) 100.0 else 100.0 - (100.0 / (1.0 + avgGain / avgLoss))
                }
            }

            // MACD (12, 26, 9)
            val macdLine = MutableList<Double?>(n) { null }
            val macdSignal = MutableList<Double?>(n) { null }
            val macdHist = MutableList<Double?>(n) { null }
            val validMacdIndices = mutableListOf<Int>()
            for (i in 0 until n) {
                val e12 = ema12[i]
                val e26 = ema26[i]
                if (e12 != null && e26 != null) {
                    macdLine[i] = e12 - e26
                    validMacdIndices.add(i)
                }
            }
            if (validMacdIndices.size >= 9) {
                val k9 = 2.0 / 10.0
                var sig = validMacdIndices.take(9).mapNotNull { macdLine[it] }.average()
                val firstSigIdx = validMacdIndices[8]
                macdSignal[firstSigIdx] = sig
                macdHist[firstSigIdx] = (macdLine[firstSigIdx] ?: 0.0) - sig
                for (k in 9 until validMacdIndices.size) {
                    val idx = validMacdIndices[k]
                    val mVal = macdLine[idx] ?: continue
                    sig = mVal * k9 + sig * (1.0 - k9)
                    macdSignal[idx] = sig
                    macdHist[idx] = mVal - sig
                }
            }

            return TechnicalIndicatorData(
                ma7 = ma7,
                ma25 = ma25,
                ema12 = ema12,
                ema26 = ema26,
                bollUpper = bollUpper,
                bollMid = bollMid,
                bollLower = bollLower,
                rsi14 = rsi14,
                macdLine = macdLine,
                macdSignal = macdSignal,
                macdHist = macdHist
            )
        }
    }
}
