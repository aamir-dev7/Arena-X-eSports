package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.FFFormat
import com.example.data.model.FFMode
import com.example.data.model.Tournament
import com.example.data.model.UserProfile
import com.example.ui.components.*
import com.example.ui.theme.CanvasBackground
import com.example.ui.theme.ObsidianSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import com.example.data.model.TournamentStatus

// Screen displaying tournaments for a selected game mode
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModeTournamentsScreen(
    mode: FFMode,
    tournaments: List<Tournament>,
    registeredTournamentIds: Set<String>,
    usableBalance: Double = 0.0,
    user: UserProfile? = null,
    isSyncing: Boolean = false,
    onTournamentClick: (String) -> Unit,
    onDepositClick: () -> Unit = {},
    onRegisterTournament: suspend (tournamentId: String, ign: String, ffUid: String, teamName: String?, teammates: List<Pair<String, String>>, saveFfUid: Boolean) -> String?,
    onBackClick: () -> Unit
) {
    var selectedCategory by remember(mode) { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterChip by remember { mutableStateOf("ALL") }
    var isLobbyLoading by remember(mode) { mutableStateOf(true) }

    LaunchedEffect(mode) {
        delay(450)
        isLobbyLoading = false
    }

    val scope = rememberCoroutineScope()

    var showRulesDialog by remember { mutableStateOf(false) }
    var tournamentToJoin by remember { mutableStateOf<Tournament?>(null) }

    val modeTournaments = remember(tournaments, mode, selectedCategory, searchQuery, selectedFilterChip, registeredTournamentIds) {
        val filteredByMode = tournaments.filter { t ->
            t.mode == mode &&
                (t.id in registeredTournamentIds || (
                    t.status != TournamentStatus.SUSPENDED &&
                    t.status != TournamentStatus.CANCELLED &&
                    t.status != TournamentStatus.COMPLETED &&
                    t.status != TournamentStatus.VERIFYING
                ))
        }
        val categoryFiltered = when (selectedCategory) {
            "ALL" -> filteredByMode
            "SOLO" -> filteredByMode.filter { it.format == FFFormat.SOLO }
            "DUO", "DUO_VS_DUO" -> filteredByMode.filter { it.format == FFFormat.DUO || it.format == FFFormat.DUO_VS_DUO }
            "SQUAD", "FOUR_VS_FOUR" -> filteredByMode.filter { it.format == FFFormat.SQUAD || it.format == FFFormat.FOUR_VS_FOUR }
            "SIX_VS_SIX" -> filteredByMode.filter { it.format == FFFormat.SIX_VS_SIX }
            else -> filteredByMode
        }

        val searchFiltered = if (searchQuery.isBlank()) categoryFiltered else {
            categoryFiltered.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                it.mapName.contains(searchQuery, ignoreCase = true)
            }
        }

        when (selectedFilterChip) {
            "FREE" -> searchFiltered.filter { it.entryFeeDouble == 0.0 }
            "UNDER_30" -> searchFiltered.filter { it.entryFeeDouble in 1.0..30.0 }
            "HIGH_STAKES" -> searchFiltered.filter { it.entryFeeDouble > 30.0 }
            "OPEN_SLOTS" -> searchFiltered.filter { it.slotsFilled < it.slotsTotal }
            else -> searchFiltered
        }
    }

    val heroImageRes = when (mode) {
        FFMode.BATTLE_ROYALE -> R.drawable.card_battle_royale
        FFMode.CLASH_SQUAD -> R.drawable.card_clash_squad
        FFMode.SOLO_VS_SOLO -> R.drawable.card_solo_vs_solo
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = mode.title.uppercase(),
                            color = Color(0xFFF3F4F6),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF26080D),
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(0xFFFF253A))
                        ) {
                            Text(
                                text = "ARENA",
                                color = Color(0xFFFF4B5C),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CanvasBackground)
            )
        },
        containerColor = CanvasBackground
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(if (mode == FFMode.SOLO_VS_SOLO) 1915f / 821f else 1672f / 941f),
                            color = ObsidianSurface
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Image(
                                    painter = painterResource(id = heroImageRes),
                                    contentDescription = mode.title,
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color(0x33000000),
                                                    Color(0xCC06070B),
                                                    Color(0xFA06070B)
                                                ),
                                                startY = 50f
                                            )
                                        )
                                )

                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = mode.title,
                                            color = Color(0xFFF3F4F6),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.5.sp
                                        )
                                        Text(
                                            text = "Official Free Fire MAX Matches",
                                            color = Color(0xFFD1D5DB),
                                            fontSize = 11.sp
                                        )
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color(0xFF26080D),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF253A))
                                    ) {
                                        Text(
                                            text = "${modeTournaments.size} Matches Active",
                                            color = Color(0xFFFF8A98),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.4f), RoundedCornerShape(4.dp)),
                            color = Color(0xFF14070A)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Gavel,
                                        contentDescription = "Rules",
                                        tint = Color(0xFFFF253A),
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = "How to play rules & fairplay guide",
                                        color = Color(0xFFE5E7EB),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFF28080E),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF253A)),
                                    modifier = Modifier.clickable { showRulesDialog = true }
                                ) {
                                    Text(
                                        text = "Details",
                                        color = Color(0xFFFFE4E6),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (mode == FFMode.BATTLE_ROYALE || mode == FFMode.CLASH_SQUAD) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CategoryTabItem(
                                    title = "All",
                                    icon = Icons.Default.Apps,
                                    isSelected = selectedCategory == "ALL",
                                    onClick = { selectedCategory = "ALL" },
                                    modifier = Modifier.weight(0.85f)
                                )
                                CategoryTabItem(
                                    title = "Solo",
                                    icon = Icons.Default.Person,
                                    isSelected = selectedCategory == "SOLO",
                                    onClick = { selectedCategory = "SOLO" },
                                    modifier = Modifier.weight(1f)
                                )
                                CategoryTabItem(
                                    title = "Duo",
                                    icon = Icons.Default.Group,
                                    isSelected = selectedCategory == "DUO",
                                    onClick = { selectedCategory = "DUO" },
                                    modifier = Modifier.weight(1f)
                                )
                                CategoryTabItem(
                                    title = "4v4",
                                    icon = Icons.Default.Groups,
                                    isSelected = selectedCategory == "SQUAD",
                                    onClick = { selectedCategory = "SQUAD" },
                                    modifier = Modifier.weight(1f)
                                )
                                CategoryTabItem(
                                    title = "6v6",
                                    icon = Icons.Default.Diversity3,
                                    isSelected = selectedCategory == "SIX_VS_SIX",
                                    onClick = { selectedCategory = "SIX_VS_SIX" },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search matches, maps (e.g. Bermuda, Rush)...", fontSize = 12.sp, color = Color(0xFF6B7280)) },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = "Search", tint = Color(0xFFFF253A), modifier = Modifier.size(18.dp))
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF9CA3AF), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(6.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color(0xFFFF253A),
                                    unfocusedBorderColor = Color(0xFF262C3A),
                                    focusedContainerColor = Color(0xFF10131C),
                                    unfocusedContainerColor = Color(0xFF10131C),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val filterChips = listOf(
                                    "ALL" to "All Matches",
                                    "FREE" to "Free Entry",
                                    "UNDER_30" to "Under ₹30",
                                    "HIGH_STAKES" to "High Stakes",
                                    "OPEN_SLOTS" to "Open Slots"
                                )
                                filterChips.forEach { (chipKey, chipLabel) ->
                                    val isSelected = selectedFilterChip == chipKey
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (isSelected) Color(0xFF2B0A11) else Color(0xFF141722),
                                        border = BorderStroke(
                                            0.8.dp,
                                            if (isSelected) Color(0xFFFF253A) else Color(0xFF262C3A)
                                        ),
                                        modifier = Modifier.clickableWithBounce(scaleDown = 0.94f) {
                                            selectedFilterChip = chipKey
                                        }
                                    ) {
                                        Text(
                                            text = chipLabel,
                                            color = if (isSelected) Color(0xFFFF8A98) else Color(0xFF9CA3AF),
                                            fontSize = 10.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isLobbyLoading || (isSyncing && modeTournaments.isEmpty())) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ArenaCyberLoader(
                                    visible = true,
                                    title = "LOADING ${mode.title.uppercase()} MATCHES",
                                    subtitle = "Fetching live room slots & verified brackets..."
                                )
                            }
                        }
                    } else if (modeTournaments.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.25f), RoundedCornerShape(4.dp)),
                                color = ObsidianSurface
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SportsEsports,
                                        contentDescription = "Empty",
                                        tint = Color(0xFFFF4B5C),
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "No $selectedCategory Matches Live",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Check other categories or upcoming rooms.",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    } else {
                        items(modeTournaments) { tournament ->
                            val isRegistered = tournament.id in registeredTournamentIds
                            Box(modifier = Modifier.padding(horizontal = 14.dp)) {
                                MatchCard(
                                    tournament = tournament,
                                    isRegistered = isRegistered,
                                    onJoinClick = { tournamentToJoin = tournament },
                                    onDetailsClick = { onTournamentClick(tournament.id) }
                                )
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
        }
    }

    if (showRulesDialog) {
        TournamentRulesDialog(
            onDismiss = { showRulesDialog = false }
        )
    }

    tournamentToJoin?.let { tournament ->
        MatchRegistrationDialog(
            tournament = tournament,
            initialIgn = user?.ign ?: "",
            initialUid = user?.ffUid ?: "",
            usableBalance = usableBalance,
            onNavigateToDeposit = onDepositClick,
            onConfirm = { ign, ffUid, teamName, teammates, saveFfUid ->
                val err = onRegisterTournament(tournament.id, ign, ffUid, teamName, teammates, saveFfUid)
                if (err == null) {
                    tournamentToJoin = null
                }
                err
            },
            onDismiss = { tournamentToJoin = null }
        )
    }
}

@Composable
private fun CategoryTabItem(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                brush = if (isSelected) PremiumRedGradient else Brush.linearGradient(listOf(Color(0xFF260C12), Color(0xFF260C12))),
                shape = RoundedCornerShape(4.dp)
            )
            .clickableWithBounce(scaleDown = 0.94f) { onClick() },
        color = if (isSelected) Color(0xFF2B0A11) else Color(0xFF12070A)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (isSelected) Color(0xFFFF253A) else Color(0xFF9CA3AF),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                color = if (isSelected) Color.White else Color(0xFFD1D5DB),
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}
