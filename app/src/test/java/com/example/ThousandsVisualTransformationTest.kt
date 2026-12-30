package com.example

import androidx.compose.ui.text.AnnotatedString
import com.example.ui.components.ThousandsVisualTransformation
import com.example.ui.components.filterMoneyDigits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThousandsVisualTransformationTest {

    private val transformation = ThousandsVisualTransformation.Default

    @Test
    fun formatsCommonAmountsWithDotSeparators() {
        val cases = listOf(
            "" to "",
            "0" to "0",
            "5" to "5",
            "50" to "50",
            "500" to "500",
            "1000" to "1.000",
            "12345" to "12.345",
            "123456" to "123.456",
            "1500000" to "1.500.000",
            "999999999999" to "999.999.999.999"
        )
        for ((raw, expected) in cases) {
            val result = transformation.filter(AnnotatedString(raw))
            assertEquals("Failed for raw='$raw'", expected, result.text.text)
            assertMappingInvariants(raw, result.text.text, result.offsetMapping::originalToTransformed, result.offsetMapping::transformedToOriginal)
        }
    }

    @Test
    fun offsetMappingHandlesMidStringEditFor1500000() {
        val raw = "1500000"
        val result = transformation.filter(AnnotatedString(raw))
        assertEquals("1.500.000", result.text.text)

        val mapping = result.offsetMapping
        // Original gaps: |1|.5|0|0|.0|0|0|
        assertEquals(0, mapping.originalToTransformed(0))
        assertEquals(1, mapping.originalToTransformed(1))
        assertEquals(3, mapping.originalToTransformed(2))
        assertEquals(4, mapping.originalToTransformed(3))
        assertEquals(5, mapping.originalToTransformed(4))
        assertEquals(7, mapping.originalToTransformed(5))
        assertEquals(8, mapping.originalToTransformed(6))
        assertEquals(9, mapping.originalToTransformed(7))

        // Transformed gaps (both before and after '.' map to same digit count)
        assertEquals(0, mapping.transformedToOriginal(0))
        assertEquals(1, mapping.transformedToOriginal(1))
        assertEquals(1, mapping.transformedToOriginal(2))
        assertEquals(2, mapping.transformedToOriginal(3))
        assertEquals(3, mapping.transformedToOriginal(4))
        assertEquals(4, mapping.transformedToOriginal(5))
        assertEquals(4, mapping.transformedToOriginal(6))
        assertEquals(5, mapping.transformedToOriginal(7))
        assertEquals(6, mapping.transformedToOriginal(8))
        assertEquals(7, mapping.transformedToOriginal(9))

        // Simulate inserting '2' right after '1' (origIdx 1 -> 2)
        val afterInsert = transformation.filter(AnnotatedString("12500000"))
        assertEquals("12.500.000", afterInsert.text.text)
        assertEquals(2, afterInsert.offsetMapping.originalToTransformed(2))

        // Simulate deleting '0' right before second '.' (origIdx 4 -> 3)
        val afterDelete = transformation.filter(AnnotatedString("150000"))
        assertEquals("150.000", afterDelete.text.text)
        assertEquals(3, afterDelete.offsetMapping.originalToTransformed(3))
    }

    @Test
    fun defensiveFallbackForNonDigits() {
        val raw = "100.5"
        val result = transformation.filter(AnnotatedString(raw))
        assertEquals("100.5", result.text.text)
        assertMappingInvariants(raw, result.text.text, result.offsetMapping::originalToTransformed, result.offsetMapping::transformedToOriginal)
    }

    @Test
    fun filterMoneyDigitsKeepsDigitsOnlyAndMax12() {
        assertEquals("1500000", filterMoneyDigits("Rp 1.500.000"))
        assertEquals("123456789012", filterMoneyDigits("123456789012345"))
        assertEquals("", filterMoneyDigits("abc.-"))
    }

    private fun assertMappingInvariants(
        raw: String,
        formatted: String,
        o2t: (Int) -> Int,
        t2o: (Int) -> Int
    ) {
        var prevT = -1
        for (o in 0..raw.length) {
            val t = o2t(o)
            assertTrue("o2t out of bounds for raw='$raw' o=$o -> t=$t", t in 0..formatted.length)
            assertTrue("o2t not monotonic for raw='$raw' o=$o prev=$prevT t=$t", t >= prevT)
            assertEquals("Round-trip failed for raw='$raw' o=$o", o, t2o(t))
            prevT = t
        }
        var prevO = -1
        for (t in 0..formatted.length) {
            val o = t2o(t)
            assertTrue("t2o out of bounds for formatted='$formatted' t=$t -> o=$o", o in 0..raw.length)
            assertTrue("t2o not monotonic for formatted='$formatted' t=$t prev=$prevO o=$o", o >= prevO)
            prevO = o
        }
    }
}
