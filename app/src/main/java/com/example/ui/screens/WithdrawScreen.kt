package com.example.ui.screens
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.AccountBalance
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
import com.example.ui.theme.ObsidianCanvas

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WithdrawScreen(
    usableBalance: Double,
    totalBalance: Double = usableBalance,
    isVerified: Boolean = true,
    userEmail: String = "",
    onWithdrawSubmit: suspend (Double, String, Boolean) -> Boolean,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedMethod by remember { mutableStateOf("UPI") } // "UPI" or "BANK"
    var amountText by remember { mutableStateOf("") }

    var upiId by remember { mutableStateOf("") }
    var accountNumber by remember { mutableStateOf("") }
    var ifscCode by remember { mutableStateOf("") }
    var accountHolderName by remember { mutableStateOf("") }

    var isSubmitting by remember { mutableStateOf(false) }

    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isVisible = true
    }

    val entranceScale by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0.93f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 360f
        ),
        label = "entranceScale"
    )

    val entranceAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "entranceAlpha"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Withdraw",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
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

                        // Soft crimson ambient glow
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

                        // Main vibrant crimson laser ribbon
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
                        // Header with Stack Icon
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

                            Text(
                                text = "Balance",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF94A3B8)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Withdraw Balance",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF94A3B8)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "₹${String.format("%,.0f", usableBalance)}",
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
                                    text = "Total Balance",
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // UPI Button (Real Official UPI Arrow + Clean Label)
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedMethod = "UPI" },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedMethod == "UPI") Color(0xFF180A0F) else Color(0xFF0F1219),
                    border = BorderStroke(
                        if (selectedMethod == "UPI") 1.4.dp else 1.dp,
                        if (selectedMethod == "UPI") Color(0xFFFF253A) else Color(0xFF1E2330)
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_upi_arrow),
                            contentDescription = "UPI",
                            modifier = Modifier.size(20.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "UPI",
                            fontSize = 15.sp,
                            fontWeight = if (selectedMethod == "UPI") FontWeight.Bold else FontWeight.Medium,
                            color = if (selectedMethod == "UPI") Color.White else Color(0xFF94A3B8)
                        )
                    }
                }

                // Bank Button
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedMethod = "BANK" },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedMethod == "BANK") Color(0xFF180A0F) else Color(0xFF0F1219),
                    border = BorderStroke(
                        if (selectedMethod == "BANK") 1.4.dp else 1.dp,
                        if (selectedMethod == "BANK") Color(0xFFFF253A) else Color(0xFF1E2330)
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccountBalance,
                            contentDescription = "Bank",
                            tint = if (selectedMethod == "BANK") Color(0xFFFF253A) else Color(0xFF94A3B8),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Bank",
                            fontSize = 15.sp,
                            fontWeight = if (selectedMethod == "BANK") FontWeight.Bold else FontWeight.Medium,
                            color = if (selectedMethod == "BANK") Color.White else Color(0xFF94A3B8)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter Withdraw Amount",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFE2E8F0)
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() } && input.length <= 6) {
                            amountText = input
                        }
                    },
                    prefix = {
                        Text(
                            text = "₹",
                            color = Color(0xFFFF253A),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    placeholder = {
                        Text("Enter amount", color = Color(0xFF64748B), fontSize = 15.sp)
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

                // Quick Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("100", "500", "1000").forEach { quick ->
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
                                .clickable { amountText = quick }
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

                    // Withdraw All
                    val usableInt = usableBalance.toInt().toString()
                    val isAll = amountText == usableInt && usableBalance > 0
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isAll) Color(0xFF240A10) else Color(0xFF12151F),
                        border = BorderStroke(
                            1.dp,
                            if (isAll) Color(0xFFFF253A) else Color(0xFF1E2330)
                        ),
                        modifier = Modifier
                            .weight(1.2f)
                            .clickable {
                                if (usableBalance > 0) amountText = usableInt
                            }
                    ) {
                        Text(
                            text = "Withdraw All",
                            color = if (isAll) Color(0xFFFF253A) else Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }

            if (selectedMethod == "UPI") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter UPI ID",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE2E8F0)
                    )

                    OutlinedTextField(
                        value = upiId,
                        onValueChange = { upiId = it.trim() },
                        placeholder = {
                            Text(
                                "e.g. yourname@okhdfcbank or mobile@upi",
                                color = Color(0xFF64748B),
                                fontSize = 14.sp
                            )
                        },
                        singleLine = true,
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
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Bank Account Details",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE2E8F0)
                    )

                    OutlinedTextField(
                        value = accountHolderName,
                        onValueChange = { accountHolderName = it },
                        placeholder = { Text("Account Holder Name", color = Color(0xFF64748B), fontSize = 14.sp) },
                        singleLine = true,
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

                    OutlinedTextField(
                        value = accountNumber,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) accountNumber = it },
                        placeholder = { Text("Bank Account Number", color = Color(0xFF64748B), fontSize = 14.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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

                    OutlinedTextField(
                        value = ifscCode,
                        onValueChange = { ifscCode = it.uppercase().trim() },
                        placeholder = { Text("Bank IFSC Code (e.g. HDFC0001234)", color = Color(0xFF64748B), fontSize = 14.sp) },
                        singleLine = true,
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
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val amountVal = amountText.toDoubleOrNull() ?: 0.0
            val isValid = if (selectedMethod == "UPI") {
                amountVal in 50.0..usableBalance && upiId.contains("@")
            } else {
                amountVal in 50.0..usableBalance && accountNumber.length >= 8 && ifscCode.length >= 4 && accountHolderName.isNotBlank()
            }

            val buttonBrush = if (isValid && !isSubmitting) {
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
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(buttonBrush)
                    .clickable(enabled = isValid && !isSubmitting) {
                        if (amountVal > usableBalance) {
                            Toast.makeText(context, "Insufficient balance", Toast.LENGTH_SHORT).show()
                            return@clickable
                        }
                        if (amountVal < 50.0) {
                            Toast.makeText(context, "Minimum withdrawal is ₹50", Toast.LENGTH_SHORT).show()
                            return@clickable
                        }
                        isSubmitting = true
                        val destination = if (selectedMethod == "UPI") upiId.trim() else "A/C: ${accountNumber.trim()} | IFSC: ${ifscCode.trim().uppercase()} | Holder: ${accountHolderName.trim()}"
                        scope.launch {
                            val success = onWithdrawSubmit(amountVal, destination, selectedMethod == "UPI")
                            if (success) {
                                Toast.makeText(context, "Withdrawal submitted successfully", Toast.LENGTH_SHORT).show()
                                onBackClick()
                            } else {
                                Toast.makeText(context, "Withdrawal failed. Please retry.", Toast.LENGTH_SHORT).show()
                                isSubmitting = false
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Text(
                        text = "Withdraw",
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
