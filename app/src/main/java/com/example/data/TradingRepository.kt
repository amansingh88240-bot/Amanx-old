package com.example.data

import android.content.Context
import com.example.R
import com.example.engine.PaperTradingCalculator
import com.example.model.ContractSpec
import com.example.model.LiquidityRole
import com.example.model.MarginMode
import com.example.model.Order
import com.example.model.OrderRequest
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.OrderType
import com.example.model.Position
import com.example.model.PositionSide
import com.example.model.TimeInForce
import com.example.model.TradeFill
import com.example.model.TransactionType
import com.example.model.UserAccount
import com.example.model.WalletTransaction
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.abs
import kotlin.math.min

class TradingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing AMANX.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun positionsCol(uid: String) = userDoc(uid).collection("positions")
    private fun ordersCol(uid: String) = userDoc(uid).collection("orders")
    private fun tradesCol(uid: String) = userDoc(uid).collection("trades")
    private fun transactionsCol(uid: String) = userDoc(uid).collection("transactions")

    private fun <T> Flow<T>.withFirestoreErrorHandling(
        uid: String,
        operationType: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    fun observeAccount(userId: String): Flow<UserAccount?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .withFirestoreErrorHandling(uid, OperationType.GET, path)
        )
    }

    fun observePositions(userId: String): Flow<List<Position>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/positions"
        emitAll(
            positionsCol(uid).snapshots()
                .map { snap ->
                    snap.toObjects(Position::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .withFirestoreErrorHandling(uid, OperationType.LIST, path)
        )
    }

    fun observeOrders(userId: String): Flow<List<Order>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/orders"
        emitAll(
            ordersCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(120)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .withFirestoreErrorHandling(uid, OperationType.LIST, path)
        )
    }

    fun observeTrades(userId: String): Flow<List<TradeFill>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/trades"
        emitAll(
            tradesCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(200)
                .snapshots()
                .map { snap ->
                    snap.toObjects(TradeFill::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .withFirestoreErrorHandling(uid, OperationType.LIST, path)
        )
    }

    fun observeTransactions(userId: String): Flow<List<WalletTransaction>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/transactions"
        emitAll(
            transactionsCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(200)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .withFirestoreErrorHandling(uid, OperationType.LIST, path)
        )
    }

    suspend fun ensureAccountInitialized(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val snap = userDoc(uid).get().await()
            if (!snap.exists()) {
                val batch = db.batch()
                val initialBalance = 100_000.0
                batch.set(
                    userDoc(uid),
                    mapOf(
                        "userId" to uid,
                        "walletBalance" to initialBalance,
                        "realizedPnlTotal" to 0.0,
                        "totalFeesPaid" to 0.0,
                        "totalFundingNet" to 0.0,
                        "favoriteSymbols" to listOf("BTC-PERP", "ETH-PERP", "SOL-PERP"),
                        "selectedSymbol" to "BTC-PERP",
                        "defaultMarginMode" to MarginMode.ISOLATED.name,
                        "defaultLeverage" to 10,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val txRef = transactionsCol(uid).document()
                batch.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "symbol" to "USDT",
                        "txType" to TransactionType.VIRTUAL_DEPOSIT.name,
                        "amount" to initialBalance,
                        "balanceAfter" to initialBalance,
                        "note" to "Initial paper trading virtual allocation ($100,000 USDT)",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        userId: String,
        selectedSymbol: String? = null,
        defaultMarginMode: MarginMode? = null,
        defaultLeverage: Int? = null,
        favoriteSymbols: List<String>? = null
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            selectedSymbol?.let { updates["selectedSymbol"] = it }
            defaultMarginMode?.let { updates["defaultMarginMode"] = it.name }
            defaultLeverage?.let { updates["defaultLeverage"] = it.coerceIn(1, 100) }
            favoriteSymbols?.let { updates["favoriteSymbols"] = it.distinct().take(30) }
            userDoc(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun placeOrderAndExecute(
        userId: String,
        request: OrderRequest,
        spec: ContractSpec,
        account: UserAccount,
        existingPositions: List<Position>,
        immediateFillPrice: Double?,
        availableLiquidityAtLimit: Double?
    ): Result<String> {
        val path = "users/$userId/orders"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }

            val batch = db.batch()
            val orderRef = ordersCol(uid).document()
            val orderId = orderRef.id

            val canFillType = request.orderType == OrderType.MARKET || request.orderType == OrderType.LIMIT
            if (canFillType && immediateFillPrice != null) {
                val fillQty = if (request.orderType == OrderType.LIMIT &&
                    request.timeInForce == TimeInForce.IOC &&
                    availableLiquidityAtLimit != null
                ) {
                    min(request.quantity, availableLiquidityAtLimit).coerceAtLeast(spec.stepSize)
                } else {
                    request.quantity
                }

                val isIocPartial = request.orderType == OrderType.LIMIT &&
                    request.timeInForce == TimeInForce.IOC &&
                    fillQty + 1e-8 < request.quantity

                val orderStatus = if (isIocPartial) OrderStatus.CANCELLED else OrderStatus.FILLED
                val orderPayload = buildOrderCreateMap(
                    uid = uid,
                    request = request,
                    filledQty = fillQty,
                    avgFillPrice = immediateFillPrice,
                    frozenMargin = 0.0,
                    status = orderStatus,
                    rejectReason = if (isIocPartial) "IOC remainder cancelled after partial fill" else null
                )
                batch.set(orderRef, orderPayload)

                applyFillToBatch(
                    batch = batch,
                    uid = uid,
                    orderId = orderId,
                    spec = spec,
                    account = account,
                    existingPositions = existingPositions,
                    side = request.side,
                    marginMode = request.marginMode,
                    leverage = request.leverage,
                    fillQty = fillQty,
                    fillPrice = immediateFillPrice,
                    liquidityRole = LiquidityRole.TAKER,
                    takeProfit = request.takeProfitPrice,
                    stopLoss = request.stopLossPrice,
                    trailingStopPercent = request.trailingStopPercent,
                    notePrefix = "${request.orderType.name} ${request.side.name}"
                )
                batch.commit().await()
                val msg = "${request.side.name} $fillQty ${spec.baseAsset} filled @ ${"%.${spec.priceDecimals}f".format(immediateFillPrice)}"
                Result.success(msg)
            } else {
                // Resting LIMIT, STOP_MARKET, or STOP_LIMIT
                if (request.orderType == OrderType.LIMIT &&
                    (request.timeInForce == TimeInForce.IOC || request.timeInForce == TimeInForce.FOK)
                ) {
                    val rejectedPayload = buildOrderCreateMap(
                        uid = uid,
                        request = request,
                        filledQty = 0.0,
                        avgFillPrice = null,
                        frozenMargin = 0.0,
                        status = OrderStatus.REJECTED,
                        rejectReason = "${request.timeInForce.name} order could not fill immediately"
                    )
                    batch.set(orderRef, rejectedPayload)
                    batch.commit().await()
                    return Result.failure(IllegalStateException("${request.timeInForce.name} order did not match immediately and was cancelled."))
                }

                val oppositePos = existingPositions.firstOrNull {
                    it.symbol == request.symbol &&
                        ((request.side == OrderSide.BUY && it.positionSideEnum() == PositionSide.SHORT) ||
                            (request.side == OrderSide.SELL && it.positionSideEnum() == PositionSide.LONG))
                }
                val refPrice = request.limitPrice ?: request.triggerPrice ?: spec.initialPrice
                val netNewQty = if (oppositePos != null) {
                    (request.quantity - oppositePos.size).coerceAtLeast(0.0)
                } else request.quantity

                val frozenMargin = if (request.reduceOnly || netNewQty <= 0.0) 0.0
                else PaperTradingCalculator.calculateInitialMargin(netNewQty * refPrice, request.leverage)

                val openPayload = buildOrderCreateMap(
                    uid = uid,
                    request = request,
                    filledQty = 0.0,
                    avgFillPrice = null,
                    frozenMargin = frozenMargin,
                    status = OrderStatus.OPEN,
                    rejectReason = null
                )
                batch.set(orderRef, openPayload)
                batch.commit().await()
                Result.success("${request.orderType.name} ${request.side.name} placed for ${request.quantity} ${spec.baseAsset}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun modifyOpenOrder(
        userId: String,
        order: Order,
        newLimitPrice: Double?,
        newTriggerPrice: Double?,
        newQuantity: Double
    ): Result<Unit> {
        val path = "users/$userId/orders/${order.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(order.id.isNotBlank()) { "Order ID missing." }
            require(newQuantity > 0.0) { "Quantity must be positive." }

            val updates = mutableMapOf<String, Any>(
                "quantity" to newQuantity,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            newLimitPrice?.let { updates["limitPrice"] = it }
            newTriggerPrice?.let { updates["triggerPrice"] = it }

            val refPrice = newLimitPrice ?: newTriggerPrice ?: order.limitPrice ?: order.triggerPrice ?: 0.0
            if (refPrice > 0.0 && !order.reduceOnly) {
                updates["frozenMargin"] = PaperTradingCalculator.calculateInitialMargin(
                    newQuantity * refPrice,
                    order.leverage.toInt()
                )
            }

            ordersCol(uid).document(order.id).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelOrder(userId: String, orderId: String, reason: String = "Cancelled by trader"): Result<Unit> {
        val path = "users/$userId/orders/$orderId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            ordersCol(uid).document(orderId).update(
                mapOf(
                    "status" to OrderStatus.CANCELLED.name,
                    "frozenMargin" to 0.0,
                    "rejectReason" to reason.take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelAllOpenOrders(userId: String, openOrders: List<Order>): Result<Int> {
        val path = "users/$userId/orders"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            if (openOrders.isEmpty()) return Result.success(0)
            val batch = db.batch()
            openOrders.forEach { ord ->
                batch.update(
                    ordersCol(uid).document(ord.id),
                    mapOf(
                        "status" to OrderStatus.CANCELLED.name,
                        "frozenMargin" to 0.0,
                        "rejectReason" to "Batch cancelled by trader",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(openOrders.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePositionProtection(
        userId: String,
        position: Position,
        takeProfitPrice: Double?,
        stopLossPrice: Double?,
        trailingStopPercent: Double?,
        currentMarkPrice: Double
    ): Result<Unit> {
        val path = "users/$userId/positions/${position.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            updates["takeProfitPrice"] = takeProfitPrice ?: FieldValue.delete()
            updates["stopLossPrice"] = stopLossPrice ?: FieldValue.delete()
            if (trailingStopPercent != null && trailingStopPercent > 0.0) {
                updates["trailingStopPercent"] = trailingStopPercent
                updates["trailingWaterMarkPrice"] = currentMarkPrice
            } else {
                updates["trailingStopPercent"] = FieldValue.delete()
                updates["trailingWaterMarkPrice"] = FieldValue.delete()
            }
            positionsCol(uid).document(position.id).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adjustIsolatedMargin(
        userId: String,
        position: Position,
        account: UserAccount,
        marginDelta: Double
    ): Result<Unit> {
        val path = "users/$userId/positions/${position.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(position.marginModeEnum() == MarginMode.ISOLATED) {
                "Margin adjustment is only applicable in Isolated Margin mode."
            }
            val newMargin = position.isolatedMargin + marginDelta
            val minInitial = PaperTradingCalculator.calculateInitialMargin(
                position.size * position.entryPrice,
                position.leverage.toInt()
            )
            require(newMargin >= minInitial * 0.5 && newMargin > 0.0) {
                "Cannot reduce isolated margin below minimum required threshold."
            }
            val newLiq = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
                side = position.positionSideEnum(),
                entryPrice = position.entryPrice,
                size = position.size,
                isolatedMargin = newMargin,
                mmr = position.maintenanceMarginRate
            )
            val batch = db.batch()
            batch.update(
                positionsCol(uid).document(position.id),
                mapOf(
                    "isolatedMargin" to newMargin,
                    "liquidationPrice" to newLiq,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val txRef = transactionsCol(uid).document()
            batch.set(
                txRef,
                mapOf(
                    "userId" to uid,
                    "symbol" to position.symbol,
                    "txType" to TransactionType.MARGIN_ADJUST.name,
                    "amount" to -marginDelta,
                    "balanceAfter" to account.walletBalance,
                    "note" to "Isolated margin ${if (marginDelta >= 0) "added" else "removed"}: ${"%.2f".format(abs(marginDelta))} USDT",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun closePosition(
        userId: String,
        position: Position,
        spec: ContractSpec,
        account: UserAccount,
        allPositions: List<Position>,
        closeQuantity: Double,
        executionPrice: Double,
        isLimitClose: Boolean,
        noteReason: String = "Position Close"
    ): Result<String> {
        val path = "users/$userId/orders"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val qty = min(closeQuantity, position.size)
            require(qty > 0.0) { "Close quantity must be positive." }

            val closeSide = if (position.positionSideEnum() == PositionSide.LONG) OrderSide.SELL else OrderSide.BUY
            val req = OrderRequest(
                symbol = position.symbol,
                side = closeSide,
                orderType = if (isLimitClose) OrderType.LIMIT else OrderType.MARKET,
                timeInForce = TimeInForce.GTC,
                marginMode = position.marginModeEnum(),
                leverage = position.leverage.toInt(),
                quantity = qty,
                limitPrice = if (isLimitClose) executionPrice else null,
                reduceOnly = true
            )

            val batch = db.batch()
            val orderRef = ordersCol(uid).document()
            if (isLimitClose) {
                batch.set(
                    orderRef,
                    buildOrderCreateMap(
                        uid = uid,
                        request = req,
                        filledQty = 0.0,
                        avgFillPrice = null,
                        frozenMargin = 0.0,
                        status = OrderStatus.OPEN,
                        rejectReason = null
                    )
                )
                batch.commit().await()
                Result.success("Reduce-Only Limit Close placed for $qty ${spec.baseAsset} @ ${"%.${spec.priceDecimals}f".format(executionPrice)}")
            } else {
                batch.set(
                    orderRef,
                    buildOrderCreateMap(
                        uid = uid,
                        request = req,
                        filledQty = qty,
                        avgFillPrice = executionPrice,
                        frozenMargin = 0.0,
                        status = OrderStatus.FILLED,
                        rejectReason = null
                    )
                )
                applyFillToBatch(
                    batch = batch,
                    uid = uid,
                    orderId = orderRef.id,
                    spec = spec,
                    account = account,
                    existingPositions = allPositions,
                    side = closeSide,
                    marginMode = position.marginModeEnum(),
                    leverage = position.leverage.toInt(),
                    fillQty = qty,
                    fillPrice = executionPrice,
                    liquidityRole = LiquidityRole.TAKER,
                    takeProfit = null,
                    stopLoss = null,
                    trailingStopPercent = null,
                    notePrefix = noteReason
                )
                batch.commit().await()
                Result.success("Closed $qty ${spec.baseAsset} @ ${"%.${spec.priceDecimals}f".format(executionPrice)}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun fillTriggeredOrder(
        userId: String,
        order: Order,
        spec: ContractSpec,
        account: UserAccount,
        existingPositions: List<Position>,
        fillPrice: Double,
        role: LiquidityRole
    ): Result<Unit> {
        val path = "users/$userId/orders/${order.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val batch = db.batch()
            batch.update(
                ordersCol(uid).document(order.id),
                mapOf(
                    "filledQuantity" to order.quantity,
                    "avgFillPrice" to fillPrice,
                    "frozenMargin" to 0.0,
                    "status" to OrderStatus.FILLED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            applyFillToBatch(
                batch = batch,
                uid = uid,
                orderId = order.id,
                spec = spec,
                account = account,
                existingPositions = existingPositions,
                side = order.sideEnum(),
                marginMode = order.marginModeEnum(),
                leverage = order.leverage.toInt(),
                fillQty = order.quantity,
                fillPrice = fillPrice,
                liquidityRole = role,
                takeProfit = order.takeProfitPrice,
                stopLoss = order.stopLossPrice,
                trailingStopPercent = order.trailingStopPercent,
                notePrefix = "${order.orderType} Triggered"
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun liquidatePosition(
        userId: String,
        position: Position,
        account: UserAccount,
        markPrice: Double
    ): Result<Unit> {
        val path = "users/$userId/positions/${position.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val pnl = PaperTradingCalculator.calculateUnrealizedPnl(
                position.positionSideEnum(),
                position.size,
                position.entryPrice,
                markPrice
            )
            val notional = position.size * markPrice
            val liqFee = notional * PaperTradingCalculator.LIQUIDATION_FEE_RATE
            val newBalance = (account.walletBalance + pnl - liqFee).coerceAtLeast(0.0)

            val batch = db.batch()
            batch.delete(positionsCol(uid).document(position.id))
            batch.update(
                userDoc(uid),
                mapOf(
                    "walletBalance" to newBalance,
                    "realizedPnlTotal" to (account.realizedPnlTotal + pnl),
                    "totalFeesPaid" to (account.totalFeesPaid + liqFee),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val tradeRef = tradesCol(uid).document()
            batch.set(
                tradeRef,
                mapOf(
                    "userId" to uid,
                    "orderId" to "liq_${position.id}",
                    "symbol" to position.symbol,
                    "side" to if (position.positionSideEnum() == PositionSide.LONG) OrderSide.SELL.name else OrderSide.BUY.name,
                    "positionSide" to position.side,
                    "price" to markPrice,
                    "quantity" to position.size,
                    "notionalValue" to notional,
                    "fee" to liqFee,
                    "liquidityRole" to LiquidityRole.TAKER.name,
                    "realizedPnl" to pnl,
                    "closingTrade" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            val txRef = transactionsCol(uid).document()
            batch.set(
                txRef,
                mapOf(
                    "userId" to uid,
                    "symbol" to position.symbol,
                    "txType" to TransactionType.LIQUIDATION.name,
                    "amount" to (pnl - liqFee),
                    "balanceAfter" to newBalance,
                    "note" to "Simulated Liquidation ${position.symbol} ${position.side} @ $markPrice (Fee: ${"%.2f".format(liqFee)})",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTrailingWaterMark(userId: String, positionId: String, waterMarkPrice: Double): Result<Unit> {
        val path = "users/$userId/positions/$positionId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            positionsCol(uid).document(positionId).update(
                mapOf(
                    "trailingWaterMarkPrice" to waterMarkPrice,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun settleSimulatedFunding(
        userId: String,
        account: UserAccount,
        positions: List<Position>,
        fundingRatesBySymbol: Map<String, Double>,
        markPricesBySymbol: Map<String, Double>
    ): Result<Double> {
        val path = "users/$userId/transactions"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            if (positions.isEmpty()) return Result.success(0.0)

            var runningBalance = account.walletBalance
            var netFunding = 0.0
            val batch = db.batch()

            for (pos in positions) {
                val rate = fundingRatesBySymbol[pos.symbol] ?: 0.0001
                val mark = markPricesBySymbol[pos.symbol] ?: pos.entryPrice
                val notional = pos.size * mark
                // Positive rate: Longs pay Shorts; Negative rate: Shorts pay Longs
                val payment = if (pos.positionSideEnum() == PositionSide.LONG) {
                    -(notional * rate)
                } else {
                    +(notional * rate)
                }
                netFunding += payment
                runningBalance = (runningBalance + payment).coerceAtLeast(0.0)
                val txRef = transactionsCol(uid).document()
                batch.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "symbol" to pos.symbol,
                        "txType" to TransactionType.FUNDING.name,
                        "amount" to payment,
                        "balanceAfter" to runningBalance,
                        "note" to "Simulated 8h Funding (${"%.4f".format(rate * 100)}%) on ${pos.side} ${pos.size}",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.update(
                userDoc(uid),
                mapOf(
                    "walletBalance" to runningBalance,
                    "totalFundingNet" to (account.totalFundingNet + netFunding),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(netFunding)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun topUpOrResetVirtualFunds(
        userId: String,
        account: UserAccount,
        positions: List<Position>,
        openOrders: List<Order>,
        resetAll: Boolean
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val batch = db.batch()
            if (resetAll) {
                positions.forEach { batch.delete(positionsCol(uid).document(it.id)) }
                openOrders.forEach {
                    batch.update(
                        ordersCol(uid).document(it.id),
                        mapOf(
                            "status" to OrderStatus.CANCELLED.name,
                            "frozenMargin" to 0.0,
                            "rejectReason" to "Account reset",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                val startBal = 100_000.0
                batch.update(
                    userDoc(uid),
                    mapOf(
                        "walletBalance" to startBal,
                        "realizedPnlTotal" to 0.0,
                        "totalFeesPaid" to 0.0,
                        "totalFundingNet" to 0.0,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    transactionsCol(uid).document(),
                    mapOf(
                        "userId" to uid,
                        "symbol" to "USDT",
                        "txType" to TransactionType.VIRTUAL_DEPOSIT.name,
                        "amount" to startBal,
                        "balanceAfter" to startBal,
                        "note" to "Paper account reset to $100,000.00 virtual USDT",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                val topUp = 25_000.0
                val newBal = account.walletBalance + topUp
                batch.update(
                    userDoc(uid),
                    mapOf(
                        "walletBalance" to newBal,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    transactionsCol(uid).document(),
                    mapOf(
                        "userId" to uid,
                        "symbol" to "USDT",
                        "txType" to TransactionType.VIRTUAL_DEPOSIT.name,
                        "amount" to topUp,
                        "balanceAfter" to newBal,
                        "note" to "Virtual paper funds top-up (+$25,000 USDT)",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun buildOrderCreateMap(
        uid: String,
        request: OrderRequest,
        filledQty: Double,
        avgFillPrice: Double?,
        frozenMargin: Double,
        status: OrderStatus,
        rejectReason: String?
    ): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "symbol" to request.symbol,
            "side" to request.side.name,
            "orderType" to request.orderType.name,
            "timeInForce" to request.timeInForce.name,
            "marginMode" to request.marginMode.name,
            "leverage" to request.leverage,
            "quantity" to request.quantity,
            "filledQuantity" to filledQty,
            "limitPrice" to request.limitPrice,
            "triggerPrice" to request.triggerPrice,
            "avgFillPrice" to avgFillPrice,
            "frozenMargin" to frozenMargin,
            "postOnly" to request.postOnly,
            "reduceOnly" to request.reduceOnly,
            "takeProfitPrice" to request.takeProfitPrice,
            "stopLossPrice" to request.stopLossPrice,
            "trailingStopPercent" to request.trailingStopPercent,
            "status" to status.name,
            "rejectReason" to rejectReason?.take(200),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    private fun applyFillToBatch(
        batch: com.google.firebase.firestore.WriteBatch,
        uid: String,
        orderId: String,
        spec: ContractSpec,
        account: UserAccount,
        existingPositions: List<Position>,
        side: OrderSide,
        marginMode: MarginMode,
        leverage: Int,
        fillQty: Double,
        fillPrice: Double,
        liquidityRole: LiquidityRole,
        takeProfit: Double?,
        stopLoss: Double?,
        trailingStopPercent: Double?,
        notePrefix: String
    ) {
        val notional = fillQty * fillPrice
        val fee = PaperTradingCalculator.calculateFee(notional, liquidityRole)
        val mmr = PaperTradingCalculator.calculateEffectiveMmr(spec, notional)

        val tradePosSide = if (side == OrderSide.BUY) PositionSide.LONG else PositionSide.SHORT
        val oppositePos = existingPositions.firstOrNull {
            it.symbol == spec.symbol &&
                ((side == OrderSide.BUY && it.positionSideEnum() == PositionSide.SHORT) ||
                    (side == OrderSide.SELL && it.positionSideEnum() == PositionSide.LONG))
        }
        val sameSidePos = existingPositions.firstOrNull {
            it.symbol == spec.symbol && it.positionSideEnum() == tradePosSide
        }

        var realizedPnlDelta = 0.0
        var closingTrade = false
        var actualPositionSideLabel = tradePosSide

        if (oppositePos != null) {
            closingTrade = true
            actualPositionSideLabel = oppositePos.positionSideEnum()
            val closedQty = min(fillQty, oppositePos.size)
            realizedPnlDelta = PaperTradingCalculator.calculateUnrealizedPnl(
                oppositePos.positionSideEnum(),
                closedQty,
                oppositePos.entryPrice,
                fillPrice
            )

            val remainingOpposite = oppositePos.size - closedQty
            if (remainingOpposite > 1e-8) {
                val ratioRemaining = remainingOpposite / oppositePos.size
                val newIsoMargin = oppositePos.isolatedMargin * ratioRemaining
                val newLiq = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
                    oppositePos.positionSideEnum(),
                    oppositePos.entryPrice,
                    remainingOpposite,
                    newIsoMargin,
                    oppositePos.maintenanceMarginRate
                )
                batch.update(
                    positionsCol(uid).document(oppositePos.id),
                    mapOf(
                        "size" to remainingOpposite,
                        "isolatedMargin" to newIsoMargin,
                        "liquidationPrice" to newLiq,
                        "realizedPnl" to (oppositePos.realizedPnl + realizedPnlDelta),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.delete(positionsCol(uid).document(oppositePos.id))
                val excessQty = fillQty - closedQty
                if (excessQty > 1e-8) {
                    val excessNotional = excessQty * fillPrice
                    val excessMargin = PaperTradingCalculator.calculateInitialMargin(excessNotional, leverage)
                    val excessLiq = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
                        tradePosSide,
                        fillPrice,
                        excessQty,
                        excessMargin,
                        mmr
                    )
                    val newPosId = "${spec.symbol}_${tradePosSide.name}"
                    val posMap = mutableMapOf<String, Any?>(
                        "userId" to uid,
                        "symbol" to spec.symbol,
                        "side" to tradePosSide.name,
                        "marginMode" to marginMode.name,
                        "leverage" to leverage,
                        "size" to excessQty,
                        "entryPrice" to fillPrice,
                        "isolatedMargin" to excessMargin,
                        "maintenanceMarginRate" to mmr,
                        "liquidationPrice" to excessLiq,
                        "takeProfitPrice" to takeProfit,
                        "stopLossPrice" to stopLoss,
                        "trailingStopPercent" to trailingStopPercent,
                        "trailingWaterMarkPrice" to if (trailingStopPercent != null) fillPrice else null,
                        "realizedPnl" to 0.0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    @Suppress("UNCHECKED_CAST")
                    batch.set(positionsCol(uid).document(newPosId), posMap.filterValues { it != null } as Map<String, Any>)
                }
            }
        } else if (sameSidePos != null) {
            val newSize = sameSidePos.size + fillQty
            val newEntry = ((sameSidePos.size * sameSidePos.entryPrice) + (fillQty * fillPrice)) / newSize
            val addedMargin = PaperTradingCalculator.calculateInitialMargin(notional, leverage)
            val newMargin = sameSidePos.isolatedMargin + addedMargin
            val newMmr = PaperTradingCalculator.calculateEffectiveMmr(spec, newSize * newEntry)
            val newLiq = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
                tradePosSide,
                newEntry,
                newSize,
                newMargin,
                newMmr
            )
            val updates = mutableMapOf<String, Any>(
                "marginMode" to marginMode.name,
                "leverage" to leverage,
                "size" to newSize,
                "entryPrice" to newEntry,
                "isolatedMargin" to newMargin,
                "maintenanceMarginRate" to newMmr,
                "liquidationPrice" to newLiq,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            takeProfit?.let { updates["takeProfitPrice"] = it }
            stopLoss?.let { updates["stopLossPrice"] = it }
            trailingStopPercent?.let {
                updates["trailingStopPercent"] = it
                updates["trailingWaterMarkPrice"] = fillPrice
            }
            batch.update(positionsCol(uid).document(sameSidePos.id), updates)
        } else {
            val initialMargin = PaperTradingCalculator.calculateInitialMargin(notional, leverage)
            val liqPrice = PaperTradingCalculator.calculateIsolatedLiquidationPrice(
                tradePosSide,
                fillPrice,
                fillQty,
                initialMargin,
                mmr
            )
            val newPosId = "${spec.symbol}_${tradePosSide.name}"
            val posMap = mutableMapOf<String, Any?>(
                "userId" to uid,
                "symbol" to spec.symbol,
                "side" to tradePosSide.name,
                "marginMode" to marginMode.name,
                "leverage" to leverage,
                "size" to fillQty,
                "entryPrice" to fillPrice,
                "isolatedMargin" to initialMargin,
                "maintenanceMarginRate" to mmr,
                "liquidationPrice" to liqPrice,
                "takeProfitPrice" to takeProfit,
                "stopLossPrice" to stopLoss,
                "trailingStopPercent" to trailingStopPercent,
                "trailingWaterMarkPrice" to if (trailingStopPercent != null) fillPrice else null,
                "realizedPnl" to 0.0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            batch.set(positionsCol(uid).document(newPosId), posMap.filterValues { it != null } as Map<String, Any>)
        }

        val balanceAfterPnl = (account.walletBalance + realizedPnlDelta).coerceAtLeast(0.0)
        val balanceAfterFee = (balanceAfterPnl - fee).coerceAtLeast(0.0)

        batch.update(
            userDoc(uid),
            mapOf(
                "walletBalance" to balanceAfterFee,
                "realizedPnlTotal" to (account.realizedPnlTotal + realizedPnlDelta),
                "totalFeesPaid" to (account.totalFeesPaid + fee),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )

        batch.set(
            tradesCol(uid).document(),
            mapOf(
                "userId" to uid,
                "orderId" to orderId,
                "symbol" to spec.symbol,
                "side" to side.name,
                "positionSide" to actualPositionSideLabel.name,
                "price" to fillPrice,
                "quantity" to fillQty,
                "notionalValue" to notional,
                "fee" to fee,
                "liquidityRole" to liquidityRole.name,
                "realizedPnl" to realizedPnlDelta,
                "closingTrade" to closingTrade,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )

        if (abs(realizedPnlDelta) > 1e-8) {
            batch.set(
                transactionsCol(uid).document(),
                mapOf(
                    "userId" to uid,
                    "symbol" to spec.symbol,
                    "txType" to TransactionType.REALIZED_PNL.name,
                    "amount" to realizedPnlDelta,
                    "balanceAfter" to balanceAfterPnl,
                    "note" to "$notePrefix PnL on ${spec.symbol} ($fillQty @ $fillPrice)".take(240),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }

        batch.set(
            transactionsCol(uid).document(),
            mapOf(
                "userId" to uid,
                "symbol" to spec.symbol,
                "txType" to TransactionType.TRADING_FEE.name,
                "amount" to -fee,
                "balanceAfter" to balanceAfterFee,
                "note" to "${liquidityRole.name} fee (${if (liquidityRole == LiquidityRole.MAKER) "0.02%" else "0.05%"}) on ${spec.symbol}".take(240),
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
    }
}
