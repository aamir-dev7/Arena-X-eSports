package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.ui.theme.*

// Authentication screen for user sign-in and account registration
@Composable
fun AuthScreen(
    onSignIn: (email: String, password: String, onResult: (Boolean, String?) -> Unit) -> Unit,
    onSignUpDirect: (email: String, password: String, referralCode: String, onResult: (Boolean, String?) -> Unit) -> Unit = { _, _, _, _ -> },
    onForgotPassword: (email: String, onResult: (Boolean, String) -> Unit) -> Unit = { _, _ -> },
    onGoogleSignIn: (onResult: (Boolean, String, Boolean) -> Unit) -> Unit = { _ -> },
    onSetPasswordForGoogleUser: (password: String, onResult: (Boolean, String) -> Unit) -> Unit = { _, _ -> }
) {
    var isSignUp by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showReferralInput by remember { mutableStateOf(false) }
    var referralCode by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var showSetPasswordDialog by remember { mutableStateOf(false) }
    var resetEmailInput by remember { mutableStateOf("") }
    var resetStatusMessage by remember { mutableStateOf<String?>(null) }
    var resetSuccess by remember { mutableStateOf(false) }
    var isResetLoading by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
    ) {
        GamingAtmosphereBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            ArenaXEsportsLogo()

            Spacer(modifier = Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .widthIn(max = 350.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF141722).copy(alpha = 0.94f),
                                Color(0xFF0C0E14).copy(alpha = 0.98f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                CrimsonNeon.copy(alpha = 0.7f),
                                CrimsonDark.copy(alpha = 0.4f),
                                Color(0xFF1E2230)
                            )
                        ),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactAuthTabSelector(
                        isSignUp = isSignUp,
                        onTabSelect = {
                            isSignUp = it
                            errorMessage = null
                        }
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    // Email Input (Compact 44dp height)
                    CompactAuthInputField(
                        value = email,
                        onValueChange = { email = it; errorMessage = null },
                        placeholder = "Email Address",
                        leadingIcon = Icons.Default.Email,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                        onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
                        trailingContent = {
                            if (email.isNotEmpty()) {
                                IconButton(
                                    onClick = { email = "" },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear",
                                        tint = TextMuted,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    )

                        // Password Input (Compact 44dp height)
                        CompactAuthInputField(
                            value = password,
                            onValueChange = { password = it; errorMessage = null },
                            placeholder = "Password",
                            leadingIcon = Icons.Default.Lock,
                            keyboardType = KeyboardType.Password,
                            isPassword = !passwordVisible,
                            imeAction = if (isSignUp) ImeAction.Next else ImeAction.Done,
                            onImeAction = {
                                if (isSignUp) {
                                    focusManager.moveFocus(FocusDirection.Down)
                                } else {
                                    focusManager.clearFocus()
                                }
                            },
                            trailingContent = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = "Toggle password visibility",
                                        tint = if (passwordVisible) CrimsonNeon else TextMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        )

                        if (!isSignUp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Text(
                                    text = "Forgot Password?",
                                    color = Color(0xFFFF4B5C),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable {
                                            resetEmailInput = email.trim()
                                            resetStatusMessage = null
                                            resetSuccess = false
                                            showForgotPasswordDialog = true
                                        }
                                        .padding(vertical = 2.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = isSignUp,
                            enter = expandVertically(animationSpec = tween(280, easing = FastOutSlowInEasing)) + fadeIn(),
                            exit = shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeOut()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                CompactAuthInputField(
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it; errorMessage = null },
                                    placeholder = "Confirm Password",
                                    leadingIcon = Icons.Default.Lock,
                                    keyboardType = KeyboardType.Password,
                                    isPassword = !passwordVisible,
                                    imeAction = ImeAction.Done,
                                    onImeAction = { focusManager.clearFocus() }
                                )

                                if (!showReferralInput) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { showReferralInput = true }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AddCircleOutline,
                                            contentDescription = null,
                                            tint = CrimsonNeon,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Have a referral code? (Optional)",
                                            color = CrimsonNeon,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                } else {
                                    CompactAuthInputField(
                                        value = referralCode,
                                        onValueChange = { referralCode = it },
                                        placeholder = "Referral / Squad Code",
                                        leadingIcon = Icons.Default.ConfirmationNumber,
                                        keyboardType = KeyboardType.Text,
                                        imeAction = ImeAction.Done,
                                        onImeAction = { focusManager.clearFocus() }
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = errorMessage != null,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            errorMessage?.let { msg ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF33090F))
                                        .border(1.dp, CrimsonNeon.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = CrimsonNeon,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = msg,
                                        color = Color(0xFFFF8FA3),
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Button(
                            onClick = {
                                if (email.isBlank()) {
                                    errorMessage = "Please enter your email address."
                                    return@Button
                                }
                                if (!email.contains("@") || !email.contains(".")) {
                                    errorMessage = "Please enter a valid email address."
                                    return@Button
                                }
                                if (password.isBlank()) {
                                    errorMessage = "Please enter your password."
                                    return@Button
                                }
                                if (password.length < 6) {
                                    errorMessage = "Password must be at least 6 characters long."
                                    return@Button
                                }
                                if (isSignUp && confirmPassword != password) {
                                    errorMessage = "Passwords do not match."
                                    return@Button
                                }

                                errorMessage = null
                                isLoading = true
                                focusManager.clearFocus()

                                if (isSignUp) {
                                    // Direct sign-up: no email OTP gate.
                                    onSignUpDirect(email.trim(), password.trim(), referralCode.trim()) { success, msg ->
                                        isLoading = false
                                        if (!success) {
                                            errorMessage = msg ?: "Could not create account. Please try again."
                                        }
                                    }
                                } else {
                                    onSignIn(email.trim(), password.trim()) { success, errorMsg ->
                                        isLoading = false
                                        if (!success) {
                                            errorMessage = errorMsg ?: "Sign In failed. Please check your credentials."
                                        }
                                    }
                                }
                            },
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                CrimsonNeon,
                                                CrimsonDeep
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (isSignUp) "CREATE FREE ACCOUNT" else "ENTER ARENA",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowForward,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Divider & Google Sign-In
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFF261218))
                            Text(
                                text = "  OR  ",
                                color = Color(0xFF9CA3AF),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFF261218))
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, Color(0xFF374151), RoundedCornerShape(8.dp))
                                .clickable(enabled = !isLoading) {
                                    errorMessage = null
                                    isLoading = true
                                    onGoogleSignIn { success, msg, isNewUser ->
                                        isLoading = false
                                        if (!success) {
                                            errorMessage = msg
                                        } else if (isNewUser) {
                                            showSetPasswordDialog = true
                                        }
                                    }
                                },
                            color = Color(0xFF161822)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.ic_google_logo),
                                    contentDescription = "Google",
                                    tint = Color.Unspecified,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Continue with Google",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                    Text(
                        text = "🔒 Zero Anti-Cheat Tolerance • Instant Room ID Distribution",
                        color = TextMuted,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        letterSpacing = 0.2.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Forgot Password Dialog
        if (showForgotPasswordDialog) {
            Dialog(onDismissRequest = { if (!isResetLoading) showForgotPasswordDialog = false }) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0F060A),
                    border = BorderStroke(1.dp, Color(0xFFFF253A).copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "RESET ACCOUNT PASSWORD",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { showForgotPasswordDialog = false },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF9CA3AF), modifier = Modifier.size(16.dp))
                            }
                        }

                        Text(
                            text = "Enter your registered email address to receive a password reset link:",
                            color = Color(0xFFD1D5DB),
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )

                        OutlinedTextField(
                            value = resetEmailInput,
                            onValueChange = { resetEmailInput = it; resetStatusMessage = null },
                            placeholder = { Text("e.g. player@gmail.com", color = Color(0xFF6B7280), fontSize = 12.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFFFF253A),
                                unfocusedBorderColor = Color(0xFF374151)
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(6.dp)
                        )

                        if (resetStatusMessage != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (resetSuccess) Color(0xFF06281E) else Color(0xFF2E090F),
                                border = BorderStroke(0.8.dp, if (resetSuccess) Color(0xFF34D399) else Color(0xFFEF4444)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = resetStatusMessage ?: "",
                                    color = if (resetSuccess) Color(0xFFA7F3D0) else Color(0xFFFF8595),
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (resetEmailInput.isBlank()) {
                                    resetStatusMessage = "Please enter your email address."
                                    resetSuccess = false
                                    return@Button
                                }
                                isResetLoading = true
                                resetStatusMessage = null
                                onForgotPassword(resetEmailInput.trim()) { success, msg ->
                                    isResetLoading = false
                                    resetSuccess = success
                                    resetStatusMessage = msg
                                }
                            },
                            enabled = !isResetLoading,
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A))
                        ) {
                            if (isResetLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                            } else {
                                Text("Send Reset Link", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Set Password for Google User Dialog
        if (showSetPasswordDialog) {
            var newPassword by remember { mutableStateOf("") }
            var confirmNewPassword by remember { mutableStateOf("") }
            var setPassError by remember { mutableStateOf<String?>(null) }
            var isSetPassLoading by remember { mutableStateOf(false) }

            Dialog(onDismissRequest = { showSetPasswordDialog = false }) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0F060A),
                    border = BorderStroke(1.dp, Color(0xFFFF253A).copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "SET ACCOUNT PASSWORD",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Configure a password for your new Arena X account so you can also log in directly using your email and password:",
                            color = Color(0xFFD1D5DB),
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = { newPassword = it; setPassError = null },
                            placeholder = { Text("New Password (min 6 chars)", color = Color(0xFF6B7280), fontSize = 11.5.sp) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFFFF253A),
                                unfocusedBorderColor = Color(0xFF374151)
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(6.dp)
                        )
                        OutlinedTextField(
                            value = confirmNewPassword,
                            onValueChange = { confirmNewPassword = it; setPassError = null },
                            placeholder = { Text("Confirm New Password", color = Color(0xFF6B7280), fontSize = 11.5.sp) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFFFF253A),
                                unfocusedBorderColor = Color(0xFF374151)
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(6.dp)
                        )

                        if (setPassError != null) {
                            Text(text = setPassError ?: "", color = Color(0xFFFF8595), fontSize = 11.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                onClick = { showSetPasswordDialog = false },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Skip for Now", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    if (newPassword.length < 6) {
                                        setPassError = "Password must be at least 6 characters."
                                        return@Button
                                    }
                                    if (newPassword != confirmNewPassword) {
                                        setPassError = "Passwords do not match."
                                        return@Button
                                    }
                                    isSetPassLoading = true
                                    onSetPasswordForGoogleUser(newPassword) { success, msg ->
                                        isSetPassLoading = false
                                        if (success) {
                                            showSetPasswordDialog = false
                                        } else {
                                            setPassError = msg
                                        }
                                    }
                                },
                                enabled = !isSetPassLoading,
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A)),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                if (isSetPassLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                } else {
                                    Text("Set Password", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun ArenaXEsportsLogo() {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowAlpha"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(80.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                CrimsonNeon.copy(alpha = glowAlpha * 0.45f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Image(
                painter = painterResource(id = R.drawable.app_logo),
                contentDescription = "Arena X Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(70.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "ARENA",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp,
                fontFamily = FontFamily.SansSerif
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "X",
                color = CrimsonNeon,
                fontSize = 27.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                fontFamily = FontFamily.SansSerif
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF1C0B12))
                .border(0.75.dp, CrimsonNeon.copy(alpha = 0.35f), RoundedCornerShape(3.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(CrimsonNeon)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "MAX BATTLE ROYALE PLATFORM",
                color = Color(0xFFFFB4C0),
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp
            )
        }
    }
}

