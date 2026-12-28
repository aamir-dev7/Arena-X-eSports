package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.security.SecurityProtectionEngine
import com.example.ui.theme.ObsidianCanvas
import com.example.util.GamingSoundEngine
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

private const val ARENA_X_PAYEE_NAME = "ArenaX Official Esports"

private enum class GatewayCheckoutStage {
    IDLE,
    CREATING_ORDER,
    AWAITING_UPI_APP,
    VERIFYING_BANK,
    PAYMENT_FAILED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DepositScreen(
    currentBalance: Double,
    totalBalance: Double = currentBalance,
    upiVpa: String = "",
    payeeName: String = ARENA_X_PAYEE_NAME,
    onInitiateYouPiOrder: suspend (amount: Double, method: String) -> Pair<Boolean, String> = { _, _ -> Pair(false, "") },
    onObserveYouPiOrder: (orderId: String, onApproved: () -> Unit) -> ListenerRegistration = { _, _ ->
        ListenerRegistration { }
    },
    onAutoVerifyUpiPayment: suspend (
        amount: Double,
        method: String,
        orderId: String,
        approvalRefNo: String,
        rawResponse: String
    ) -> Pair<Boolean, String> = { _, _, _, _, _ -> Pair(false, "") },
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var amountText by remember { mutableStateOf("100") }
    var selectedUpiApp by remember { mutableStateOf("PhonePe") } // PhonePe, GPay, Paytm, BHIM

    var checkoutStage by remember { mutableStateOf(GatewayCheckoutStage.IDLE) }
    var failureMessage by remember { mutableStateOf("") }
    var activeOrderId by remember { mutableStateOf("") }

    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isVisible = true
    }

    // Observe active order in real time in case server/webhook approves asynchronously
    DisposableEffect(activeOrderId) {
        val reg = if (activeOrderId.isNotBlank()) {
            onObserveYouPiOrder(activeOrderId) {
                checkoutStage = GatewayCheckoutStage.IDLE
            }
        } else null
        onDispose {
            try { reg?.remove() } catch (_: Exception) {}
        }
    }

