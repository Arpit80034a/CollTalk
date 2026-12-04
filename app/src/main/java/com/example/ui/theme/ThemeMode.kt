package com.example.ui.theme

enum class ThemeMode(
    val storageKey: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    SYSTEM(
        storageKey = "system",
        label = "System Default",
        shortLabel = "System Default",
        description = "Automatically match your device appearance."
    ),
    LIGHT(
        storageKey = "light",
        label = "Light Mode",
        shortLabel = "Light",
        description = "Always use the light appearance."
    ),
    DARK(
        storageKey = "dark",
        label = "Dark Mode",
        shortLabel = "Dark",
        description = "Always use the dark appearance."
    );

    companion object {
        fun fromStorageKey(raw: String?): ThemeMode = when (raw?.trim()?.lowercase()) {
            "light" -> LIGHT
            "dark" -> DARK
            else -> SYSTEM
        }
    }
}
