package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AuditLogEntity
import com.example.data.local.BillEntity
import com.example.data.local.BillWithDetails
import com.example.data.local.CategoryEntity
import com.example.data.local.CustomerCreditTransactionEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.ProductEntity
import com.example.data.local.StaffMemberSummary
import com.example.data.local.StockMovementEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.local.TenantEntity
import com.example.data.repository.CartLineDraft
import com.example.data.repository.KiranaRepository
import com.example.data.repository.PaymentLineDraft
import com.example.data.repository.TenantContext
import com.example.data.session.SessionPreferences
import com.example.data.cloud.CloudStatus
import com.example.data.cloud.SyncEngine
import com.example.data.session.SessionState
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.StockMovementReason
import com.example.domain.UnitType
import com.example.domain.UserRole
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID

data class PosCartState(
    val lines: List<CartLineDraft> = emptyList(),
    val selectedCustomer: CustomerEntity? = null,
    val billDiscountPaise: Long = 0L,
    val notes: String = "",
    val idempotencyKey: String = UUID.randomUUID().toString()
) {
    val lineCalculations = lines.map {
        PricingCalculator.calculateLine(
            quantity = it.quantity,
            quantityUnit = it.quantityUnit,
            ratePricePaise = it.ratePricePaise,
            rateQuantity = it.rateQuantity,
            rateUnit = it.rateUnit,
            discountPaise = it.discountPaise,
            taxRatePercent = it.taxRatePercent
        )
    }
    val subtotalPaise: Long = lineCalculations.sumOf { it.grossPaise }
    val itemDiscountPaise: Long = lineCalculations.sumOf { it.discountPaise }
    val taxPaise: Long = lineCalculations.sumOf { it.taxPaise }
    private val preBillDiscount = (subtotalPaise - itemDiscountPaise + taxPaise).coerceAtLeast(0L)
    val effectiveBillDiscountPaise: Long = minOf(billDiscountPaise.coerceAtLeast(0L), preBillDiscount)
    val grandTotalPaise: Long = (preBillDiscount - effectiveBillDiscountPaise).coerceAtLeast(0L)
}

sealed interface BarcodeScanOutcome {
    data class AddedToCart(val product: ProductEntity) : BarcodeScanOutcome
    data class NotFound(val barcode: String) : BarcodeScanOutcome
}

@OptIn(ExperimentalCoroutinesApi::class)
/** What the UI shows about real-time sync for the current store. */
data class CloudUiState(
    val available: Boolean = false,
    val storeOnCloud: Boolean = false,
    val status: CloudStatus = CloudStatus.NOT_CONFIGURED
)

