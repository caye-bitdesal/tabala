package com.bitdesal.tabala.api

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull

@Serializable(with = PatchFieldSerializer::class)
sealed interface PatchField<out T> {
    data object Absent : PatchField<Nothing>
    data object Null : PatchField<Nothing>
    data class Value<T>(val value: T) : PatchField<T>
}

@OptIn(ExperimentalSerializationApi::class)
class PatchFieldSerializer<T>(
    private val valueSerializer: KSerializer<T>,
) : KSerializer<PatchField<T>> {

    override val descriptor: SerialDescriptor = valueSerializer.descriptor

    override fun serialize(encoder: Encoder, value: PatchField<T>) {
        when (value) {
            PatchField.Absent -> {
                throw SerializationException(
                    "PatchField.Absent cannot be serialized directly; ensure properties default to PatchField.Absent with encodeDefaults = false.",
                )
            }
            PatchField.Null -> {
                if (encoder is JsonEncoder) {
                    encoder.encodeJsonElement(JsonNull)
                } else {
                    encoder.encodeNull()
                }
            }
            is PatchField.Value -> valueSerializer.serialize(encoder, value.value)
        }
    }

    override fun deserialize(decoder: Decoder): PatchField<T> {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            return if (element is JsonNull) {
                PatchField.Null
            } else {
                PatchField.Value(decoder.json.decodeFromJsonElement(valueSerializer, element))
            }
        }
        return if (!decoder.decodeNotNullMark()) {
            decoder.decodeNull()
            PatchField.Null
        } else {
            PatchField.Value(valueSerializer.deserialize(decoder))
        }
    }
}
