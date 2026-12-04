package com.example

import com.example.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests verifying CollTalk's adaptive theme mode parsing, default System
 * fallback, and persistence keys.
 */
class ThemeModeTest {

    @Test
    fun defaultThemeModeIsSystemWhenKeyIsNullOrBlank() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey(""))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey("   "))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey("unknown_mode"))
    }

    @Test
    fun parsesAllThreeThemeModesCaseInsensitively() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey("system"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey("SYSTEM"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStorageKey("light"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStorageKey("Light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStorageKey("dark"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStorageKey("DARK"))
    }

    @Test
    fun storageKeysAndLabelsMatchAppearanceSettingsSpecification() {
        assertEquals("system", ThemeMode.SYSTEM.storageKey)
        assertEquals("System Default", ThemeMode.SYSTEM.label)
        assertEquals("System Default", ThemeMode.SYSTEM.shortLabel)

        assertEquals("light", ThemeMode.LIGHT.storageKey)
        assertEquals("Light Mode", ThemeMode.LIGHT.label)
        assertEquals("Light", ThemeMode.LIGHT.shortLabel)

        assertEquals("dark", ThemeMode.DARK.storageKey)
        assertEquals("Dark Mode", ThemeMode.DARK.label)
        assertEquals("Dark", ThemeMode.DARK.shortLabel)
    }
}
