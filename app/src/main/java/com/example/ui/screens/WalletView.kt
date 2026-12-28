package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.model.WalletTransaction
import com.example.ui.components.*
import com.example.ui.theme.*

// Wallet view managing balance breakdown, deposit/withdraw actions, and transactions
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
@Composable
fun WalletView(
    walletBalance: Double,
    usableBalance: Double,
    bonusBalance: Double,
    referralBalance: Double,
    transactions: List<WalletTransaction>,
    onDepositClick: () -> Unit,
    onWithdrawClick: () -> Unit,
    onViewTransactionsClick: () -> Unit,
    onRedeemCode: suspend (String) -> Pair<Boolean, String>,
    onClaimGiftCard: suspend (String) -> Pair<Boolean, String> = { _ -> Pair(false, "") },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showRedeemDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HeroWalletCard(
            totalBalance = walletBalance,
            onDepositClick = onDepositClick,
            onWithdrawClick = onWithdrawClick
        )

        WalletQuickActionsGrid(
            onRedeemClick = { showRedeemDialog = true },
            onTransactionsClick = onViewTransactionsClick
        )

        CompactBalanceBreakdownCard(
            usableBalance = usableBalance,
            bonusBalance = bonusBalance,
            referralBalance = referralBalance
        )

        RecentTransactionsSection(
            transactions = transactions.take(4),
            onViewAllClick = onViewTransactionsClick
        )

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showRedeemDialog) {
        RedeemCodeDialog(
            onDismiss = { showRedeemDialog = false },
            onApply = { code ->
                scope.launch {
                    val result = onRedeemCode(code)
                    Toast.makeText(context, result.second, Toast.LENGTH_SHORT).show()
                    if (result.first) showRedeemDialog = false
                }
            }
        )
    }
}

/**
 * 1. Hero Wallet Box:
 * Compact, bounded by 6.dp rounded corners.
 * User's transparent artwork on the right with dark/black background and left-to-right shadow fade.
 * High contrast left aligned balance, subtitle, and 2 premium action buttons.
 */
@Composable
private fun HeroWalletCard(
    totalBalance: Double,
    onDepositClick: () -> Unit,
    onWithdrawClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(0.9.dp, Color(0xFFFF253A).copy(alpha = 0.45f), RoundedCornerShape(6.dp)),
        color = Color(0xFF0A0306) // Pure dark obsidian ensures transparent area of PNG renders black
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Image(
                    painter = painterResource(id = R.drawable.wallet_hero_art),
                    contentDescription = "Wallet Art",
                    contentScale = ContentScale.FillHeight,
                    alignment = Alignment.CenterEnd,
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.72f)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF0A0306),
                                Color(0xFF0A0306).copy(alpha = 0.98f),
                                Color(0xFF0A0306).copy(alpha = 0.80f),
                                Color(0xFF0A0306).copy(alpha = 0.40f),
                                Color.Transparent
                            ),
                            startX = 0f,
                            endX = 650f
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "TOTAL BALANCE",
                        color = Color(0xFF9CA3AF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )

                    Text(
                        text = "₹${String.format("%.2f", totalBalance)}",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = RussoOneFont,
                        letterSpacing = 0.5.sp
                    )

                    Text(
                        text = "Your gaming balance",
                        color = Color(0xFF6B7280),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .clickableWithBounce(scaleDown = 0.92f) { onDepositClick() },
                        color = Color.Transparent
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFFFF253A), Color(0xFFDC2626))
                                    )
                                )
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddCircle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Add Money",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                            .clickableWithBounce(scaleDown = 0.92f) { onWithdrawClick() },
                        color = Color(0xFF14080C)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NorthEast,
                                    contentDescription = null,
                                    tint = Color(0xFFFF253A),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Withdraw",
                                    color = Color(0xFFF3F4F6),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 2. Clean Modern Wallet Action Cards Grid:
 * [ Redeem Code ] | [ Transaction History ]
 */
