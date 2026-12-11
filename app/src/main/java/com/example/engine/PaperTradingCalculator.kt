package com.example.engine

import com.example.model.AccountSummary
import com.example.model.ContractSpec
import com.example.model.LiquidityRole
import com.example.model.MarginMode
import com.example.model.MarketTicker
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
import com.example.model.TimeInForce
import com.example.model.TradeFill
import com.example.model.UserAccount
import com.example.model.WalletTransaction
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

object PaperTradingCalculator {

    const val MAKER_FEE_RATE = 0.0002 // 0.02%
    const val TAKER_FEE_RATE = 0.0005 // 0.05%
    const val LIQUIDATION_FEE_RATE = 0.005 // 0.50% simulated insurance clearance fee

    fun roundToTick(value: Double, tickSize: Double): Double {
        if (tickSize <= 0.0) return value
        return round(value / tickSize) * tickSize
    }

    fun calculateInitialMargin(notionalUsdt: Double, leverage: Int): Double {
        val safeLev = leverage.coerceIn(1, 100)
        return (notionalUsdt / safeLev.toDouble()).coerceAtLeast(0.0)
    }

    fun calculateFee(notionalUsdt: Double, role: LiquidityRole): Double {
        val rate = if (role == LiquidityRole.MAKER) MAKER_FEE_RATE else TAKER_FEE_RATE
        return (notionalUsdt * rate).coerceAtLeast(0.0)
    }

    fun calculateUnrealizedPnl(
        side: PositionSide,
        size: Double,
        entryPrice: Double,
        markPrice: Double
    ): Double {
        return when (side) {
            PositionSide.LONG -> (markPrice - entryPrice) * size
            PositionSide.SHORT -> (entryPrice - markPrice) * size
        }
    }

    fun calculateRoePercent(unrealizedPnl: Double, margin: Double): Double {
        if (margin <= 0.0) return 0.0
        return (unrealizedPnl / margin) * 100.0
    }

    fun calculateEffectiveMmr(spec: ContractSpec, notionalUsdt: Double): Double {
        return when {
            notionalUsdt > 2_000_000.0 -> spec.mmrBase * 3.0
            notionalUsdt > 500_000.0 -> spec.mmrBase * 2.0
            notionalUsdt > 100_000.0 -> spec.mmrBase * 1.4
            else -> spec.mmrBase
        }.coerceAtMost(0.25)
    }

    fun calculateIsolatedLiquidationPrice(
        side: PositionSide,
        entryPrice: Double,
        size: Double,
        isolatedMargin: Double,
        mmr: Double
    ): Double {
        if (size <= 0.0 || entryPrice <= 0.0) return 0.0
        val notional = entryPrice * size
        val maintenanceMargin = notional * mmr
        return when (side) {
            PositionSide.LONG -> {
                val denom = size * (1.0 - mmr)
                if (denom <= 0.0) 0.0
                else ((notional - isolatedMargin + maintenanceMargin) / denom).coerceAtLeast(0.0)
            }
            PositionSide.SHORT -> {
                val denom = size * (1.0 + mmr)
                if (denom <= 0.0) 0.0
                else ((notional + isolatedMargin - maintenanceMargin) / denom).coerceAtLeast(0.0)
            }
        }
    }

    fun calculateCrossLiquidationPrice(
        side: PositionSide,
        entryPrice: Double,
        size: Double,
        availableCrossBuffer: Double,
        positionInitialMargin: Double,
        mmr: Double
    ): Double {
        if (size <= 0.0 || entryPrice <= 0.0) return 0.0
        val effectiveMargin = (positionInitialMargin + availableCrossBuffer).coerceAtLeast(positionInitialMargin)
        return calculateIsolatedLiquidationPrice(
            side = side,
            entryPrice = entryPrice,
            size = size,
            isolatedMargin = effectiveMargin,
            mmr = mmr
        )
    }

