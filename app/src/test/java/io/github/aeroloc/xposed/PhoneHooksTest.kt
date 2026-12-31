package io.github.aeroloc.xposed

import io.github.aeroloc.xposed.hook.HookConfigSnapshot
import io.github.aeroloc.xposed.hook.PhoneHooks
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneHooksTest {

    @Test
    fun gmsPassthrough_keepsSharedGmsCellInputReal() {
        val config = HookConfigSnapshot(
            enabled = true,
            targetPackages = setOf("com.google.android.gms", "com.example.virtual"),
            gmsPassthroughPackages = setOf("com.example.fused"),
            blockCellInfo = true
        )

        assertFalse(PhoneHooks.shouldFilterCellInfo(config, "com.google.android.gms"))
        assertFalse(PhoneHooks.shouldFilterCellInfo(config, "com.example.fused"))
        assertTrue(PhoneHooks.shouldFilterCellInfo(config, "com.example.virtual"))
    }

    @Test
    fun gmsWithoutPassthrough_remainsFilteredWhenCellBlockingIsEnabled() {
        val config = HookConfigSnapshot(
            enabled = true,
            targetPackages = setOf("com.google.android.gms"),
            blockCellInfo = true
        )

        assertTrue(PhoneHooks.shouldFilterCellInfo(config, "com.google.android.gms"))
        assertFalse(PhoneHooks.shouldFilterCellInfo(config, "com.example.virtual"))
    }

    @Test
    fun cellFiltering_isDisabledWhenEngineOrSwitchIsOff() {
        val config = HookConfigSnapshot(
            enabled = true,
            targetPackages = setOf("com.example.virtual"),
            blockCellInfo = true
        )

        assertFalse(PhoneHooks.shouldFilterCellInfo(config.copy(enabled = false), "com.example.virtual"))
        assertFalse(PhoneHooks.shouldFilterCellInfo(config.copy(blockCellInfo = false), "com.example.virtual"))
    }
}
