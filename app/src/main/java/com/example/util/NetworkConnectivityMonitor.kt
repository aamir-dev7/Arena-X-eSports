package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged

class NetworkConnectivityMonitor(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun isCurrentlyOnline(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        return hasUsableInternet(connectivityManager.getNetworkCapabilities(network))
    }

    private fun hasUsableInternet(capabilities: NetworkCapabilities?): Boolean =
        capabilities != null &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

    private val _isOnline = MutableStateFlow(isCurrentlyOnline())

    /** Observable connectivity state, updated by [isOnlineFlow] and re-evaluated by [refresh]. */
    val isOnline: StateFlow<Boolean> = _isOnline

    /** Re-reads the active network, for the offline overlay's Retry button. */
    fun refresh() {
        _isOnline.value = isCurrentlyOnline()
    }

    /**
     * Registers the network callback while collected and mirrors every connectivity change
     * into [isOnline]. Connected networks are tracked as a set, so losing one interface
     * (e.g. Wi-Fi) cannot report offline while another (e.g. mobile data) is still up.
     */
    val isOnlineFlow: Flow<Boolean> = callbackFlow {
        val connectedNetworks = mutableSetOf<Network>()

        fun publish() {
            val online = connectedNetworks.isNotEmpty()
            _isOnline.value = online
            trySend(online)
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                connectedNetworks.add(network)
                publish()
            }

            override fun onLost(network: Network) {
                connectedNetworks.remove(network)
                publish()
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                if (hasUsableInternet(networkCapabilities)) {
                    connectedNetworks.add(network)
                } else {
                    connectedNetworks.remove(network)
                }
                publish()
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        connectivityManager.registerNetworkCallback(request, callback)
        refresh()
        trySend(_isOnline.value)

        awaitClose {
            connectivityManager.unregisterNetworkCallback(callback)
        }
    }.distinctUntilChanged()
}

/**
 * Full-screen blocking modal that locks the application when disconnected.
 * Prevents joining matches, tampering with local states, or executing offline operations.
 */
@Composable
fun OfflineBlockingOverlay(
    isOnline: Boolean,
    onRetry: () -> Unit
) {
    AnimatedVisibility(
        visible = !isOnline,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF5060204))
                .clickable(enabled = true) { /* Consume clicks to block touches to underlying views */ },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.2.dp, Color(0xFFFF253A).copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                color = Color(0xFF13060A)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(Color(0x33EF4444))
                            .border(1.dp, Color(0xFFEF4444), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiOff,
                            contentDescription = "Offline",
                            tint = Color(0xFFFF253A),
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Text(
                        text = "NO INTERNET CONNECTION",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.8.sp
                    )

                    Text(
                        text = "Arena X requires an active internet connection for real-time room validation, anti-cheat security, and balance transactions. Please connect to Mobile Data or Wi-Fi to continue.",
                        color = Color(0xFF9CA3AF),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFFF253A),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clickable { onRetry() }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Retry",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "RETRY CONNECTION",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