    fun calculatePositionMetrics(
        position: Position,
        markPrice: Double,
        availableCrossBuffer: Double
    ): PositionMetrics {
        val side = position.positionSideEnum()
        val mode = position.marginModeEnum()
        val pnl = calculateUnrealizedPnl(side, position.size, position.entryPrice, markPrice)
        val notional = position.size * markPrice
        val initialMargin = if (mode == MarginMode.ISOLATED) {
            position.isolatedMargin
        } else {
            calculateInitialMargin(position.size * position.entryPrice, position.leverage.toInt())
        }
        val mm = notional * position.maintenanceMarginRate
        val effectiveLiq = if (mode == MarginMode.ISOLATED) {
            calculateIsolatedLiquidationPrice(
                side = side,
                entryPrice = position.entryPrice,
                size = position.size,
                isolatedMargin = position.isolatedMargin,
                mmr = position.maintenanceMarginRate
            )
        } else {
            calculateCrossLiquidationPrice(
                side = side,
                entryPrice = position.entryPrice,
                size = position.size,
                availableCrossBuffer = availableCrossBuffer,
                positionInitialMargin = initialMargin,
                mmr = position.maintenanceMarginRate
            )
        }
        val effectiveMargin = (initialMargin + pnl).coerceAtLeast(0.0)
        val marginRatio = if (effectiveMargin > 0.0) {
            (mm / effectiveMargin) * 100.0
        } else 100.0

        return PositionMetrics(
            position = position,
            markPrice = markPrice,
            unrealizedPnl = pnl,
            roePercent = calculateRoePercent(pnl, initialMargin),
            notionalUsdt = notional,
            effectiveMargin = initialMargin,
            effectiveLiqPrice = effectiveLiq,
            maintenanceMargin = mm,
            marginRatioPercent = marginRatio.coerceIn(0.0, 999.0)
        )
    }

    fun calculateAccountSummary(
        account: UserAccount,
        positions: List<Position>,
        openOrders: List<Order>,
        tickers: Map<String, MarketTicker>
    ): AccountSummary {
        var isolatedUsed = 0.0
        var crossUsed = 0.0
        var isolatedUnrealized = 0.0
        var crossUnrealized = 0.0
        var totalMaintenance = 0.0

        for (pos in positions) {
            val mark = tickers[pos.symbol]?.markPrice ?: pos.entryPrice
            val pnl = calculateUnrealizedPnl(pos.positionSideEnum(), pos.size, pos.entryPrice, mark)
            val notional = pos.size * mark
            totalMaintenance += notional * pos.maintenanceMarginRate
            if (pos.marginModeEnum() == MarginMode.ISOLATED) {
                isolatedUsed += pos.isolatedMargin
                isolatedUnrealized += pnl
            } else {
                crossUsed += calculateInitialMargin(pos.size * pos.entryPrice, pos.leverage.toInt())
                crossUnrealized += pnl
            }
        }

        val frozenOrderMargin = openOrders
            .filter {
                val st = it.statusEnum()
                st == OrderStatus.OPEN || st == OrderStatus.PARTIALLY_FILLED
            }
            .sumOf { it.frozenMargin }

        val totalUsedMargin = isolatedUsed + crossUsed + frozenOrderMargin
        val totalUnrealized = isolatedUnrealized + crossUnrealized
        val totalEquity = account.walletBalance + totalUnrealized
        val availableBalance = (account.walletBalance - totalUsedMargin + crossUnrealized).coerceAtLeast(0.0)
        val marginRatio = if (totalEquity > 0.0) {
            (totalMaintenance / totalEquity) * 100.0
        } else 0.0

        return AccountSummary(
            walletBalance = account.walletBalance,
            totalEquity = totalEquity,
            availableBalance = availableBalance,
            usedMargin = totalUsedMargin,
            maintenanceMargin = totalMaintenance,
            marginRatioPercent = marginRatio.coerceIn(0.0, 999.0),
            totalUnrealizedPnl = totalUnrealized,
            isolatedUsedMargin = isolatedUsed,
            crossUsedMargin = crossUsed,
            frozenOrderMargin = frozenOrderMargin
        )
    }

    fun estimateMarketExecutionPrice(
        side: OrderSide,
        quantity: Double,
        orderBook: OrderBookSnapshot,
        fallbackPrice: Double
    ): Pair<Double, Double> {
        val levels = if (side == OrderSide.BUY) orderBook.asks else orderBook.bids
        if (levels.isEmpty() || quantity <= 0.0) return fallbackPrice to quantity
        var remaining = quantity
        var totalCost = 0.0
        var filled = 0.0
        for (level in levels) {
            if (remaining <= 0.0) break
            val take = min(remaining, level.size)
            totalCost += take * level.price
            filled += take
            remaining -= take
        }
        // If order exceeds visible simulated book depth, absorb remaining at last level + small impact
        if (remaining > 0.0) {
            val lastPrice = levels.last().price
            val impactPrice = if (side == OrderSide.BUY) lastPrice * 1.0015 else lastPrice * 0.9985
            totalCost += remaining * impactPrice
            filled += remaining
        }
        return (totalCost / filled) to filled
    }