// Compact Tab Selector (Sign In vs Register Pill Switcher)

@Composable
private fun CompactAuthTabSelector(
    isSignUp: Boolean,
    onTabSelect: (Boolean) -> Unit
) {
    val transition = updateTransition(targetState = isSignUp, label = "tabTransition")
    val indicatorOffset by transition.animateFloat(
        transitionSpec = { spring(stiffness = Spring.StiffnessMediumLow) },
        label = "indicatorOffset"
    ) { signUp -> if (signUp) 1f else 0f }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0C0E14))
            .border(1.dp, Color(0xFF222736), RoundedCornerShape(8.dp))
            .padding(2.dp)
    ) {
        val tabWidth = maxWidth / 2

        Box(
            modifier = Modifier
                .offset(x = tabWidth * indicatorOffset)
                .width(tabWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            CrimsonNeon,
                            CrimsonDeep
                        )
                    )
                )
        )

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onTabSelect(false) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "SIGN IN",
                    color = if (!isSignUp) Color.White else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onTabSelect(true) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "REGISTER",
                    color = if (isSignUp) Color.White else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
            }
        }
    }
}

@Composable
private fun CompactAuthInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: () -> Unit = {},
    trailingContent: @Composable (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(
                text = placeholder,
                color = TextMuted,
                fontSize = 12.sp
            )
        },
        leadingIcon = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (value.isNotEmpty() || isFocused) CrimsonNeon else TextMuted,
                modifier = Modifier.size(15.dp)
            )
        },
        trailingIcon = trailingContent,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() }
        ),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp),
        shape = RoundedCornerShape(8.dp),
        textStyle = androidx.compose.ui.text.TextStyle(
            fontSize = 12.5.sp,
            color = Color.White,
            fontWeight = FontWeight.Medium
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CrimsonNeon,
            unfocusedBorderColor = Color(0xFF262C3D),
            focusedContainerColor = Color(0xFF0F121A),
            unfocusedContainerColor = Color(0xFF0C0E14),
            cursorColor = CrimsonNeon,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White
        )
    )
}

@Composable
private fun GamingAtmosphereBackground() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF5A0815),
                    Color(0xFF33050C),
                    Color(0xFF140205),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, -h * 0.05f),
                radius = w * 0.95f
            )
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF40060E),
                    Color.Transparent
                ),
                center = Offset(w * 0.9f, h * 0.95f),
                radius = w * 0.8f
            )
        )

        val step = 42.dp.toPx()
        val gridColor = Color(0xFFFF2A44).copy(alpha = 0.04f)
        if (step > 0f && w > 0f && h > 0f) {
            var x = -h
            while (x < w + h) {
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x + h, h),
                    strokeWidth = 1.dp.toPx()
                )
                x += step
            }
        }

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0x99000000),
                    Color.Transparent,
                    Color(0xCC000000)
                )
            )
        )
    }
}
