package com.voxora.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull

internal data class ParsedEvent(
    val type: String,
    val words: List<String> = emptyList(),
)

internal object TranscriptParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun events(raw: String): List<ParsedEvent> {
        val array = runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val type = obj.string("type") ?: return@mapNotNull null
            when (type) {
                "commit", "replace" -> ParsedEvent(type, words(obj["words"]))
                "partial" -> ParsedEvent(type, words(obj["open"]) + words(obj["tail"]))
                else -> ParsedEvent(type)
            }
        }
    }

    fun modelLanguages(raw: String): List<String>? {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        if (root["ready"]?.jsonPrimitive?.booleanOrNull != true) return null
        return (root["languages"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase() }
    }

    fun modelError(raw: String): String? {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        return root.string("error")
    }

    fun fileTranscript(raw: String): String {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return raw
        root.string("error")?.let { return "Transcription error: $it" }
        val chunks = root["chunks"] as? JsonArray ?: return ""
        val words = chunks.flatMap { chunk ->
            when (chunk) {
                is JsonArray -> words(chunk)
                is JsonObject -> words(chunk["words"])
                else -> emptyList()
            }
        }
        return joinWords(words)
    }

    fun joinWords(words: List<String>): String = words.filter { it.isNotBlank() }.joinToString(" ")

    private fun words(element: JsonElement?): List<String> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            obj.string("text")
        }
    }

    private fun JsonObject.string(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull
}
