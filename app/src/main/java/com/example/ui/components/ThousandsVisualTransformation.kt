package com.example.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * Formats digit-only money input strings with '.' thousands separators
 * (e.g., "1500000" -> "1.500.000") while keeping the underlying state unformatted.
 *
 * Uses exact per-index mapping tables so cursor placement stays anchored to the
 * surrounding digits when typing or deleting in the middle of the value.
 */
class ThousandsVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val original = text.text
        if (original.isEmpty() || !original.all { it.isDigit() }) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val len = original.length
        val origToTrans = IntArray(len + 1)
        val formatted = StringBuilder(len + (len - 1) / 3)

        origToTrans[0] = 0
        for (i in 0 until len) {
            val remaining = len - i
            if (i > 0 && remaining % 3 == 0) {
                formatted.append('.')
            }
            formatted.append(original[i])
            origToTrans[i + 1] = formatted.length
        }

        val formattedStr = formatted.toString()
        val transToOrig = IntArray(formattedStr.length + 1)
        var digitsSeen = 0
        transToOrig[0] = 0
        for (t in formattedStr.indices) {
            if (formattedStr[t] != '.') {
                digitsSeen++
            }
            transToOrig[t + 1] = digitsSeen
        }

        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return origToTrans[offset.coerceIn(0, len)]
            }

            override fun transformedToOriginal(offset: Int): Int {
                return transToOrig[offset.coerceIn(0, formattedStr.length)]
            }
        }

        return TransformedText(AnnotatedString(formattedStr), offsetMapping)
    }

    companion object {
        val Default = ThousandsVisualTransformation()
    }
}

fun filterMoneyDigits(value: String): String = value.filter { it.isDigit() }.take(12)
