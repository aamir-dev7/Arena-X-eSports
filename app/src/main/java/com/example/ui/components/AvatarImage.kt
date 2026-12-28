package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File

/**
 * Robust, universal avatar renderer for Arena X.
 * Automatically handles:
 * - Base64 data URIs ("data:image/jpeg;base64,...")
 * - Local storage file paths ("/data/user/..." or "file://...")
 * - Remote web URLs ("http://..." or "https://...")
 * - Fallback to premium guest silhouette if empty or invalid.
 */
@Composable
fun AvatarImage(
    photoUrl: String?,
    contentDescription: String? = "Profile Avatar",
    modifier: Modifier = Modifier,
    placeholderSize: Dp = 32.dp,
    placeholderTint: Color = Color(0xFFD1D5DB)
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val decodedBitmap = remember(photoUrl) {
        if (!photoUrl.isNullOrBlank()) {
            if (photoUrl.startsWith("data:image")) {
                try {
                    val pureBase64 = photoUrl.substringAfter("base64,")
                    val decodedBytes = Base64.decode(pureBase64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
                } catch (_: Exception) {
                    null
                }
            } else if (photoUrl.startsWith("/") || photoUrl.startsWith("file://")) {
                try {
                    val cleanPath = photoUrl.removePrefix("file://")
                    val file = File(cleanPath)
                    if (file.exists()) {
                        BitmapFactory.decodeFile(file.absolutePath)
                    } else null
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
        } else {
            // Offline fallback: check locally cached avatar files on disk
            try {
                val currentFile = File(context.filesDir, "avatars/current_avatar.jpg")
                if (currentFile.exists()) {
                    BitmapFactory.decodeFile(currentFile.absolutePath)
                } else {
                    val avatarVault = context.getSharedPreferences("arena_x_avatar_vault", android.content.Context.MODE_PRIVATE)
                    val allKeys = avatarVault.all
                    val fallbackB64 = allKeys.values.firstOrNull { it is String && (it as String).startsWith("data:image") } as? String
                    if (fallbackB64 != null) {
                        val pureBase64 = fallbackB64.substringAfter("base64,")
                        val decodedBytes = Base64.decode(pureBase64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
                    } else null
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    Box(
        modifier = modifier.clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (decodedBitmap != null) {
            Image(
                bitmap = decodedBitmap.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else if (!photoUrl.isNullOrBlank() && (photoUrl.startsWith("http://") || photoUrl.startsWith("https://"))) {
            AsyncImage(
                model = photoUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = "Guest Silhouette",
                tint = placeholderTint,
                modifier = Modifier.size(placeholderSize)
            )
        }
    }
}