    fun validateOrder(
        request: OrderRequest,
        spec: ContractSpec,
        ticker: MarketTicker,
        orderBook: OrderBookSnapshot,
        accountSummary: AccountSummary,
        existingPositions: List<Position>
    ): OrderValidationResult {
        if (request.quantity <= 0.0 || request.quantity.isNaN()) {
            return OrderValidationResult(false, "Quantity must be greater than zero.")
        }
        if (request.leverage < 1 || request.leverage > spec.maxLeverage) {
            return OrderValidationResult(
                false,
                "Leverage for ${spec.symbol} must be between 1x and ${spec.maxLeverage}x."
            )
        }
        if ((request.orderType == OrderType.LIMIT || request.orderType == OrderType.STOP_LIMIT) &&
            (request.limitPrice == null || request.limitPrice <= 0.0)
        ) {
            return OrderValidationResult(false, "Valid limit price is required.")
        }
        if ((request.orderType == OrderType.STOP_MARKET || request.orderType == OrderType.STOP_LIMIT) &&
            (request.triggerPrice == null || request.triggerPrice <= 0.0)
        ) {
            return OrderValidationResult(false, "Valid trigger price is required.")
        }

        val sameSymbolOppositePosition = existingPositions.firstOrNull {
            it.symbol == request.symbol &&
                ((request.side == OrderSide.BUY && it.positionSideEnum() == PositionSide.SHORT) ||
                    (request.side == OrderSide.SELL && it.positionSideEnum() == PositionSide.LONG))
        }
        val sameSymbolSameSidePosition = existingPositions.firstOrNull {
            it.symbol == request.symbol &&
                ((request.side == OrderSide.BUY && it.positionSideEnum() == PositionSide.LONG) ||
                    (request.side == OrderSide.SELL && it.positionSideEnum() == PositionSide.SHORT))
        }

        if (request.reduceOnly) {
            if (sameSymbolOppositePosition == null) {
                return OrderValidationResult(
                    false,
                    "Reduce-Only rejected: no open opposite position on ${request.symbol}."
                )
            }
            if (request.quantity > sameSymbolOppositePosition.size + 1e-8) {
                return OrderValidationResult(
                    false,
                    "Reduce-Only quantity (${request.quantity}) exceeds open position (${sameSymbolOppositePosition.size})."
                )
            }
        }

        val bestAsk = orderBook.bestAsk.takeIf { it > 0.0 } ?: ticker.lastPrice
        val bestBid = orderBook.bestBid.takeIf { it > 0.0 } ?: ticker.lastPrice

        val isImmediateCrossLimit = request.orderType == OrderType.LIMIT && request.limitPrice != null && (
            (request.side == OrderSide.BUY && request.limitPrice >= bestAsk) ||
                (request.side == OrderSide.SELL && request.limitPrice <= bestBid)
            )

        if (request.postOnly) {
            if (request.orderType != OrderType.LIMIT && request.orderType != OrderType.STOP_LIMIT) {
                return OrderValidationResult(false, "Post-Only is only available for Limit and Stop-Limit orders.")
            }
            if (request.orderType == OrderType.LIMIT && isImmediateCrossLimit) {
                return OrderValidationResult(
                    false,
                    "Post-Only rejected: Limit price would immediately cross the spread as taker."
                )
            }
        }

        // Determine execution price & role
        val willExecuteImmediately = when (request.orderType) {
            OrderType.MARKET -> true
            OrderType.LIMIT -> isImmediateCrossLimit
            OrderType.STOP_MARKET, OrderType.STOP_LIMIT -> false
        }

        if (request.orderType == OrderType.LIMIT && request.timeInForce == TimeInForce.FOK) {
            val levels = if (request.side == OrderSide.BUY) orderBook.asks else orderBook.bids
            val fillableLiquidity = levels
                .filter { level ->
                    val lp = request.limitPrice ?: 0.0
                    if (request.side == OrderSide.BUY) level.price <= lp else level.price >= lp
                }
                .sumOf { it.size }
            if (fillableLiquidity + 1e-9 < request.quantity) {
                return OrderValidationResult(
                    false,
                    "FOK rejected: insufficient order book liquidity at limit price (available: ${"%.4f".format(fillableLiquidity)})."
                )
            }
        }

        val execPrice = when (request.orderType) {
            OrderType.MARKET -> estimateMarketExecutionPrice(
                request.side,
                request.quantity,
                orderBook,
                ticker.lastPrice
            ).first
            OrderType.LIMIT -> {
                if (isImmediateCrossLimit) {
                    if (request.side == OrderSide.BUY) bestAsk else bestBid
                } else {
                    request.limitPrice ?: ticker.lastPrice
                }
            }
            OrderType.STOP_MARKET -> request.triggerPrice ?: ticker.markPrice
            OrderType.STOP_LIMIT -> request.limitPrice ?: request.triggerPrice ?: ticker.markPrice
        }

        // Validate TP / SL / Trailing Stop sanity
        val posSide = if (request.side == OrderSide.BUY) PositionSide.LONG else PositionSide.SHORT
        if (!request.reduceOnly) {
            request.takeProfitPrice?.let { tp ->
                if (posSide == PositionSide.LONG && tp <= execPrice) {
                    return OrderValidationResult(false, "Take Profit for Long must be above entry price.")
                }
                if (posSide == PositionSide.SHORT && tp >= execPrice) {
                    return OrderValidationResult(false, "Take Profit for Short must be below entry price.")
                }
            }
            request.stopLossPrice?.let { sl ->
                if (posSide == PositionSide.LONG && sl >= execPrice) {
                    return OrderValidationResult(false, "Stop Loss for Long must be below entry price.")
                }
                if (posSide == PositionSide.SHORT && sl <= execPrice) {
                    return OrderValidationResult(false, "Stop Loss for Short must be above entry price.")
                }
            }
            request.trailingStopPercent?.let { ts ->
                if (ts <= 0.0 || ts > 50.0) {
                    return OrderValidationResult(false, "Trailing Stop callback must be between 0.1% and 50%.")
                }
            }
        }

        val notional = request.quantity * execPrice
        val role = if (willExecuteImmediately) LiquidityRole.TAKER else LiquidityRole.MAKER
        val estFee = calculateFee(notional, role)

        // Margin requirement: if reducing an opposite position, only any excess size needs new margin
        val netNewQty = if (sameSymbolOppositePosition != null) {
            max(0.0, request.quantity - sameSymbolOppositePosition.size)
        } else {
            request.quantity
        }
        val requiredMargin = if (request.reduceOnly || netNewQty <= 0.0) {
            0.0
        } else {
            calculateInitialMargin(netNewQty * execPrice, request.leverage)
        }

        val totalRequired = requiredMargin + estFee
        if (totalRequired > accountSummary.availableBalance + 1e-6) {
            return OrderValidationResult(
                valid = false,
                errorMessage = "Insufficient available margin. Need ${"%.2f".format(totalRequired)} USDT, available ${"%.2f".format(accountSummary.availableBalance)} USDT.",
                estimatedFillPrice = execPrice,
                notionalUsdt = notional,
                requiredInitialMargin = requiredMargin,
                estimatedFee = estFee
            )
        }

        val mmr = calculateEffectiveMmr(spec, notional)
        val projectedQty = (sameSymbolSameSidePosition?.size ?: 0.0) + netNewQty
        val projectedEntry = if (sameSymbolSameSidePosition != null && projectedQty > 0.0) {
            ((sameSymbolSameSidePosition.size * sameSymbolSameSidePosition.entryPrice) + (netNewQty * execPrice)) / projectedQty
        } else execPrice
        val projectedMargin = (sameSymbolSameSidePosition?.isolatedMargin ?: 0.0) + requiredMargin

        val estLiq = if (projectedQty > 0.0 && !request.reduceOnly) {
            if (request.marginMode == MarginMode.ISOLATED) {
                calculateIsolatedLiquidationPrice(posSide, projectedEntry, projectedQty, projectedMargin, mmr)
            } else {
                val crossBuffer = (accountSummary.availableBalance - requiredMargin).coerceAtLeast(0.0)
                calculateCrossLiquidationPrice(posSide, projectedEntry, projectedQty, crossBuffer, projectedMargin, mmr)
            }
        } else 0.0

        return OrderValidationResult(
            valid = true,
            estimatedFillPrice = execPrice,
            notionalUsdt = notional,
            requiredInitialMargin = requiredMargin,
            estimatedFee = estFee,
            estimatedLiquidationPrice = estLiq,
            willExecuteImmediately = willExecuteImmediately
        )
    }

