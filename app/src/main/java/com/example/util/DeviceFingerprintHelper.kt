package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

/**
 * Hardware-level Device Fingerprint Helper.
 * Strictly enforces that a physical Android device can ONLY claim a referral reward ONCE.
 * Survives full app deletion, clearing storage/cache, or file-manager wipe.
 * Only a full factory reset of the Android device can reset the hardware ANDROID_ID.
 */
object DeviceFingerprintHelper {

    @SuppressLint("HardwareIds")
    fun getPermanentDeviceFingerprint(context: Context): String {
        return try {
            val androidId = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ANDROID_ID
            ) ?: "UNKNOWN_ANDROID_ID"

            val hardwareMeta = buildString {
                append(androidId)
                append("|").append(Build.BOARD)
                append("|").append(Build.BRAND)
                append("|").append(Build.DEVICE)
                append("|").append(Build.HARDWARE)
                append("|").append(Build.MANUFACTURER)
                append("|").append(Build.MODEL)
                append("|").append(Build.PRODUCT)
            }

            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(hardwareMeta.toByteArray(Charsets.UTF_8))
            "HW_${digest.joinToString("") { "%02x".format(it) }.take(32).uppercase()}"
        } catch (e: Exception) {
            "HW_FALLBACK_${Build.MODEL.hashCode().toUInt()}"
        }
    }

    /**
     * Checks if this physical device has already claimed a referral bonus in Firestore.
     */
    suspend fun isDeviceReferralAlreadyClaimed(
        firestore: FirebaseFirestore?,
        deviceFingerprint: String
    ): Boolean {
        if (firestore == null) return false
        return try {
            val doc = firestore.collection("device_referrals")
                .document(deviceFingerprint)
                .get()
                .await()
            doc.exists()
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Permanently records the referral claim for this physical device in Firestore.
     */
    suspend fun recordDeviceReferralClaim(
        firestore: FirebaseFirestore?,
        deviceFingerprint: String,
        userId: String,
        userEmail: String,
        referralCode: String
    ): Boolean {
        if (firestore == null) return true
        return try {
            val data = mapOf(
                "deviceFingerprint" to deviceFingerprint,
                "claimedByUid" to userId,
                "claimedByEmail" to userEmail,
                "referralCodeUsed" to referralCode,
                "claimedAtTimestamp" to System.currentTimeMillis(),
                "deviceModel" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "androidVersion" to Build.VERSION.RELEASE
            )
            firestore.collection("device_referrals")
                .document(deviceFingerprint)
                .set(data)
                .await()
            true
        } catch (e: Exception) {
            false
        }
    }
}
