package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.example.notification.ArenaNotificationManager
import com.example.notification.ArenaNotificationService
import com.example.ui.navigation.AppNavigation
import com.example.ui.theme.CanvasBackground
import com.example.ui.theme.MyApplicationTheme
import com.example.util.NetworkConnectivityMonitor
import com.example.util.OfflineBlockingOverlay

class MainActivity : ComponentActivity() {

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // App Check: real app (Play Integrity) or debug build only.
        val appCheck = com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
        if (BuildConfig.DEBUG) {
            appCheck.installAppCheckProviderFactory(
                com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory.getInstance()
            )
        } else {
            appCheck.installAppCheckProviderFactory(
                com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
            )
        }

        ArenaNotificationManager.initNotificationChannels(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        ArenaNotificationService.start(this)

        val connectivityMonitor = NetworkConnectivityMonitor(applicationContext)

        setContent {
            MyApplicationTheme {
                val isOnline by connectivityMonitor.isOnline.collectAsState()

                // The callbackFlow is what registers the network callback and keeps
                // isOnline in sync; collect it for the lifetime of the UI so connectivity
                // changes are observed after app start as well.
                LaunchedEffect(connectivityMonitor) {
                    connectivityMonitor.isOnlineFlow.collect { }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = CanvasBackground
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AppNavigation()

                        OfflineBlockingOverlay(
                            isOnline = isOnline,
                            onRetry = { connectivityMonitor.refresh() }
                        )
                    }
                }
            }
        }
    }
}