    fun computePortfolioAnalytics(
        initialDeposit: Double,
        account: UserAccount,
        positions: List<Position>,
        trades: List<TradeFill>,
        transactions: List<WalletTransaction>,
        tickers: Map<String, MarketTicker>
    ): PortfolioAnalytics {
        val closingTrades = trades.filter { it.closingTrade }
        val wins = closingTrades.filter { it.realizedPnl > 0.0 }
        val losses = closingTrades.filter { it.realizedPnl < 0.0 }

        val grossProfit = wins.sumOf { it.realizedPnl }
        val grossLoss = abs(losses.sumOf { it.realizedPnl })
        val profitFactor = when {
            grossLoss > 0.0 -> grossProfit / grossLoss
            grossProfit > 0.0 -> 99.9
            else -> 0.0
        }

        val winRate = if (closingTrades.isNotEmpty()) {
            (wins.size.toDouble() / closingTrades.size.toDouble()) * 100.0
        } else 0.0

        val avgWin = if (wins.isNotEmpty()) grossProfit / wins.size else 0.0
        val avgLoss = if (losses.isNotEmpty()) -grossLoss / losses.size else 0.0
        val bestTrade = closingTrades.maxOfOrNull { it.realizedPnl } ?: 0.0
        val worstTrade = closingTrades.minOfOrNull { it.realizedPnl } ?: 0.0

        var longExposure = 0.0
        var shortExposure = 0.0
        val symbolMap = mutableMapOf<String, Double>()
        for (pos in positions) {
            val mark = tickers[pos.symbol]?.markPrice ?: pos.entryPrice
            val notional = pos.size * mark
            if (pos.positionSideEnum() == PositionSide.LONG) longExposure += notional
            else shortExposure += notional
            symbolMap[pos.symbol] = (symbolMap[pos.symbol] ?: 0.0) + notional
        }

        // Build chronological equity curve from transactions
        val sortedTx = transactions.sortedBy { it.createdAt?.toDate()?.time ?: 0L }
        val curve = mutableListOf<Pair<Long, Double>>()
        if (sortedTx.isEmpty()) {
            curve.add(System.currentTimeMillis() - 3_600_000L to initialDeposit)
            curve.add(System.currentTimeMillis() to account.walletBalance)
        } else {
            sortedTx.forEach { tx ->
                val ts = tx.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                curve.add(ts to tx.balanceAfter)
            }
            val currentEquity = account.walletBalance + positions.sumOf { pos ->
                val mark = tickers[pos.symbol]?.markPrice ?: pos.entryPrice
                calculateUnrealizedPnl(pos.positionSideEnum(), pos.size, pos.entryPrice, mark)
            }
            curve.add(System.currentTimeMillis() to currentEquity)
        }

        var peak = Double.MIN_VALUE
        var maxDrawdown = 0.0
        for ((_, eq) in curve) {
            if (eq > peak) peak = eq
            if (peak > 0.0) {
                val dd = ((peak - eq) / peak) * 100.0
                if (dd > maxDrawdown) maxDrawdown = dd
            }
        }

        return PortfolioAnalytics(
            totalTrades = trades.size,
            closingTradesCount = closingTrades.size,
            winningTrades = wins.size,
            losingTrades = losses.size,
            winRatePercent = winRate,
            profitFactor = profitFactor,
            avgWin = avgWin,
            avgLoss = avgLoss,
            bestTrade = bestTrade,
            worstTrade = worstTrade,
            maxDrawdownPercent = maxDrawdown,
            longExposureUsdt = longExposure,
            shortExposureUsdt = shortExposure,
            symbolExposure = symbolMap,
            equityCurve = curve
        )
    }
}
