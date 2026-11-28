package com.skindows.freeform.model

enum class InitialWindowSize(val key: String, val label: String, val heightFraction: Float) {
    COMPACT("compact", "Compacta", 0.42f),
    MEDIUM("medium", "Estándar", 0.58f),
    LARGE("large", "Amplia", 0.72f),
    CUSTOM("custom", "Personalizada", 0.58f);

    companion object {
        fun fromKey(key: String?): InitialWindowSize =
            entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}
