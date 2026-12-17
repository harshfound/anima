package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

object FlexibleStringSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleString", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String? {
        val jsonDecoder = decoder as? JsonDecoder
        if (jsonDecoder != null) {
            val elem = jsonDecoder.decodeJsonElement()
            return (elem as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
        }
        return decoder.decodeString()
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

object FlexibleIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleInt", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int {
        val jsonDecoder = decoder as? JsonDecoder
        if (jsonDecoder != null) {
            val elem = jsonDecoder.decodeJsonElement() as? JsonPrimitive
            return elem?.intOrNull ?: elem?.doubleOrNull?.toInt() ?: 0
        }
        return decoder.decodeInt()
    }

    override fun serialize(encoder: Encoder, value: Int) {
        encoder.encodeInt(value)
    }
}

@Immutable
@Serializable
data class CanonicalIds(
    val primary: String = "",
    val anilist: Int? = null,
    val mal: Int? = null,
    val kitsu: Int? = null,
    val tmdb: Int? = null,
    val tvdb: Int? = null,
    val imdb: String? = null,
    val anidb: Int? = null,
    val livechart: Int? = null,
    val animeplanet: String? = null,
    val custom: Map<String, String> = emptyMap(),
)
