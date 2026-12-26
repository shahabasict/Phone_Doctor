package com.example.phonedoctor.core

import kotlinx.serialization.json.Json

/** Shared JSON configuration (check metrics, exports, prefs). */
val PdJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}