@Composable
private fun WalletQuickActionsGrid(
    onRedeemClick: () -> Unit,
    onTransactionsClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        WalletActionCard(
            title = "Redeem Code",
            subtitle = "Claim vouchers & gifts",
            icon = Icons.Outlined.ConfirmationNumber,
            iconTint = Color(0xFFFF253A),
            onClick = onRedeemClick,
            modifier = Modifier.weight(1f)
        )

        WalletActionCard(
            title = "History Ledger",
            subtitle = "Deposits, prizes & cashouts",
            icon = Icons.Default.Receipt,
            iconTint = Color(0xFF60A5FA),
            onClick = onTransactionsClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun WalletActionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .clickableWithBounce(scaleDown = 0.94f, onClick = onClick),
        color = Color(0xFF10060A)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(iconTint.copy(alpha = 0.15f))
                    .border(0.8.dp, iconTint.copy(alpha = 0.5f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    color = Color(0xFF9CA3AF),
                    fontSize = 8.5.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * 3. Compact Lengthy Balance Breakdown Box:
 * Height is deliberately low/compact with 3 equal columns:
 * Usable Balance: ₹... | Bonus Balance: ₹... | Referral Balance: ₹...
 */
@Composable
private fun CompactBalanceBreakdownCard(
    usableBalance: Double,
    bonusBalance: Double,
    referralBalance: Double
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.3f), RoundedCornerShape(6.dp)),
        color = Color(0xFF0F060A)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BalanceMetricColumn(
                label = "Usable Balance",
                value = "₹${String.format("%.2f", usableBalance)}",
                valueColor = Color(0xFF10B981),
                modifier = Modifier.weight(1f)
            )

            VerticalDivider(
                color = Color(0xFFFF253A).copy(alpha = 0.25f),
                modifier = Modifier
                    .height(26.dp)
                    .width(1.dp)
            )

            BalanceMetricColumn(
                label = "Bonus Balance",
                value = "₹${String.format("%.2f", bonusBalance)}",
                valueColor = Color(0xFFFBBF24),
                modifier = Modifier.weight(1f)
            )

            VerticalDivider(
                color = Color(0xFFFF253A).copy(alpha = 0.25f),
                modifier = Modifier
                    .height(26.dp)
                    .width(1.dp)
            )

            BalanceMetricColumn(
                label = "Referral Balance",
                value = "₹${String.format("%.2f", referralBalance)}",
                valueColor = Color(0xFF60A5FA),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BalanceMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            color = Color(0xFF9CA3AF),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * 4. Recent Transactions List:
 * Compact, clean, structured rows with status and amounts.
 */
@Composable
private fun RecentTransactionsSection(
    transactions: List<WalletTransaction>,
    onViewAllClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "RECENT TRANSACTIONS",
                color = Color(0xFFE5E7EB),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )

            Text(
                text = "View All →",
                color = Color(0xFFFF253A),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable(onClick = onViewAllClick)
                    .padding(4.dp)
            )
        }

        if (transactions.isEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .border(0.8.dp, BorderSubtle, RoundedCornerShape(6.dp)),
                color = Color(0xFF0F060A)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No recent transactions found",
                        color = Color(0xFF6B7280),
                        fontSize = 11.5.sp
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                transactions.forEach { tx ->
                    TransactionItemRow(tx = tx)
                }
            }
        }
    }
}

@Composable
fun TransactionItemRow(tx: WalletTransaction) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .border(0.7.dp, Color(0xFF261015), RoundedCornerShape(5.dp)),
        color = Color(0xFF0E0508)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (tx.isCredit) Color(0xFF064E3B) else Color(0xFF450A0A),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when (tx.type) {
                                TransactionType.DEPOSIT -> Icons.Default.ArrowDownward
                                TransactionType.WITHDRAWAL -> Icons.Default.ArrowUpward
                                TransactionType.MATCH_PRIZE -> Icons.Default.EmojiEvents
                                TransactionType.MATCH_ENTRY -> Icons.Default.SportsEsports
                                TransactionType.BONUS, TransactionType.REFERRAL -> Icons.Default.CardGiftcard
                            },
                            contentDescription = null,
                            tint = if (tx.isCredit) Color(0xFF34D399) else Color(0xFFF87171),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = tx.title,
                        color = Color(0xFFE5E7EB),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "${tx.timestamp} • ${tx.referenceId}",
                        color = Color(0xFF6B7280),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = "${if (tx.isCredit) "+" else "-"}₹${String.format("%.2f", tx.amount)}",
                    color = if (tx.isCredit) Color(0xFF10B981) else Color(0xFFF87171),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tx.status.label,
                    color = when (tx.status) {
                        TransactionStatus.SUCCESS -> Color(0xFF10B981)
                        TransactionStatus.PENDING, TransactionStatus.PROCESSING -> Color(0xFFFBBF24)
                        TransactionStatus.FAILED -> Color(0xFFEF4444)
                    },
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/**
 * Redeem Code Dialog (Clean minimal dark luxury style)
 */
@Composable
private fun RedeemCodeDialog(
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    var code by remember { mutableStateOf("") }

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
                        text = "REDEEM PROMO CODE",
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

                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase() },
                    placeholder = { Text("Enter promo code", color = Color(0xFF6B7280), fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFF253A),
                        unfocusedBorderColor = Color(0xFF374151),
                        cursorColor = Color(0xFFFF253A)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(5.dp)
                )

                Button(
                    onClick = { if (code.isNotBlank()) onApply(code) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(5.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A)),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Text("Apply Code", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
