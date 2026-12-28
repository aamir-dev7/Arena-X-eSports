package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.model.UserProfile
import com.example.ui.components.*
import com.example.ui.theme.*

private enum class AccountTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview & Stats", Icons.Default.Dashboard),
    PAYOUTS("Payout & Security", Icons.Default.Security),
    HISTORY("Match History", Icons.Default.History)
}

@Composable
fun ProfileView(
    user: UserProfile?,
    supportHandle: String = "@ArenaXSupport",
    onUpdateProfile: (ign: String, ffUid: String) -> Unit = { _, _ -> },
    onUpdateAvatar: suspend (String) -> Pair<Boolean, String> = { Pair(true, "") },
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(AccountTab.OVERVIEW) }
    var showLogoutWarning by remember { mutableStateOf(false) }
    var selectedCropUri by remember { mutableStateOf<Uri?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedCropUri = uri
        }
    }

    // Saved UPI State
    val prefs = remember { context.getSharedPreferences("arena_x_payout_prefs", Context.MODE_PRIVATE) }
    var savedUpiId by remember { mutableStateOf(prefs.getString("saved_upi", "") ?: "") }
    var showUpiEditDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        // Player Identity Header Card (Circular Avatar & Arena UID Only)
        PlayerIdentityCard(
            user = user,
            onAvatarClick = { imagePickerLauncher.launch("image/*") },
            onCopy = { label, text ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }
        )

        // Real Lifetime Career Metrics Card
        RealCareerMetricsCard(user = user)

        // Tab Navigation
        AccountTabsHeader(
            selectedTab = selectedTab,
            onTabSelect = { selectedTab = it }
        )

        when (selectedTab) {
            AccountTab.OVERVIEW -> {
                AccountOverviewSection(user = user)
            }
            AccountTab.PAYOUTS -> {
                AccountPayoutSecuritySection(
                    user = user,
                    savedUpi = savedUpiId,
                    onManageUpi = { showUpiEditDialog = true },
                    onContactSupport = {
                        val message = "Hello Arena X Support! My UID is: ${user?.arenaUid ?: "Player"}"
                        val clean = supportHandle.trim()
                        val digits = clean.filter { it.isDigit() }
                        val intent = when {
                            digits.length >= 10 -> {
                                val phone = if (digits.length == 10) "91$digits" else digits
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$phone?text=${Uri.encode(message)}"))
                            }
                            clean.startsWith("http://") || clean.startsWith("https://") -> {
                                Intent(Intent.ACTION_VIEW, Uri.parse(clean))
                            }
                            clean.startsWith("@") || clean.startsWith("t.me/") -> {
                                val handle = clean.removePrefix("@").removePrefix("t.me/")
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$handle"))
                            }
                            clean.contains("@") && clean.contains(".") -> {
                                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$clean?subject=${Uri.encode("Arena X Support Request")}&body=${Uri.encode(message)}"))
                            }
                            else -> null
                        }
                        try {
                            if (intent != null) {
                                context.startActivity(intent)
                            } else {
                                Toast.makeText(context, "Support: $clean", Toast.LENGTH_LONG).show()
                            }
                        } catch (_: Exception) {
                            Toast.makeText(context, "Support: $clean", Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }
            AccountTab.HISTORY -> {
                AccountMatchHistorySection()
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Log Out Button
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .border(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                .clickableWithBounce(scaleDown = 0.95f) { showLogoutWarning = true },
            color = Color(0xFF1E0A0E)
        ) {
            Row(
                modifier = Modifier.padding(vertical = 11.dp, horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = "Log Out",
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Log Out Account",
                    color = Color(0xFFEF4444),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
    }

    // Avatar Cropper Dialog
    if (selectedCropUri != null) {
        CircularImageCropperDialog(
            imageUri = selectedCropUri!!,
            onDismiss = { selectedCropUri = null },
            onConfirmAvatar = { base64 ->
                onUpdateAvatar(base64)
            }
        )
    }

    // Saved UPI Edit Dialog
    if (showUpiEditDialog) {
        EditUpiDialog(
            currentUpi = savedUpiId,
            onDismiss = { showUpiEditDialog = false },
            onSave = { newUpi ->
                savedUpiId = newUpi.trim()
                prefs.edit().putString("saved_upi", savedUpiId).apply()
                Toast.makeText(context, "UPI saved", Toast.LENGTH_SHORT).show()
                showUpiEditDialog = false
            }
        )
    }

    // Logout Confirmation Dialog
    if (showLogoutWarning) {
        AlertDialog(
            onDismissRequest = { showLogoutWarning = false },
            shape = RoundedCornerShape(6.dp),
            containerColor = Color(0xFF14080C),
            title = {
                Text(
                    text = "Confirm Log Out",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to log out of your Arena X account?",
                    color = Color(0xFFD1D5DB),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutWarning = false
                        onLogout()
                    },
                    shape = RoundedCornerShape(5.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Text("Log Out", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutWarning = false }) {
                    Text("Cancel", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    user: UserProfile?,
    supportHandle: String = "@ArenaXSupport",
    onUpdateProfile: (ign: String, ffUid: String) -> Unit = { _, _ -> },
    onUpdateAvatar: suspend (String) -> Pair<Boolean, String> = { Pair(true, "") },
    onLogout: () -> Unit,
    onBackClick: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Account & Settings",
                        color = Color.White,
                        fontSize = 16.5.sp,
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianCanvas)
            )
        },
        containerColor = ObsidianCanvas
    ) { padding ->
        ProfileView(
            user = user,
            supportHandle = supportHandle,
            onUpdateProfile = onUpdateProfile,
            onUpdateAvatar = onUpdateAvatar,
            onLogout = onLogout,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        )
    }
}

@Composable
private fun PlayerIdentityCard(
    user: UserProfile?,
    onAvatarClick: () -> Unit,
    onCopy: (label: String, text: String) -> Unit
) {
    val arenaUidVal = user?.arenaUid?.ifBlank { "AX${(user.uid.hashCode().toUInt() % 900000u + 100000u)}" } ?: "UNASSIGNED"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(0.9.dp, Color(0xFFFF253A).copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
        color = Color(0xFF0F060A)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Circular Avatar with Guest Silhouette or Custom Uploaded Photo
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E0A10))
                        .border(1.8.dp, Color(0xFFFF253A), CircleShape)
                        .clickable(onClick = onAvatarClick),
                    contentAlignment = Alignment.Center
                ) {
                    AvatarImage(
                        photoUrl = user?.photoUrl,
                        contentDescription = "Profile Avatar",
                        modifier = Modifier.fillMaxSize(),
                        placeholderSize = 36.dp
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF1E0C14),
                            border = BorderStroke(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.8f)),
                            modifier = Modifier.clickable { onCopy("Arena UID", arenaUidVal) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "ARENA ID: $arenaUidVal",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                )
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy Arena UID",
                                    tint = Color(0xFFFF253A),
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF2B0E14),
                            border = BorderStroke(0.8.dp, Color(0xFFFF253A)),
                            modifier = Modifier.clickable { onAvatarClick() }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit Profile Photo",
                                    tint = Color(0xFFFF4B5C),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Edit",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (user?.isVerified == true) {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = Color(0xFF064E3B),
                            border = BorderStroke(0.7.dp, Color(0xFF34D399).copy(alpha = 0.8f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Verified",
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(10.dp)
                                )
                                Text(
                                    text = "VERIFIED PLAYER",
                                    color = Color(0xFF34D399),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = Color(0xFF1E2330),
                            border = BorderStroke(0.7.dp, Color(0xFF3B445C))
                        ) {
                            Text(
                                text = "GUEST PLAYER",
                                color = TextSecondary,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RealCareerMetricsCard(user: UserProfile?) {
    val matches = user?.matchesPlayed ?: 0
    val booyahs = user?.booyahCount ?: 0
    val kills = user?.totalKills ?: 0
    val winRateStr = if (matches > 0) String.format("%.1f%%", (booyahs.toDouble() / matches.toDouble()) * 100.0) else "0.0%"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
        color = Color(0xFF0F060A)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricStatCol(
                icon = Icons.Default.SportsEsports,
                iconTint = Color(0xFF60A5FA),
                label = "Matches",
                value = "$matches",
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(color = Color(0xFFFF253A).copy(alpha = 0.2f), modifier = Modifier.height(24.dp).width(1.dp))
            MetricStatCol(
                icon = Icons.Default.MilitaryTech,
                iconTint = Color(0xFFF59E0B),
                label = "Booyahs",
                value = "$booyahs",
                valueColor = Color(0xFFFBBF24),
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(color = Color(0xFFFF253A).copy(alpha = 0.2f), modifier = Modifier.height(24.dp).width(1.dp))
            MetricStatCol(
                icon = Icons.Default.Whatshot,
                iconTint = Color(0xFFFF4B5C),
                label = "Kills",
                value = "$kills",
                valueColor = Color(0xFFFF253A),
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(color = Color(0xFFFF253A).copy(alpha = 0.2f), modifier = Modifier.height(24.dp).width(1.dp))
            MetricStatCol(
                icon = Icons.Default.TrendingUp,
                iconTint = Color(0xFF34D399),
                label = "Win Rate",
                value = winRateStr,
                valueColor = Color(0xFF34D399),
                modifier = Modifier.weight(1.1f)
            )
        }
    }
}

@Composable
private fun MetricStatCol(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    valueColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(text = label, color = Color(0xFF9CA3AF), fontSize = 8.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun AccountTabsHeader(
    selectedTab: AccountTab,
    onTabSelect: (AccountTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF0F060A))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AccountTab.values().forEach { tab ->
            val isSelected = selectedTab == tab
            val tabBg by animateColorAsState(
                targetValue = if (isSelected) Color(0xFFFF253A) else Color.Transparent,
                label = "tabBg"
            )
            val tabTextColor by animateColorAsState(
                targetValue = if (isSelected) Color.White else Color(0xFF9CA3AF),
                label = "tabText"
            )

            Surface(
                shape = RoundedCornerShape(4.dp),
                color = tabBg,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onTabSelect(tab) }
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = tabTextColor,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = tab.label,
                        color = tabTextColor,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountOverviewSection(user: UserProfile?) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .border(0.8.dp, Color(0xFF261015), RoundedCornerShape(6.dp)),
            color = Color(0xFF0F060A)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ACCOUNT SUMMARY",
                    color = Color(0xFFFF253A),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )

                OverviewInfoRow(label = "Registered Email", value = user?.email ?: "Not Available")
                OverviewInfoRow(label = "Primary Role", value = user?.role ?: "PLAYER")
                OverviewInfoRow(label = "Fair Play Trust Score", value = "100% (Clean)")
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .border(0.8.dp, Color(0xFF261015), RoundedCornerShape(6.dp)),
            color = Color(0xFF0F060A)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "TOURNAMENT RULES & FAIR PLAY",
                    color = Color(0xFFFF253A),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )

                RuleBulletRow(text = "Emulators (PC) are strictly banned in mobile tournament rooms.")
                RuleBulletRow(text = "Room ID and Password are released 15 minutes before match start.")
                RuleBulletRow(text = "Hackers are strictly banned. No prizes will be awarded, and accounts will be permanently terminated.")
            }
        }
    }
}

@Composable
private fun AccountPayoutSecuritySection(
    user: UserProfile?,
    savedUpi: String,
    onManageUpi: () -> Unit,
    onContactSupport: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .border(0.8.dp, Color(0xFF261015), RoundedCornerShape(6.dp)),
            color = Color(0xFF0F060A)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SAVED PAYOUT METHOD",
                        color = Color(0xFFFF253A),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    TextButton(onClick = onManageUpi, contentPadding = PaddingValues(0.dp)) {
                        Text(if (savedUpi.isNotBlank()) "Change" else "Link UPI", color = Color(0xFFFF253A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (savedUpi.isNotBlank()) savedUpi else "No UPI Linked Yet",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (savedUpi.isNotBlank()) "Primary account for 1-click cashouts" else "Save your UPI (GPay/PhonePe) for instant withdrawals",
                            color = Color(0xFF9CA3AF),
                            fontSize = 9.5.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.AccountBalanceWallet,
                        contentDescription = null,
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .border(0.8.dp, Color(0xFF261015), RoundedCornerShape(6.dp)),
            color = Color(0xFF0F060A)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "DEVICE & SESSION PROTECTION",
                    color = Color(0xFFFF253A),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Account Status", color = Color(0xFF9CA3AF), fontSize = 11.sp, fontWeight = FontWeight.Normal)
                    if (user?.isVerified == true) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(text = "Verified Player", color = Color(0xFF34D399), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text(text = "Active Player", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .border(0.8.dp, Color(0xFF059669).copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .clickable(onClick = onContactSupport),
            color = Color(0xFF06281E)
        ) {
            Row(
                modifier = Modifier.padding(vertical = 11.dp, horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(imageVector = Icons.Default.HeadsetMic, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(text = "Official WhatsApp Player Support", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(text = "Fast help with deposits, withdrawals & room credentials", color = Color(0xFFA7F3D0), fontSize = 9.sp)
                    }
                }
                Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun AccountMatchHistorySection() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(0.8.dp, Color(0xFF261015), RoundedCornerShape(8.dp)),
        color = Color(0xFF0E0508)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = Color(0xFF4B5563),
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = "Official Match Ledger",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Your match placements, confirmed kills, and prize payouts from official tournaments will appear here in real time.",
                color = Color(0xFF9CA3AF),
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun OverviewInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Color(0xFF9CA3AF), fontSize = 11.sp, fontWeight = FontWeight.Normal)
        Text(text = value, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RuleBulletRow(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(text = "•", color = Color(0xFFFF253A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(text = text, color = Color(0xFFD1D5DB), fontSize = 10.5.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun EditUpiDialog(
    currentUpi: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var upiInput by remember { mutableStateOf(currentUpi) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = Color(0xFF0F060A),
            border = BorderStroke(1.dp, Color(0xFFFF253A).copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LINK PAYOUT UPI ID",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color(0xFF9CA3AF),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Text(
                    text = "Enter your Google Pay, PhonePe, or Paytm UPI ID (e.g. yourname@okhdfcbank or yourname@paytm) for fast withdrawals:",
                    color = Color(0xFFD1D5DB),
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )

                OutlinedTextField(
                    value = upiInput,
                    onValueChange = { upiInput = it.trim() },
                    label = { Text("UPI ID", fontSize = 11.5.sp) },
                    placeholder = { Text("e.g. mobile@upi", color = Color(0xFF6B7280)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFF253A),
                        unfocusedBorderColor = Color(0xFF374151)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(5.dp)
                )

                Button(
                    onClick = {
                        if (upiInput.contains("@") && upiInput.length >= 5) {
                            onSave(upiInput)
                        }
                    },
                    enabled = upiInput.contains("@") && upiInput.length >= 5,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(5.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A))
                ) {
                    Text("Save UPI ID", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
