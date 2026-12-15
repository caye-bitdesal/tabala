package com.bitdesal.tabala.api

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlin.jvm.JvmInline
import kotlin.math.abs

private val MONEY_NUMBER_REGEX = Regex("^-?\\d+(?:\\.\\d{1,2})?$")
private const val CENTS_PER_EURO = 100L
private const val FRACTIONAL_DIGITS = 2

@Serializable(with = MoneyCentsSerializer::class)
@JvmInline
value class MoneyCents(val cents: Long) : Comparable<MoneyCents> {
    override fun compareTo(other: MoneyCents): Int = cents.compareTo(other.cents)

    operator fun plus(other: MoneyCents): MoneyCents = MoneyCents(cents + other.cents)

    operator fun minus(other: MoneyCents): MoneyCents = MoneyCents(cents - other.cents)

    fun formatEuros(): String {
        if (cents == Long.MIN_VALUE) {
            throw SerializationException("MoneyCents value out of range")
        }
        val negative = cents < 0L
        val absCents = abs(cents)
        val euros = absCents / CENTS_PER_EURO
        val remainder = absCents % CENTS_PER_EURO
        val sign = if (negative) "-" else ""
        return "$sign$euros.${remainder.toString().padStart(FRACTIONAL_DIGITS, '0')}"
    }

    companion object {
        val ZERO = MoneyCents(0L)
    }
}

object MoneyCentsSerializer : KSerializer<MoneyCents> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.bitdesal.tabala.api.MoneyCents", PrimitiveKind.DOUBLE)

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: MoneyCents) {
        if (encoder is JsonEncoder) {
            encoder.encodeJsonElement(JsonUnquotedLiteral(value.formatEuros()))
        } else {
            encoder.encodeLong(value.cents)
        }
    }

    override fun deserialize(decoder: Decoder): MoneyCents {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            if (element !is JsonPrimitive || element.isString) {
                throw SerializationException("Expected JSON number for MoneyCents, got: $element")
            }
            return parseEurosLiteral(element.content)
        }
        return MoneyCents(decoder.decodeLong())
    }

    private fun parseEurosLiteral(raw: String): MoneyCents {
        if (!MONEY_NUMBER_REGEX.matches(raw)) {
            throw SerializationException("Invalid MoneyCents number format (max 2 decimal places): '$raw'")
        }
        val negative = raw.startsWith('-')
        val unsigned = if (negative) raw.substring(1) else raw
        val parts = unsigned.split('.')
        val euros = parts[0].toLongOrNull()
            ?: throw SerializationException("MoneyCents euros overflow: '$raw'")
        val fracCents = when (parts.size) {
            1 -> 0L
            else -> parts[1].padEnd(FRACTIONAL_DIGITS, '0').toLong()
        }
        if (euros > (Long.MAX_VALUE - fracCents) / CENTS_PER_EURO) {
            throw SerializationException("MoneyCents overflow: '$raw'")
        }
        val absCents = euros * CENTS_PER_EURO + fracCents
        return MoneyCents(if (negative) -absCents else absCents)
    }
}