    val entranceScale by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0.93f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 360f
        ),
        label = "depositEntranceScale"
    )

    val entranceAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "depositEntranceAlpha"
    )

    val activePayeeName = payeeName.trim().ifBlank { ARENA_X_PAYEE_NAME }
    val amountVal = amountText.toDoubleOrNull() ?: 0.0

    val upiPaymentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val response = data?.getStringExtra("response") ?: ""
        val extraStatus = data?.getStringExtra("Status") ?: data?.getStringExtra("status") ?: ""

        val rawBundle = StringBuilder()
        data?.extras?.keySet()?.forEach { key ->
            rawBundle.append("$key=${data.extras?.get(key)};")
        }

        var parsedStatus = extraStatus.trim()
        var txnRef = ""
        var responseCode = ""
        var returnedOrderId = ""

        val parts = response.split("&")
        for (part in parts) {
            val kv = part.split("=", limit = 2)
            if (kv.size == 2) {
                val k = kv[0].lowercase().trim()
                val v = kv[1].trim()
                when (k) {
                    "status" -> if (v.isNotBlank()) parsedStatus = v
                    "approvalrefno", "txnref", "refid", "rrn" -> {
                        val digitsOnly = v.filter { it.isDigit() }
                        if (digitsOnly.length in 10..12) {
                            txnRef = digitsOnly
                        } else if (v.isNotBlank() && txnRef.isBlank()) {
                            txnRef = v
                        }
                    }
                    "responsecode" -> responseCode = v
                    "txnid", "tr" -> if (v.isNotBlank()) returnedOrderId = v
                }
            }
        }

        // Also check direct extras if UPI app populated UTR in a separate bundle key
        if (txnRef.isBlank()) {
            val fallbackRef = (data?.getStringExtra("ApprovalRefNo")
                ?: data?.getStringExtra("txnRef")
                ?: "").trim()
            val digitsOnly = fallbackRef.filter { it.isDigit() }
            if (digitsOnly.length in 10..12) {
                txnRef = digitsOnly
            }
        }

        val fullTrace = "RES=$response|STATUS=$parsedStatus|CODE=$responseCode|ORDER=$activeOrderId|EXTRA=$rawBundle"

        // STRICT MULTI-GATE NPCI CHECK:
        // 1. Status must explicitly be SUCCESS (never approve cancelled/empty RESULT_OK or SUBMITTED/FAILURE)
        // 2. Bank UTR / ApprovalRefNo must be a real 10-to-12 digit numeric NPCI reference (never "AUTO_VERIFIED")
        // 3. If the UPI app echoed back txnId/tr, it must match our activeOrderId
        val isExplicitSuccess = parsedStatus.equals("SUCCESS", ignoreCase = true) &&
            !response.contains("Status=FAILURE", ignoreCase = true) &&
            !response.contains("Status=SUBMITTED", ignoreCase = true) &&
            (responseCode.isBlank() || responseCode == "00" || responseCode == "0")

        val isStrictNumericUtr = txnRef.length in 10..12 && txnRef.all { it.isDigit() }
        val isOrderMatched = returnedOrderId.isBlank() ||
            returnedOrderId.equals(activeOrderId, ignoreCase = true) ||
            returnedOrderId.contains(activeOrderId, ignoreCase = true)

        if (isExplicitSuccess && isStrictNumericUtr && isOrderMatched && activeOrderId.isNotBlank()) {
            checkoutStage = GatewayCheckoutStage.VERIFYING_BANK
            GamingSoundEngine.playSpecialClick()
            val sanitizedTrace = fullTrace.replace("\n", " ").replace("\r", " ")
            val normalizedTrace = ("Status=SUCCESS&$sanitizedTrace").take(390)
            scope.launch {
                val (verified, msg) = onAutoVerifyUpiPayment(
                    amountVal,
                    selectedUpiApp,
                    activeOrderId,
                    txnRef,
                    normalizedTrace
                )
                if (verified) {
                    checkoutStage = GatewayCheckoutStage.IDLE
                } else {
                    checkoutStage = GatewayCheckoutStage.PAYMENT_FAILED
                    failureMessage = msg.ifBlank {
                        "Payment verification failed. No balance was credited."
                    }
                }
            }
        } else {
            checkoutStage = GatewayCheckoutStage.PAYMENT_FAILED
            failureMessage = when {
                parsedStatus.equals("SUBMITTED", ignoreCase = true) ||
                    parsedStatus.equals("PENDING", ignoreCase = true) ->
                    "Payment is still pending at your bank. Wallet is credited only on confirmed payment success."
                parsedStatus.equals("FAILURE", ignoreCase = true) ->
                    "UPI payment was declined by your bank. No money was deducted."
                else ->
                    "Payment was cancelled or not completed in $selectedUpiApp."
            }
        }
    }

    fun launchDirectUpiGateway(appChoice: String) {
        if (amountVal < 10.0) {
            Toast.makeText(context, "Minimum deposit amount is ₹10", Toast.LENGTH_SHORT).show()
            return
        }
        val cleanVpa = upiVpa.trim()
        if (cleanVpa.isBlank() || !cleanVpa.contains("@") || cleanVpa.startsWith("PROTECTED", ignoreCase = true)) {
            checkoutStage = GatewayCheckoutStage.PAYMENT_FAILED
            failureMessage = "Merchant UPI ID is not configured by Admin. Please update Receiver UPI ID in Admin Settings."
            return
        }

        selectedUpiApp = appChoice
        failureMessage = ""
        checkoutStage = GatewayCheckoutStage.CREATING_ORDER

        scope.launch {
            val (success, orderId) = onInitiateYouPiOrder(amountVal, appChoice)
            if (success && orderId.isNotBlank()) {
                activeOrderId = orderId
                checkoutStage = GatewayCheckoutStage.AWAITING_UPI_APP

                val safePayee = Uri.encode(activePayeeName)
                val safeNote = Uri.encode("ArenaX Instant Deposit $orderId")
                val formattedAmount = String.format(java.util.Locale.US, "%.2f", amountVal)
                val upiUri = Uri.parse(
                    "upi://pay?pa=${Uri.encode(cleanVpa)}&pn=$safePayee&am=$formattedAmount&cu=INR&tn=$safeNote&tr=$orderId"
                )

                val targetPkg = when (appChoice) {
                    "PhonePe" -> "com.phonepe.app"
                    "GPay" -> "com.google.android.apps.nbu.paisa.user"
                    "Paytm" -> "net.one97.paytm"
                    "BHIM" -> "in.org.npci.upiapp"
                    else -> null
                }

                val upiIntent = Intent(Intent.ACTION_VIEW, upiUri).apply {
                    if (targetPkg != null) {
                        setPackage(targetPkg)
                    }
                }

                try {
                    upiPaymentLauncher.launch(upiIntent)
                } catch (_: Exception) {
                    val chooserIntent = Intent(Intent.ACTION_VIEW, upiUri)
                    try {
                        upiPaymentLauncher.launch(chooserIntent)
                    } catch (_: Exception) {
                        checkoutStage = GatewayCheckoutStage.PAYMENT_FAILED
                        failureMessage = "No UPI app found on this device. Please install PhonePe, Google Pay, Paytm, or BHIM."
                    }
                }
            } else {
                checkoutStage = GatewayCheckoutStage.PAYMENT_FAILED
                failureMessage = "Could not create secure payment order. Please check your internet connection."
            }
        }
    }

    val isBusy = checkoutStage == GatewayCheckoutStage.CREATING_ORDER ||
        checkoutStage == GatewayCheckoutStage.AWAITING_UPI_APP ||
        checkoutStage == GatewayCheckoutStage.VERIFYING_BANK

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "ArenaPay Instant Deposit",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick, enabled = !isBusy) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianCanvas
                )
            )
        },
        containerColor = ObsidianCanvas
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .graphicsLayer {
                    scaleX = entranceScale
                    scaleY = entranceScale
                    alpha = entranceAlpha
                }
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Balance Overview Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp)),
                color = Color(0xFF0F1219),
                border = BorderStroke(1.dp, Color(0xFF1E2330)),
                shadowElevation = 4.dp
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Canvas(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(20.dp))
                    ) {
                        val w = size.width
                        val h = size.height

                        val underWave = Path().apply {
                            moveTo(w * 0.42f, 0f)
                            cubicTo(
                                w * 0.62f, h * 0.15f,
                                w * 0.70f, h * 0.88f,
                                w, h * 0.68f
                            )
                            lineTo(w, 0f)
                            close()
                        }
                        drawPath(
                            path = underWave,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFFF253A).copy(alpha = 0.25f),
                                    Color(0xFF3B0D14).copy(alpha = 0.04f)
                                ),
                                start = Offset(w * 0.42f, 0f),
                                end = Offset(w, h * 0.68f)
                            )
                        )

                        val mainWave = Path().apply {
                            moveTo(w * 0.60f, 0f)
                            cubicTo(
                                w * 0.74f, h * 0.12f,
                                w * 0.80f, h * 0.60f,
                                w, h * 0.46f
                            )
                            lineTo(w, 0f)
                            close()
                        }
                        drawPath(
                            path = mainWave,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFFF253A),
                                    Color(0xFFDC2626),
                                    Color(0xFF7F1D1D)
                                ),
                                start = Offset(w * 0.60f, 0f),
                                end = Offset(w, h * 0.46f)
                            )
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF220A10))
                                        .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.size(18.dp)) {
                                        val w = size.width
                                        val h = size.height
                                        fun drawDiamond(yOff: Float, color: Color) {
                                            val p = Path().apply {
                                                moveTo(w * 0.5f, yOff)
                                                lineTo(w * 0.9f, yOff + h * 0.22f)
                                                lineTo(w * 0.5f, yOff + h * 0.44f)
                                                lineTo(w * 0.1f, yOff + h * 0.22f)
                                                close()
                                            }
                                            drawPath(p, color = color, style = Stroke(width = 1.6f))
                                        }
                                        drawDiamond(0f, Color(0xFFFF253A))
                                        drawDiamond(h * 0.24f, Color(0xFFFF253A).copy(alpha = 0.85f))
                                        drawDiamond(h * 0.48f, Color(0xFFFF253A).copy(alpha = 0.65f))
                                    }
                                }

                                Column {
                                    Text(
                                        text = "ArenaX Official Esports",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Verified ArenaPay Merchant • Instant Auto-Credit",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF10B981)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Usable Balance",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF94A3B8)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "₹${String.format("%,.0f", currentBalance)}",
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(42.dp)
                                    .background(Color(0xFF1E2330))
                            )

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Total Wallet",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF94A3B8)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "₹${String.format("%,.0f", totalBalance)}",
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Direct UPI Gateway Header Pill
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF140B10),
                border = BorderStroke(1.dp, Color(0xFFFF253A).copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_upi_arrow),
                            contentDescription = "UPI",
                            modifier = Modifier.size(22.dp),
                            contentScale = ContentScale.Fit
                        )
                        Column {
                            Text(
                                text = "Direct UPI Express Gateway",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Zero Manual UTR • Instant Balance Credit on Success",
                                fontSize = 11.5.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF064E3B).copy(alpha = 0.55f),
                        border = BorderStroke(0.8.dp, Color(0xFF10B981))
                    ) {
                        Text(
                            text = "LIVE",
                            color = Color(0xFF10B981),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Amount Input & Quick Chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter Deposit Amount",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFE2E8F0)
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() } && input.length <= 6) {
                            amountText = input
                            if (checkoutStage == GatewayCheckoutStage.PAYMENT_FAILED) {
                                checkoutStage = GatewayCheckoutStage.IDLE
                            }
                        }
                    },
                    enabled = !isBusy,
                    prefix = {
                        Text(
                            text = "₹",
                            color = Color(0xFFFF253A),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    placeholder = {
                        Text("Enter amount (Min ₹10)", color = Color(0xFF64748B), fontSize = 15.sp)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = LocalTextStyle.current.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFF253A),
                        unfocusedBorderColor = Color(0xFF1E2330),
                        cursorColor = Color(0xFFFF253A),
                        focusedContainerColor = Color(0xFF0F1219),
                        unfocusedContainerColor = Color(0xFF0F1219)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("50", "100", "200", "500", "1000").forEach { quick ->
                        val isSelected = amountText == quick
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) Color(0xFF240A10) else Color(0xFF12151F),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) Color(0xFFFF253A) else Color(0xFF1E2330)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !isBusy) {
                                    amountText = quick
                                    if (checkoutStage == GatewayCheckoutStage.PAYMENT_FAILED) {
                                        checkoutStage = GatewayCheckoutStage.IDLE
                                    }
                                }
                        ) {
                            Text(
                                text = "₹$quick",
                                color = if (isSelected) Color(0xFFFF253A) else Color(0xFFCBD5E1),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Select UPI App Grid (1-Tap Direct Launch or Select + Pay)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choose Your UPI App",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFE2E8F0)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val upiApps = listOf(
                        Triple("PhonePe", R.drawable.ic_phonepe, "PhonePe"),
                        Triple("GPay", R.drawable.ic_gpay, "Google Pay"),
                        Triple("Paytm", R.drawable.ic_paytm, "Paytm"),
                        Triple("BHIM", R.drawable.ic_bhim, "BHIM")
                    )

                    upiApps.forEach { (appKey, iconRes, label) ->
                        val isSelected = selectedUpiApp == appKey
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isBusy) { selectedUpiApp = appKey },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) Color(0xFF240A10) else Color(0xFF0F1219),
                            border = BorderStroke(
                                if (isSelected) 1.5.dp else 1.dp,
                                if (isSelected) Color(0xFFFF253A) else Color(0xFF1E2330)
                            )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = iconRes),
                                    contentDescription = label,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    }
                }
            }

            // Live Gateway Status / Failure Banner
            if (checkoutStage != GatewayCheckoutStage.IDLE) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (checkoutStage == GatewayCheckoutStage.PAYMENT_FAILED) {
                        Color(0xFF220A0E)
                    } else {
                        Color(0xFF0D1520)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (checkoutStage == GatewayCheckoutStage.PAYMENT_FAILED) {
                            Color(0xFFFF253A).copy(alpha = 0.6f)
                        } else {
                            Color(0xFF38BDF8).copy(alpha = 0.5f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = Color(0xFFFF253A),
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (checkoutStage) {
                                    GatewayCheckoutStage.CREATING_ORDER -> "Securing ArenaPay Order Token..."
                                    GatewayCheckoutStage.AWAITING_UPI_APP -> "Waiting for $selectedUpiApp Payment Confirmation..."
                                    GatewayCheckoutStage.VERIFYING_BANK -> "Verifying NPCI Bank Reference & Crediting Wallet..."
                                    GatewayCheckoutStage.PAYMENT_FAILED -> "Payment Not Completed"
                                    GatewayCheckoutStage.IDLE -> ""
                                },
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = when (checkoutStage) {
                                    GatewayCheckoutStage.CREATING_ORDER ->
                                        "Connecting to ArenaPay gateway for ₹${amountVal.toInt()}..."
                                    GatewayCheckoutStage.AWAITING_UPI_APP ->
                                        "Approve ₹${amountVal.toInt()} in $selectedUpiApp. Balance will be added automatically on success."
                                    GatewayCheckoutStage.VERIFYING_BANK ->
                                        "Confirming 12-digit NPCI UTR with ArenaX ledger..."
                                    GatewayCheckoutStage.PAYMENT_FAILED ->
                                        failureMessage
                                    GatewayCheckoutStage.IDLE -> ""
                                },
                                color = Color(0xFFCBD5E1),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Security Guarantee Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = null,
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "256-Bit Encrypted NPCI UPI • Auto-Credits Only on Verified Success",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            val isValid = amountVal >= 10.0
            val buttonBrush = if (isValid && !isBusy) {
                Brush.horizontalGradient(
                    colors = listOf(Color(0xFFFF253A), Color(0xFF990A17))
                )
            } else {
                Brush.horizontalGradient(
                    colors = listOf(Color(0xFF262C3A), Color(0xFF191D26))
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(buttonBrush)
                    .clickable(enabled = isValid && !isBusy) {
                        launchDirectUpiGateway(selectedUpiApp)
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = "Processing via $selectedUpiApp...",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        text = if (isValid) "Pay ₹${amountVal.toInt()} via $selectedUpiApp" else "Enter Minimum ₹10",
                        color = if (isValid) Color.White else Color(0xFF64748B),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
