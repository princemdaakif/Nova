package com.nova.aakif

import com.nova.aakif.accessibility.SensitiveScreenGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveScreenGuardTest {

    @Test
    fun `blocks known banking and payment app packages`() {
        assertTrue(SensitiveScreenGuard.evaluate(null, "com.google.android.apps.nbu.paisa.user").isSensitive)
        assertTrue(SensitiveScreenGuard.evaluate(null, "com.phonepe.app").isSensitive)
        assertTrue(SensitiveScreenGuard.evaluate(null, "com.sbi.lotusintouch").isSensitive)
        assertFalse(SensitiveScreenGuard.evaluate(null, "com.whatsapp").isSensitive)
    }

    @Test
    fun `flags risky actions requiring user confirmation`() {
        assertTrue(SensitiveScreenGuard.isActionRisky("Delete conversation"))
        assertTrue(SensitiveScreenGuard.isActionRisky("Pay ₹500 now"))
        assertTrue(SensitiveScreenGuard.isActionRisky("Buy item now"))
        assertTrue(SensitiveScreenGuard.isActionRisky("Place Order"))
        assertFalse(SensitiveScreenGuard.isActionRisky("Open Settings"))
    }
}
