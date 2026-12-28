package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FFFormat
import com.example.data.model.Registration
import com.example.data.model.Tournament
import com.example.data.model.UserProfile
import com.example.ui.components.EsportsCyberLoader
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Screen for entering player in-game credentials and joining a match
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinRegistrationScreen(
    tournament: Tournament,
    user: UserProfile?,
    onConfirmRegistration: suspend (ign: String, ffUid: String, teamName: String?, saveFfUid: Boolean) -> Result<Registration>,
    onRegistrationSuccess: () -> Unit,
    onBackClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var ign by remember { mutableStateOf(user?.ign ?: "") }
    var ffUid by remember { mutableStateOf(user?.ffUid ?: "") }
    var saveFfUid by remember { mutableStateOf(true) }
    var teamName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successRegistration by remember { mutableStateOf<Registration?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var verifyStepText by remember { mutableStateOf("Verifying UID...") }

    val isTeamFormat = tournament.format == FFFormat.DUO || tournament.format == FFFormat.SQUAD ||
            tournament.format == FFFormat.CS_BO1 || tournament.format == FFFormat.CS_BO3

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (successRegistration != null) "Registration Confirmed" else "Join Tournament",
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    if (successRegistration == null) {
                        IconButton(onClick = onBackClick) {
                            Icon(
                                imageVector = Icons.Default.ArrowBack,
                                contentDescription = "Back",
                                tint = TextPrimary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CanvasBackground)
            )
        },
        containerColor = CanvasBackground
    ) { padding ->
        if (successRegistration != null) {
            val reg = successRegistration!!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(AppCornerRadius),
                    color = StatusVerified.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, StatusVerified),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Success",
                            tint = StatusVerified,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Slot Confirmed!",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "You are successfully booked for this tournament.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppCornerRadius))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(AppCornerRadius)),
                    color = CardSurface
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Tournament", color = TextSecondary, fontSize = 12.sp)
                            Text(text = tournament.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Assigned Slot", color = TextSecondary, fontSize = 12.sp)
                            Text(text = "Slot #${reg.slotNumber}", color = AmberFlame, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Free Fire IGN", color = TextSecondary, fontSize = 12.sp)
                            Text(text = reg.ign, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "FF UID", color = TextSecondary, fontSize = 12.sp)
                            Text(text = reg.ffUid, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (reg.teamName != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = "Team", color = TextSecondary, fontSize = 12.sp)
                                Text(text = reg.teamName, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                com.example.ui.components.GamingActionButton(
                    text = "CONTINUE TO TOURNAMENT",
                    containerColor = AmberFlame,
                    contentColor = Color.Black,
                    onClick = onRegistrationSuccess,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppCornerRadius))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(AppCornerRadius)),
                    color = CardSurface
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = tournament.title,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${tournament.mode.title} • ${tournament.format.label} • ${tournament.mapName}",
                            color = AmberFlame,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppCornerRadius))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(AppCornerRadius)),
                    color = CardSurface
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "FREE FIRE GAME IDENTITY",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )

                        Text(
                            text = "Ensure your Free Fire UID and In-Game Name are 100% exact. The admin observer will verify your identity before starting the match.",
                            color = TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )

                        OutlinedTextField(
                            value = ign,
                            onValueChange = {
                                ign = it
                                errorMessage = null
                            },
                            label = { Text("Free Fire In-Game Name (IGN)", fontSize = 12.sp) },
                            placeholder = { Text("Enter your game name", color = TextMuted, fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(AppCornerRadius),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberFlame,
                                unfocusedBorderColor = BorderSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        OutlinedTextField(
                            value = ffUid,
                            onValueChange = {
                                ffUid = it
                                errorMessage = null
                            },
                            label = { Text("Free Fire UID (Numeric)", fontSize = 12.sp) },
                            placeholder = { Text("e.g. 294819401", color = TextMuted, fontSize = 12.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(AppCornerRadius),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberFlame,
                                unfocusedBorderColor = BorderSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        Surface(
                            shape = RoundedCornerShape(AppCornerRadius),
                            color = CardSurface,
                            border = BorderStroke(0.8.dp, if (saveFfUid) AmberFlame.copy(alpha = 0.6f) else BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = saveFfUid,
                                    onCheckedChange = { saveFfUid = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = AmberFlame,
                                        checkmarkColor = Color.Black,
                                        uncheckedColor = TextMuted
                                    ),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Reminder: Auto-fill UID for future matches",
                                    color = if (saveFfUid) TextPrimary else TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        if (isTeamFormat) {
                            OutlinedTextField(
                                value = teamName,
                                onValueChange = {
                                    teamName = it
                                    errorMessage = null
                                },
                                label = { Text("Team / Squad Name", fontSize = 12.sp) },
                                placeholder = { Text("e.g. ALPHA SQUAD", color = TextMuted, fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(AppCornerRadius),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AmberFlame,
                                    unfocusedBorderColor = BorderSubtle,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )
                        }
                    }
                }

                if (errorMessage != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AppCornerRadius))
                            .border(1.dp, StatusLive, RoundedCornerShape(AppCornerRadius)),
                        color = StatusLive.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = errorMessage!!,
                            color = StatusLive,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (isVerifying) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(0xFF14070A),
                        shape = RoundedCornerShape(AppCornerRadius),
                        border = BorderStroke(1.dp, Color(0xFFFF253A).copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            EsportsCyberLoader(
                                title = "LOCKING TOURNAMENT SLOT",
                                subtitle = verifyStepText
                            )
                        }
                    }
                } else {
                    com.example.ui.components.GamingActionButton(
                        text = "CONFIRM REGISTRATION",
                        containerColor = AmberFlame,
                        contentColor = Color.Black,
                        onClick = {
                            if (ign.isBlank()) {
                                errorMessage = "Please enter your Free Fire In-Game Name"
                                return@GamingActionButton
                            }
                            if (ffUid.isBlank() || !ffUid.all { it.isDigit() }) {
                                errorMessage = "Free Fire UID must contain numbers only."
                                return@GamingActionButton
                            }
                            if (ffUid.length < 7) {
                                errorMessage = "Free Fire UID must be at least 7 digits."
                                return@GamingActionButton
                            }
                            if (isTeamFormat && teamName.isBlank()) {
                                errorMessage = "Enter team name"
                                return@GamingActionButton
                            }

                            isVerifying = true
                            verifyStepText = "Securing slot..."
                            scope.launch {
                                val result = onConfirmRegistration(
                                    ign,
                                    ffUid,
                                    if (isTeamFormat) teamName else null,
                                    saveFfUid
                                )
                                isVerifying = false
                                result.onSuccess { reg ->
                                    successRegistration = reg
                                }.onFailure { err ->
                                    errorMessage = err.message ?: "Registration failed"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