class KiranaViewModel(
    private val repository: KiranaRepository,
    private val sessionPreferences: SessionPreferences,
    private val syncEngine: SyncEngine? = null
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    val sessionState: StateFlow<SessionState> = sessionPreferences.sessionState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SessionState()
    )

    private val _authLoading = MutableStateFlow(false)
    val authLoading = _authLoading.asStateFlow()

    private val _tenantContext = MutableStateFlow<TenantContext?>(null)
    val tenantContext: StateFlow<TenantContext?> = _tenantContext.asStateFlow()

    val cloudState: StateFlow<CloudUiState> = combine(repository.cloud.status, tenantContext) { status, ctx ->
        CloudUiState(
            available = repository.cloud.isAvailable,
            storeOnCloud = ctx?.tenant?.cloudEnabled == true,
            status = if (ctx?.tenant?.cloudEnabled == true) status else CloudStatus.NOT_CONFIGURED
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudUiState(available = repository.cloud.isAvailable))

    private val _adminUsesDefaultPassword = MutableStateFlow(false)
    val adminUsesDefaultPassword = _adminUsesDefaultPassword.asStateFlow()

    private val _cartState = MutableStateFlow(PosCartState())
    val cartState: StateFlow<PosCartState> = _cartState.asStateFlow()

    private val _lastCompletedBillId = MutableStateFlow<String?>(null)
    val lastCompletedBillId = _lastCompletedBillId.asStateFlow()

    init {
        // Real-time sync follows the active store
        viewModelScope.launch {
            tenantContext.collect { ctx ->
                if (ctx != null && ctx.tenant.cloudEnabled) syncEngine?.startStore(ctx.tenant.id) else syncEngine?.stopStore()
            }
        }
        viewModelScope.launch {
            repository.ensurePlatformPlansSeeded()
            repository.ensurePlatformAdminSeeded()
            _adminUsesDefaultPassword.value = repository.isAdminUsingDefaultPassword()
        }
        // Automatically restore persisted session & live-update TenantEntity when settings/seq change
        viewModelScope.launch {
            sessionState.flatMapLatest { session ->
                val uid = session.activeUserId
                val tid = session.activeTenantId
                if (uid == null || tid == null) {
                    flowOf(null)
                } else {
                    repository.observeTenant(tid).flatMapLatest { liveTenant ->
                        val resolved = repository.resolveTenantContext(uid, tid)
                        if (resolved == null) {
                            // Store deleted or this user's access was revoked: end the session
                            sessionPreferences.clearSession()
                            flowOf(null)
                        } else if (liveTenant != null) {
                            flowOf(resolved.copy(tenant = liveTenant))
                        } else {
                            flowOf(resolved)
                        }
                    }
                }
            }.collect { ctx ->
                _tenantContext.value = ctx
            }
        }
    }

    val userStores: StateFlow<List<TenantEntity>> = sessionState
        .flatMapLatest { session ->
            val uid = session.activeUserId
            if (uid == null) flowOf(emptyList()) else repository.observeStoresForUser(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subscriptionPlans: StateFlow<List<SubscriptionPlanEntity>> = repository.observeSubscriptionPlans()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProducts: StateFlow<List<ProductEntity>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeActiveProducts(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allProducts: StateFlow<List<ProductEntity>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeAllProducts(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeCategories(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeCustomers(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bills: StateFlow<List<BillWithDetails>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeBillsWithDetails(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockMovements: StateFlow<List<StockMovementEntity>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeStockMovements(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val staffMembers: StateFlow<List<StaffMemberSummary>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeStaffForTenant(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observeTenantAuditLogs(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Public Customer Storefront
    val publicTenants: StateFlow<List<TenantEntity>> = repository.observePublicTenants()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observePublicProducts(tenantId: String): Flow<List<ProductEntity>> =
        repository.observePublicProductsForTenant(tenantId)

    fun observeBillDetails(billId: String): Flow<BillWithDetails?> = tenantContext.flatMapLatest { ctx ->
        if (ctx == null) flowOf(null) else repository.observeBillWithDetails(ctx.tenant.id, billId)
    }

    fun observeCustomerLedger(customerId: String): Flow<Pair<List<CustomerCreditTransactionEntity>, List<BillEntity>>> =
        tenantContext.flatMapLatest { ctx ->
            if (ctx == null) {
                flowOf(emptyList<CustomerCreditTransactionEntity>() to emptyList())
            } else {
                combine(
                    repository.observeCustomerCreditTransactions(ctx.tenant.id, customerId),
                    repository.observeCustomerBills(ctx.tenant.id, customerId)
                ) { txs, custBills -> txs to custBills }
            }
        }

    suspend fun verifyPublicReceiptToken(token: String): Pair<TenantEntity, BillWithDetails>? {
        val billDetails = repository.getPublicReceiptByToken(token.trim()) ?: return null
        val tenant = repository.getTenantById(billDetails.bill.tenantId) ?: return null
        return tenant to billDetails
    }

    // --- Auth & Store Switching ---
    fun generateDevOtp(): String = repository.generateDevOtp()

    fun login(phone: String, password: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            _authLoading.value = true
            repository.login(phone, password)
                .onSuccess { (user, stores) ->
                    val firstStore = stores.first()
                    sessionPreferences.setActiveSession(user.id, firstStore.id)
                    _cartState.value = PosCartState()
                    _events.emit("Welcome back, ${user.fullName}")
                }
                .onFailure { onError(it.message ?: "Login failed") }
            _authLoading.value = false
        }
    }

    fun registerStore(
        fullName: String,
        phone: String,
        email: String,
        password: String,
        storeName: String,
        address: String,
        city: String,
        state: String,
        pinCode: String,
        businessType: String,
        gstin: String,
        invoicePrefix: String,
        loadStarterItems: Boolean,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _authLoading.value = true
            repository.registerOwnerAndStore(
                fullName = fullName,
                phone = phone,
                email = email,
                password = password,
                storeName = storeName,
                address = address,
                city = city,
                state = state,
                pinCode = pinCode,
                businessType = businessType,
                gstin = gstin,
                invoicePrefix = invoicePrefix
            ).onSuccess { ctx ->
                if (loadStarterItems) {
                    repository.populateStarterKiranaCatalog(ctx)
                }
                sessionPreferences.setActiveSession(ctx.user.id, ctx.tenant.id)
                _cartState.value = PosCartState()
                _events.emit("Store '${ctx.tenant.name}' ready! 14-day Free Trial started.")
            }.onFailure {
                onError(it.message ?: "Registration failed")
            }
            _authLoading.value = false
        }
    }

    fun loginPlatformAdmin(phone: String, password: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            _authLoading.value = true
            repository.loginPlatformAdmin(phone, password)
                .onSuccess { admin ->
                    _cartState.value = PosCartState()
                    sessionPreferences.setAdminSession(admin.id)
                    _events.emit("Signed in to Admin Console")
                }
                .onFailure { onError(it.message ?: "Admin login failed") }
            _authLoading.value = false
        }
    }

    /** Quick UPI setup from the checkout screen. */
    fun saveUpiId(upiId: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.updateStoreSettings(ctx, ctx.tenant.copy(upiId = upiId.trim()))
                .onSuccess {
                    _events.emit("UPI ID saved. Payment QR is ready.")
                    onDone()
                }
                .onFailure { onError(it.message ?: "Could not save UPI ID") }
        }
    }

    fun changeOwnPassword(current: String, new: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.changeOwnPassword(ctx.user.id, current, new)
                .onSuccess {
                    _events.emit("Password updated")
                    onDone()
                }
                .onFailure { onError(it.message ?: "Could not change password") }
        }
    }

    fun launchMultiTenantDemo(onError: (String) -> Unit) {
        viewModelScope.launch {
            _authLoading.value = true
            repository.initializeMultiTenantDemoSandbox()
                .onSuccess { ctx ->
                    sessionPreferences.setActiveSession(ctx.user.id, ctx.tenant.id)
                    _cartState.value = PosCartState()
                    _events.emit("Loaded 2-Store Sandbox (${ctx.tenant.name})")
                }
                .onFailure { onError(it.message ?: "Could not initialize sandbox") }
            _authLoading.value = false
        }
    }

    fun switchActiveStore(tenantId: String) {
        viewModelScope.launch {
            sessionPreferences.switchTenant(tenantId)
            _cartState.value = PosCartState()
            _events.emit("Switched store workspace — cart cleared for tenant isolation")
        }
    }

    fun logout() {
        viewModelScope.launch {
            _cartState.value = PosCartState()
            syncEngine?.stopAll()
            repository.cloud.signOut()
            sessionPreferences.clearSession()
        }
    }

    fun moveStoreToCloud(password: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.moveStoreToCloud(ctx, password)
                .onSuccess {
                    _events.emit("${ctx.tenant.name} is now live on the cloud")
                    onDone()
                }
                .onFailure { onError(it.message ?: "Could not move the store to the cloud") }
        }
    }

    fun enableStaffOnCloud(membershipId: String, pin: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.enableStaffOnCloud(ctx, membershipId, pin)
                .onSuccess {
                    _events.emit("Cloud login ready. They can now sign in on any phone.")
                    onDone()
                }
                .onFailure { onError(it.message ?: "Could not enable cloud login") }
        }
    }

    fun toggleOfflineMode(offline: Boolean) {
        viewModelScope.launch {
            sessionPreferences.setOfflineMode(offline)
            _events.emit(if (offline) "Offline POS Mode enabled" else "Online Mode enabled")
        }
    }

    fun toggleDarkTheme(dark: Boolean) {
        viewModelScope.launch {
            sessionPreferences.setDarkTheme(dark)
        }
    }

    fun syncPendingBills() {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.syncPendingOfflineBills(ctx)
                .onSuccess { count ->
                    _events.emit(if (count > 0) "Synced $count offline bill(s)" else "All bills are already synced")
                }
                .onFailure { _events.emit(it.message ?: "Sync failed") }
        }
    }

    // --- POS Cart Actions ---
    fun addPackagedProductToCart(product: ProductEntity) {
        _cartState.update { state ->
            val idx = state.lines.indexOfFirst {
                it.productId == product.id && it.quantityUnit == product.rateUnit && !product.isLoose
            }
            val updated = if (idx >= 0) {
                state.lines.toMutableList().apply {
                    val existing = this[idx]
                    this[idx] = existing.copy(quantity = existing.quantity + BigDecimal.ONE)
                }
            } else {
                state.lines + CartLineDraft(
                    productId = product.id,
                    productName = product.name,
                    quantity = BigDecimal.ONE,
                    quantityUnit = product.rateUnit,
                    ratePricePaise = product.sellingPricePaise,
                    rateQuantity = product.rateQuantity,
                    rateUnit = product.rateUnit,
                    taxRatePercent = product.taxRatePercent
                )
            }
            state.copy(lines = updated)
        }
    }

    fun addLooseOrCustomLineToCart(
        product: ProductEntity,
        quantity: BigDecimal,
        unit: UnitType,
        overrideRatePaise: Long? = null,
        discountPaise: Long = 0L
    ) {
        if (quantity <= BigDecimal.ZERO) return
        val ctx = _tenantContext.value
        val finalRate = if (overrideRatePaise != null && overrideRatePaise != product.sellingPricePaise &&
            ctx?.hasPermission(Permission.EDIT_CART_RATE) == true
        ) {
            overrideRatePaise
        } else {
            product.sellingPricePaise
        }
        _cartState.update { state ->
            state.copy(
                lines = state.lines + CartLineDraft(
                    productId = product.id,
                    productName = product.name,
                    quantity = quantity,
                    quantityUnit = unit,
                    ratePricePaise = finalRate,
                    rateQuantity = product.rateQuantity,
                    rateUnit = product.rateUnit,
                    discountPaise = discountPaise,
                    taxRatePercent = product.taxRatePercent
                )
            )
        }
    }

    fun updateCartLineQuantity(index: Int, delta: BigDecimal) {
        _cartState.update { state ->
            if (index !in state.lines.indices) return@update state
            val list = state.lines.toMutableList()
            val item = list[index]
            val newQty = item.quantity + delta
            if (newQty <= BigDecimal.ZERO) {
                list.removeAt(index)
            } else {
                list[index] = item.copy(quantity = newQty)
            }
            state.copy(lines = list)
        }
    }

    fun updateCartLineDiscount(index: Int, discountPaise: Long) {
        _cartState.update { state ->
            if (index !in state.lines.indices) return@update state
            val list = state.lines.toMutableList()
            list[index] = list[index].copy(discountPaise = discountPaise.coerceAtLeast(0L))
            state.copy(lines = list)
        }
    }

    fun removeCartLine(index: Int) {
        _cartState.update { state ->
            if (index !in state.lines.indices) return@update state
            val list = state.lines.toMutableList()
            list.removeAt(index)
            state.copy(lines = list)
        }
    }

    fun selectCustomerForCart(customer: CustomerEntity?) {
        _cartState.update { it.copy(selectedCustomer = customer) }
    }

    fun setBillDiscountPaise(discountPaise: Long) {
        _cartState.update { it.copy(billDiscountPaise = discountPaise.coerceAtLeast(0L)) }
    }

    fun clearCart() {
        _cartState.value = PosCartState()
    }

    suspend fun handleBarcodeScanned(barcode: String): BarcodeScanOutcome {
        val ctx = _tenantContext.value ?: return BarcodeScanOutcome.NotFound(barcode)
        val found = repository.findProductByBarcode(ctx, barcode)
        return if (found != null) {
            if (!found.isLoose) {
                addPackagedProductToCart(found)
            }
            BarcodeScanOutcome.AddedToCart(found)
        } else {
            BarcodeScanOutcome.NotFound(barcode)
        }
    }

    fun completeBill(
        payments: List<PaymentLineDraft>,
        notes: String = "",
        onSuccess: (BillEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        val ctx = _tenantContext.value ?: return
        val cart = _cartState.value
        val offline = sessionState.value.isOfflineMode
        viewModelScope.launch {
            repository.completeBill(
                ctx = ctx,
                idempotencyKey = cart.idempotencyKey,
                customerId = cart.selectedCustomer?.id,
                lines = cart.lines,
                billDiscountPaise = cart.effectiveBillDiscountPaise,
                payments = payments,
                isOfflineMode = offline,
                notes = notes
            ).onSuccess { bill ->
                _lastCompletedBillId.value = bill.id
                _cartState.value = PosCartState()
                _events.emit("Bill ${bill.billNumber} completed (${PricingCalculator.formatInr(bill.grandTotalPaise)})")
                onSuccess(bill)
            }.onFailure {
                onError(it.message ?: "Could not complete bill")
            }
        }
    }

    fun voidOrRefundBill(billId: String, status: BillStatus, reason: String) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.voidOrRefundBill(ctx, billId, status, reason)
                .onSuccess { _events.emit("Bill marked as ${status.label} & stock restored") }
                .onFailure { _events.emit(it.message ?: "Action failed") }
        }
    }

    // --- Products & Inventory ---
    fun saveProduct(
        existingId: String?,
        name: String,
        description: String,
        sku: String,
        barcode: String?,
        categoryName: String,
        brand: String,
        purchasePricePaise: Long,
        sellingPricePaise: Long,
        mrpPaise: Long?,
        taxRatePercent: BigDecimal,
        rateQuantity: BigDecimal,
        rateUnit: UnitType,
        baseUnit: UnitType,
        isLoose: Boolean,
        quickQuantitiesCsv: String,
        stockQuantity: BigDecimal,
        minStockLevel: BigDecimal,
        isPublicVisible: Boolean,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.saveProduct(
                ctx = ctx,
                existingId = existingId,
                name = name,
                description = description,
                sku = sku,
                barcode = barcode,
                categoryName = categoryName,
                brand = brand,
                purchasePricePaise = purchasePricePaise,
                sellingPricePaise = sellingPricePaise,
                mrpPaise = mrpPaise,
                taxRatePercent = taxRatePercent,
                rateQuantity = rateQuantity,
                rateUnit = rateUnit,
                baseUnit = baseUnit,
                isLoose = isLoose,
                quickQuantitiesCsv = quickQuantitiesCsv,
                initialOrCurrentStock = stockQuantity,
                minStockLevel = minStockLevel,
                isPublicVisible = isPublicVisible
            ).onSuccess {
                _events.emit("Saved ${it.name}")
                onDone()
            }.onFailure {
                onError(it.message ?: "Failed to save product")
            }
        }
    }

    fun showMessage(message: String) {
        _events.tryEmit(message)
    }

    fun generateBarcode(onResult: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            runCatching { repository.generateUniqueBarcode(ctx) }
                .onSuccess(onResult)
                .onFailure { _events.emit(it.message ?: "Could not generate barcode") }
        }
    }

    fun assignMissingBarcodes() {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.assignMissingBarcodes(ctx)
                .onSuccess { n -> _events.emit(if (n == 0) "Every product already has a barcode" else "Generated barcodes for $n products") }
                .onFailure { _events.emit(it.message ?: "Could not generate barcodes") }
        }
    }

    fun archiveProduct(productId: String, active: Boolean) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.archiveProduct(ctx, productId, active)
                .onSuccess { _events.emit(if (active) "Product restored" else "Product archived") }
                .onFailure { _events.emit(it.message ?: "Failed") }
        }
    }

    fun importProductsCsv(csvText: String, onSuccess: (Int) -> Unit, onError: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.importProductsCsv(ctx, csvText)
                .onSuccess { count ->
                    _events.emit("Imported $count products")
                    onSuccess(count)
                }
                .onFailure { onError(it.message ?: "CSV import failed") }
        }
    }

    fun loadStarterCatalog() {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.populateStarterKiranaCatalog(ctx)
                .onSuccess { count -> _events.emit("Added $count starter Kirana items") }
                .onFailure { _events.emit(it.message ?: "Failed to populate catalog") }
        }
    }

    fun adjustStock(productId: String, reason: StockMovementReason, delta: BigDecimal, note: String, onDone: () -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.adjustStock(ctx, productId, reason, delta, note)
                .onSuccess {
                    _events.emit("Stock updated (${reason.label})")
                    onDone()
                }
                .onFailure { _events.emit(it.message ?: "Stock adjustment failed") }
        }
    }

    // --- Customers & Khata ---
    fun addCustomer(name: String, phone: String, address: String, notes: String, onDone: (CustomerEntity) -> Unit, onError: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.addCustomer(ctx, name, phone, address, notes)
                .onSuccess {
                    _events.emit("Added customer ${it.name}")
                    onDone(it)
                }
                .onFailure { onError(it.message ?: "Failed to add customer") }
        }
    }

    fun recordKhataPayment(customerId: String, amountPaise: Long, method: PaymentMethod, note: String, onDone: () -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.recordKhataPayment(ctx, customerId, amountPaise, method, note)
                .onSuccess {
                    _events.emit("Khata payment recorded")
                    onDone()
                }
                .onFailure { _events.emit(it.message ?: "Payment failed") }
        }
    }

    // --- Store Settings, Staff, Subscription & Super Admin ---
    fun updateStoreSettings(updated: TenantEntity) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.updateStoreSettings(ctx, updated)
                .onSuccess { _events.emit("Store settings saved") }
                .onFailure { _events.emit(it.message ?: "Failed to save settings") }
        }
    }

    val pendingPlanRequests: StateFlow<List<AuditLogEntity>> = tenantContext
        .flatMapLatest { ctx ->
            if (ctx == null) flowOf(emptyList()) else repository.observePendingPlanRequestsForTenant(ctx.tenant.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun requestPlanChange(planId: String, annual: Boolean) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.requestPlanChange(ctx, planId, annual)
                .onSuccess { _events.emit("Upgrade request sent. Your plan activates once the platform admin approves it.") }
                .onFailure { _events.emit(it.message ?: "Could not send request") }
        }
    }

    fun addStaffMember(name: String, phone: String, password: String, role: UserRole, onDone: () -> Unit, onError: (String) -> Unit) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.addStaffMember(ctx, name, phone, password, role)
                .onSuccess {
                    _events.emit("Staff member $name added as ${role.label}")
                    onDone()
                }
                .onFailure { onError(it.message ?: "Could not add staff") }
        }
    }

    fun updateStaffRole(membershipId: String, role: UserRole, active: Boolean) {
        val ctx = _tenantContext.value ?: return
        viewModelScope.launch {
            repository.updateStaffRole(ctx, membershipId, role, active)
                .onSuccess { _events.emit("Staff role updated") }
                .onFailure { _events.emit(it.message ?: "Update failed") }
        }
    }

    class Factory(
        private val repository: KiranaRepository,
        private val sessionPreferences: SessionPreferences,
        private val syncEngine: SyncEngine? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return KiranaViewModel(repository, sessionPreferences, syncEngine) as T
        }
    }
}
