package com.vow.app.data.repository

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** JSON string-array codec for list columns stored as TEXT. */
internal object JsonLists {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(String.serializer())

    fun encode(values: List<String>): String = json.encodeToString(serializer, values)

    fun decode(raw: String): List<String> =
        if (raw.isBlank()) emptyList() else json.decodeFromString(serializer, raw)
}
