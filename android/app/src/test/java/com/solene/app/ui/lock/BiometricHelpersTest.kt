package com.solene.app.ui.lock

import android.os.Build
import android.provider.Settings
import com.solene.app.R
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BiometricHelpersTest {

    @Test
    fun `maps biometric manager status codes to ready, none enrolled, or unavailable`() {
        assertEquals(BiometricStatus.READY, biometricStatusFromCode(BiometricManager.BIOMETRIC_SUCCESS))
        assertEquals(
            BiometricStatus.NONE_ENROLLED,
            biometricStatusFromCode(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED),
        )
        assertEquals(
            BiometricStatus.UNAVAILABLE,
            biometricStatusFromCode(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE),
        )
        assertEquals(
            BiometricStatus.UNAVAILABLE,
            biometricStatusFromCode(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE),
        )
    }

    @Test
    fun `uses fingerprint label only when fingerprint is the only biometric`() {
        assertEquals(R.string.lock_biometric_fingerprint, biometricLabelRes(hasFingerprint = true, hasOtherBiometric = false))
        assertEquals(
            R.string.lock_biometric_fingerprint_or_face,
            biometricLabelRes(hasFingerprint = true, hasOtherBiometric = true),
        )
        assertEquals(
            R.string.lock_biometric_fingerprint_or_face,
            biometricLabelRes(hasFingerprint = false, hasOtherBiometric = true),
        )
        assertEquals(
            R.string.lock_biometric_fingerprint_or_face,
            biometricLabelRes(hasFingerprint = false, hasOtherBiometric = false),
        )
    }

    @Test
    fun `picks biometric enroll intent on api 30 plus and security settings below`() {
        val api30 = biometricEnrollTarget(Build.VERSION_CODES.R)
        assertEquals(Settings.ACTION_BIOMETRIC_ENROLL, api30.action)
        assertEquals(BIOMETRIC_WEAK, api30.authenticatorsExtra)

        val api29 = biometricEnrollTarget(Build.VERSION_CODES.Q)
        assertEquals(Settings.ACTION_SECURITY_SETTINGS, api29.action)
        assertNull(api29.authenticatorsExtra)
    }
}
