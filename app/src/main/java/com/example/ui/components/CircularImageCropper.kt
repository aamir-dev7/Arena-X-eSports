package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure gesture-driven Profile Avatar Cropper (Instagram / YouTube Style).
 * - Full-screen studio canvas with full touch reception across the screen
 * - Freehand panning/dragging in any direction
 * - Deep zoom-in (up to 10x) and zoom-out
 * - Zero bottom button clutter: only the "Done" confirmation button at top right
 * - Auto-fit initialization on load
 */
@Composable
fun CircularImageCropperDialog(
    imageUri: Uri,
    onDismiss: () -> Unit,
    onConfirmAvatar: suspend (base64Result: String) -> Pair<Boolean, String>
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val coroutineScope = rememberCoroutineScope()

    var loadedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var userScale by remember { mutableFloatStateOf(1.0f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    // Upload & Feedback State
    var isUploading by remember { mutableStateOf(false) }
    var uploadStatusText by remember { mutableStateOf("") }
    var uploadSuccess by remember { mutableStateOf<Boolean?>(null) }
    var uploadErrorMessage by remember { mutableStateOf("") }

    // Large circular aperture
    val circleDiameterDp = (configuration.screenWidthDp.dp - 28.dp).coerceAtMost(340.dp)
    val circleDiameterPx = with(density) { circleDiameterDp.toPx() }

    LaunchedEffect(imageUri) {
        try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(imageUri)
            val bytes = inputStream?.readBytes()
            inputStream?.close()

            if (bytes != null) {
                if (bytes.size > 4 * 1024 * 1024) {
                    Toast.makeText(context, "Maximum image size is 4 MB.", Toast.LENGTH_LONG).show()
                    onDismiss()
                    return@LaunchedEffect
                }

                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                var sampleSize = 1
                while (options.outWidth / sampleSize > 1800 || options.outHeight / sampleSize > 1800) {
                    sampleSize *= 2
                }

                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                loadedBitmap = bmp
                userScale = 1.0f
                panOffset = Offset.Zero
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Unable to load image: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isUploading) onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isUploading,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF000000))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Bar: Back on left, Title in middle, "Done" button on right
                Surface(
                    color = Color(0xFF070204),
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(0.6.dp, Color(0xFF1E0A10))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            enabled = !isUploading,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Cancel",
                                tint = Color.White
                            )
                        }

                        Text(
                            text = "MOVE AND SCALE",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )

                        Button(
                            onClick = {
                                val bmp = loadedBitmap ?: return@Button
                                coroutineScope.launch {
                                    isUploading = true
                                    uploadStatusText = "Saving profile avatar..."
                                    uploadSuccess = null
                                    uploadErrorMessage = ""

                                    try {
                                        val outputSize = 384
                                        val croppedBmp = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
                                        val canvas = Canvas(croppedBmp)

                                        val path = Path().apply {
                                            addCircle(outputSize / 2f, outputSize / 2f, outputSize / 2f, Path.Direction.CW)
                                        }
                                        canvas.clipPath(path)

                                        val baseFitScale = max(circleDiameterPx / bmp.width, circleDiameterPx / bmp.height)
                                        val totalScale = baseFitScale * userScale
                                        val scaleToOutput = outputSize / circleDiameterPx

                                        val matrix = Matrix()
                                        matrix.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
                                        matrix.postScale(totalScale * scaleToOutput, totalScale * scaleToOutput)
                                        val finalCenterX = (outputSize / 2f) + (panOffset.x * scaleToOutput)
                                        val finalCenterY = (outputSize / 2f) + (panOffset.y * scaleToOutput)
                                        matrix.postTranslate(finalCenterX, finalCenterY)

                                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                                        canvas.drawBitmap(bmp, matrix, paint)

                                        val baos = ByteArrayOutputStream()
                                        croppedBmp.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                                        val bytes = baos.toByteArray()
                                        val base64 = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)

                                        uploadStatusText = "Saving to Arena X..."
                                        val result = onConfirmAvatar(base64)

                                        if (result.first) {
                                            uploadSuccess = true
                                            uploadStatusText = "Avatar updated successfully!"
                                            delay(600)
                                            onDismiss()
                                        } else {
                                            uploadSuccess = false
                                            uploadErrorMessage = result.second
                                            isUploading = false
                                        }
                                    } catch (e: Exception) {
                                        uploadSuccess = false
                                        uploadErrorMessage = e.localizedMessage ?: "Failed to crop avatar"
                                        isUploading = false
                                    }
                                }
                            },
                            enabled = !isUploading && loadedBitmap != null,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A)),
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Done", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color(0xFF000000))
                        .pointerInput(loadedBitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val bmp = loadedBitmap ?: return@detectTransformGestures

                                val newScale = (userScale * zoom).coerceIn(0.6f, 10.0f)
                                userScale = newScale

                                val baseFitScale = max(circleDiameterPx / bmp.width, circleDiameterPx / bmp.height)
                                val currentTotalScale = baseFitScale * userScale
                                val dispW = bmp.width * currentTotalScale
                                val dispH = bmp.height * currentTotalScale

                                val maxOffsetX = max(circleDiameterPx * 1.6f, (dispW + circleDiameterPx) / 2f)
                                val maxOffsetY = max(circleDiameterPx * 1.6f, (dispH + circleDiameterPx) / 2f)

                                val newOffsetX = (panOffset.x + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                                val newOffsetY = (panOffset.y + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                panOffset = Offset(newOffsetX, newOffsetY)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    loadedBitmap?.let { bmp ->
                        val baseFitScale = max(circleDiameterPx / bmp.width, circleDiameterPx / bmp.height)
                        val totalScale = baseFitScale * userScale

                        val dispW = (bmp.width * totalScale).dp / density.density
                        val dispH = (bmp.height * totalScale).dp / density.density

                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Manipulated Image",
                            modifier = Modifier
                                .size(dispW, dispH)
                                .offset { IntOffset(panOffset.x.roundToInt(), panOffset.y.roundToInt()) }
                        )
                    }

                    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                        val circleRadius = circleDiameterPx / 2f
                        val centerOffset = Offset(size.width / 2f, size.height / 2f)

                        val circlePath = androidx.compose.ui.graphics.Path().apply {
                            addOval(
                                Rect(
                                    centerOffset.x - circleRadius,
                                    centerOffset.y - circleRadius,
                                    centerOffset.x + circleRadius,
                                    centerOffset.y + circleRadius
                                )
                            )
                        }

                        clipPath(circlePath, clipOp = ClipOp.Difference) {
                            drawRect(color = Color(0xD9000000))
                        }

                        drawCircle(
                            color = Color(0xFFFF253A),
                            radius = circleRadius,
                            style = Stroke(width = 2.5f)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF070204))
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Drag with finger to move • Pinch with 2 fingers to zoom",
                        color = Color(0xFF9CA3AF),
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (isUploading || uploadSuccess != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xF0000000))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (uploadSuccess == true) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Success",
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(54.dp)
                            )
                            Text(
                                text = "AVATAR UPDATED!",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = uploadStatusText,
                                color = Color(0xFF34D399),
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center
                            )
                        } else if (uploadSuccess == false) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Error",
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(54.dp)
                            )
                            Text(
                                text = "UPLOAD FAILED",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = uploadErrorMessage.ifBlank { "Could not connect to cloud server." },
                                color = Color(0xFFFCA5A5),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        uploadSuccess = null
                                        uploadErrorMessage = ""
                                        isUploading = false
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A)),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text("Try Again", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        } else {
                            CircularProgressIndicator(
                                color = Color(0xFFFF253A),
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(46.dp)
                            )
                            Text(
                                text = uploadStatusText,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Saving to Arena X...",
                                color = Color(0xFF9CA3AF),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
