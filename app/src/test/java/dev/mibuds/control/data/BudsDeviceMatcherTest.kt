package dev.mibuds.control.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The matcher is the only thing standing between "connect to my earbuds" and "connect to whatever
 * Bluetooth device the user taps", so every naming variant of the target family is pinned here.
 */
class BudsDeviceMatcherTest {

    @Test
    fun `matches the redmi and xiaomi earbud family`() {
        listOf(
            "REDMI Buds 8 Pro",
            "Redmi Buds 5 Pro",
            "redmi buds 4 lite",
            "Xiaomi Buds 4 Pro",
            "Xiaomi Earbuds Basic 2",
            "Mi True Wireless Earphones 2",
            "Mi Air2 SE",
            "Redmi AirDots 3",
            "Xiaomi 蓝牙耳机",
        ).forEach { assertTrue("\"$it\" should match", BudsDeviceMatcher.isTargetName(it)) }
    }

    @Test
    fun `matches Chinese device names`() {
        listOf(
            "小米真无线降噪耳机",
            "小米蓝牙耳机 Air2",
            "小米耳塞",
            "红米蓝牙耳机",
            "Redmi Buds 8 Pro 活力版",
        ).forEach { assertTrue("\"$it\" should match", BudsDeviceMatcher.isTargetName(it)) }
    }

    @Test
    fun `ignores other audio devices`() {
        listOf(
            "Galaxy Buds2 Pro",
            "AirPods Pro",
            "WH-1000XM5",
            "FreeBuds 5i",
            "Soundcore Liberty 4",
            "Redmi Note 13 Pro",
            "Xiaomi Smart Band 8",
            "Xiaomi Pad 6",
            "Mi Band 8",
            "小米手环 8",
            "小米蓝牙音箱",
        ).forEach { assertFalse("\"$it\" should not match", BudsDeviceMatcher.isTargetName(it)) }
    }

    @Test
    fun `tolerates null and blank names`() {
        assertFalse(BudsDeviceMatcher.isTargetName(null))
        assertFalse(BudsDeviceMatcher.isTargetName(""))
        assertFalse(BudsDeviceMatcher.isTargetName("   "))
    }

    @Test
    fun `filters a mixed device list`() {
        data class Dev(val name: String?)

        val devices = listOf(
            Dev("Galaxy Buds2 Pro"),
            Dev("REDMI Buds 8 Pro"),
            Dev(null),
            Dev("Redmi Buds 4 Pro"),
        )
        val matched = BudsDeviceMatcher.filterTargets(devices) { it.name }
        assertEquals(listOf("REDMI Buds 8 Pro", "Redmi Buds 4 Pro"), matched.map { it.name })
    }
}
