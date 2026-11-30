package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.BillWithDetails
import com.example.data.local.TenantEntity
import com.example.domain.PricingCalculator
import com.example.ui.KiranaViewModel
import com.example.ui.components.QrCodeCanvas
import com.example.ui.components.StatusChip
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.launch

@Composable
fun AuthAndOnboardingScreen(
    viewModel: KiranaViewModel
) {
    val authLoading by viewModel.authLoading.collectAsStateWithLifecycle()
    val publicTenants by viewModel.publicTenants.collectAsStateWithLifecycle()
    val adminDefaultPwd by viewModel.adminUsesDefaultPassword.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Brand Hero Banner
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column {
                        Image(
                            painter = painterResource(id = R.drawable.img_kirana_hero),
                            contentDescription = "KiranaHub Smart Store Counter",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(155.dp)
                                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "KiranaHub",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Multi-Tenant Smart Kirana POS, Loose Billing & Khata",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusChip(
                                label = "SaaS POS",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0; errorMessage = null },
                        text = { Text("Shop Login") },
                        modifier = Modifier.testTag("tab_login")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1; errorMessage = null },
                        text = { Text("Register Store") },
                        modifier = Modifier.testTag("tab_register")
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2; errorMessage = null },
                        text = { Text("Customer") },
                        modifier = Modifier.testTag("tab_customer_portal")
                    )
                }

                if (errorMessage != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                when (selectedTab) {
                    0 -> LoginTab(
                        isLoading = authLoading,
                        adminDefaultHint = adminDefaultPwd,
                        onLogin = { phone, pwd ->
                            errorMessage = null
                            viewModel.login(phone, pwd) { errorMessage = it }
                        },
                        onAdminLogin = { phone, pwd ->
                            errorMessage = null
                            viewModel.loginPlatformAdmin(phone, pwd) { errorMessage = it }
                        },
                        onModeChanged = { errorMessage = null },
                        onLaunchSandbox = {
                            errorMessage = null
                            viewModel.launchMultiTenantDemo { errorMessage = it }
                        }
                    )
                    1 -> RegisterStoreTab(
                        isLoading = authLoading,
                        generateOtp = { viewModel.generateDevOtp() },
                        onRegister = { fullName, phone, email, password, storeName, address, city, state, pin, bizType, gstin, prefix, loadStarter ->
                            errorMessage = null
                            viewModel.registerStore(
                                fullName = fullName,
                                phone = phone,
                                email = email,
                                password = password,
                                storeName = storeName,
                                address = address,
                                city = city,
                                state = state,
                                pinCode = pin,
                                businessType = bizType,
                                gstin = gstin,
                                invoicePrefix = prefix,
                                loadStarterItems = loadStarter,
                                onError = { errorMessage = it }
                            )
                        }
                    )
                    2 -> CustomerPublicPortalTab(
                        viewModel = viewModel,
                        publicTenants = publicTenants
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginTab(
    isLoading: Boolean,
    adminDefaultHint: Boolean,
    onLogin: (String, String) -> Unit,
    onAdminLogin: (String, String) -> Unit,
    onModeChanged: () -> Unit,
    onLaunchSandbox: () -> Unit
) {
    var adminMode by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                androidx.compose.material3.FilterChip(
                    selected = !adminMode,
                    onClick = { adminMode = false; password = ""; onModeChanged() },
                    label = { Text("Store owner / staff") },
                    leadingIcon = { Icon(Icons.Default.Storefront, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f).testTag("login_mode_store")
                )
                androidx.compose.material3.FilterChip(
                    selected = adminMode,
                    onClick = { adminMode = true; password = ""; onModeChanged() },
                    label = { Text("Platform admin") },
                    leadingIcon = { Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f).testTag("login_mode_admin")
                )
            }

            Text(
                if (adminMode) "Sign in to the admin console" else "Sign in to your store",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (adminMode) "For the KiranaHub owner: manage all stores, plans and payments."
                else "Owners, managers and cashiers sign in with their mobile number.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter { c -> c.isDigit() }.take(12) },
                label = { Text("Mobile number") },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("login_phone_input")
            )
            com.example.ui.components.PasswordField(
                value = password,
                onValueChange = { password = it },
                label = if (adminMode) "Admin password" else "Password / staff PIN",
                modifier = Modifier.testTag("login_password_input")
            )
            Button(
                onClick = { if (adminMode) onAdminLogin(phone, password) else onLogin(phone, password) },
                enabled = !isLoading && phone.isNotBlank() && password.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("login_submit_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(if (adminMode) "Open admin console" else "Sign in")
                }
            }

            if (adminMode && adminDefaultHint) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("First-time setup", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text(
                            "Mobile ${com.example.data.repository.KiranaRepository.DEFAULT_ADMIN_PHONE} • Password ${com.example.data.repository.KiranaRepository.DEFAULT_ADMIN_PASSWORD}\nThis hint disappears once you change the password in Account.",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (!adminMode) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Try it with sample data",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Creates two demo stores (Sharma Kirana Store & Gupta General Store) with loose staples, barcode items and Khata customers. Demo login: 9876543210 / 1234.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onLaunchSandbox,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("launch_demo_sandbox_button")
                ) {
                    Icon(Icons.Default.Storefront, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open demo stores")
                }
            }
        }
    }
}

@Composable
private fun RegisterStoreTab(
    isLoading: Boolean,
    generateOtp: () -> String,
    onRegister: (
        fullName: String,
        phone: String,
        email: String,
        password: String,
        storeName: String,
        address: String,
        city: String,
        state: String,
        pin: String,
        bizType: String,
        gstin: String,
        prefix: String,
        loadStarter: Boolean
    ) -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    var sentOtp by remember { mutableStateOf<String?>(null) }
    var otpInput by remember { mutableStateOf("") }
    var otpVerified by remember { mutableStateOf(false) }

    var storeName by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("") }
    var pinCode by remember { mutableStateOf("") }
    var businessType by remember { mutableStateOf("Kirana & General Store") }
    var gstin by remember { mutableStateOf("") }
    var invoicePrefix by remember { mutableStateOf("") }
    var loadStarterItems by remember { mutableStateOf(true) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (step == 1) "Step 1/2: Owner & OTP Verification" else "Step 2/2: Store Profile & Billing Setup",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                StatusChip(
                    label = "14-Day Trial",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            if (step == 1) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Owner Full Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reg_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = {
                        phone = it
                        otpVerified = false
                        sentOtp = null
                    },
                    label = { Text("10-Digit Mobile Number *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reg_phone_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Create Password / PIN (min 4 chars) *") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reg_password_input")
                )

                if (!otpVerified) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { sentOtp = generateOtp() },
                            enabled = phone.trim().length >= 10,
                            modifier = Modifier.testTag("send_otp_button")
                        ) {
                            Text(if (sentOtp == null) "Send OTP" else "Resend OTP")
                        }
                        if (sentOtp != null) {
                            Text(
                                text = "Dev OTP: $sentOtp",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (sentOtp != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = otpInput,
                                onValueChange = { otpInput = it },
                                label = { Text("Enter 6-Digit OTP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("reg_otp_input")
                            )
                            Button(
                                onClick = {
                                    if (otpInput.trim() == sentOtp) {
                                        otpVerified = true
                                    }
                                },
                                enabled = otpInput.trim().length == 6,
                                modifier = Modifier.height(54.dp).testTag("verify_otp_button")
                            ) {
                                Text("Verify")
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text("Mobile number verified", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }

                Button(
                    onClick = { step = 2 },
                    enabled = fullName.isNotBlank() && phone.trim().length >= 10 && password.length >= 4 && otpVerified,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("reg_next_step_button")
                ) {
                    Text("Continue to Store Setup")
                }
            } else {
                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it },
                    label = { Text("Shop / Kirana Name *") },
                    leadingIcon = { Icon(Icons.Outlined.Store, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reg_store_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Kirana & General", "Supermarket", "Provision Store").forEach { type ->
                        FilterChip(
                            selected = businessType == type,
                            onClick = { businessType = type },
                            label = { Text(type) }
                        )
                    }
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Shop Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text("City") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pinCode,
                        onValueChange = { pinCode = it },
                        label = { Text("PIN Code") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gstin,
                        onValueChange = { gstin = it },
                        label = { Text("GSTIN (Optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f)
                    )
                    OutlinedTextField(
                        value = invoicePrefix,
                        onValueChange = { invoicePrefix = it.take(4) },
                        label = { Text("Bill Prefix") },
                        placeholder = { Text("KH") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = loadStarterItems,
                        onCheckedChange = { loadStarterItems = it }
                    )
                    Text(
                        text = "Include starter Indian Kirana items (Dal, Rice, Atta, Parle-G) for instant billing",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { step = 1 },
                        modifier = Modifier.weight(0.4f).height(48.dp)
                    ) {
                        Text("Back")
                    }
                    Button(
                        onClick = {
                            onRegister(
                                fullName, phone, email, password,
                                storeName, address, city, state, pinCode,
                                businessType, gstin, invoicePrefix, loadStarterItems
                            )
                        },
                        enabled = !isLoading && storeName.isNotBlank(),
                        modifier = Modifier.weight(0.6f).height(48.dp).testTag("reg_create_store_button")
                    ) {
                        Text("Create Store & Start Trial")
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerPublicPortalTab(
    viewModel: KiranaViewModel,
    publicTenants: List<TenantEntity>
) {
    val scope = rememberCoroutineScope()
    var tokenInput by remember { mutableStateOf("") }
    var verifiedReceipt by remember { mutableStateOf<Pair<TenantEntity, BillWithDetails>?>(null) }
    var tokenError by remember { mutableStateOf<String?>(null) }
    var selectedShop by remember { mutableStateOf<TenantEntity?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Verify Digital Receipt", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    "No account needed. Paste your digital receipt verification token to inspect your bill.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("Receipt Token") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                tokenError = null
                                val res = viewModel.verifyPublicReceiptToken(tokenInput)
                                if (res == null) {
                                    verifiedReceipt = null
                                    tokenError = "No receipt found for token"
                                } else {
                                    verifiedReceipt = res
                                }
                            }
                        },
                        enabled = tokenInput.isNotBlank(),
                        modifier = Modifier.height(54.dp)
                    ) {
                        Text("View")
                    }
                }
                if (tokenError != null) {
                    Text(tokenError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                verifiedReceipt?.let { (tenant, billDetails) ->
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(tenant.name, fontWeight = FontWeight.Bold)
                            Text("Bill ${billDetails.bill.billNumber}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "Grand Total: ${PricingCalculator.formatInr(billDetails.bill.grandTotalPaise)}",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        QrCodeCanvas(token = billDetails.bill.receiptToken, sizeDp = 64.dp)
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Public Kirana Store Catalogs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (publicTenants.isEmpty()) {
                    Text(
                        "No public store catalogs published yet on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    publicTenants.forEach { shop ->
                        OutlinedButton(
                            onClick = { selectedShop = if (selectedShop?.id == shop.id) null else shop },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${shop.name} • ${shop.city} (${shop.storeHours})")
                        }
                        if (selectedShop?.id == shop.id) {
                            val pubProducts by viewModel.observePublicProducts(shop.id).collectAsStateWithLifecycle(emptyList())
                            Column(
                                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Ph: ${shop.phone} | ${shop.address}", style = MaterialTheme.typography.bodySmall)
                                if (pubProducts.isEmpty()) {
                                    Text("No public items listed.", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    pubProducts.take(10).forEach { prod ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(prod.name, style = MaterialTheme.typography.bodySmall)
                                            Text(
                                                "${PricingCalculator.formatInr(prod.sellingPricePaise)}/${prod.rateUnit.shortLabel}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                                fontWeight = FontWeight.SemiBold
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
    }
}
