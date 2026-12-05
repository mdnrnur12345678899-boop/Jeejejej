package com.example

import com.example.data.PpCategory
import com.example.data.ProfilePhotoBank
import com.example.data.TotpHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun totpHelper_extractsCodeCorrectly() {
        assertEquals("123456", TotpHelper.extractCode("Your Facebook code is fb-123456"))
        assertEquals("654321", TotpHelper.extractCode("Code: 654 321"))
    }

    @Test
    fun totpHelper_generatesSixDigitCode() {
        val code = TotpHelper.generateTOTP("JBSWY3DPEHPK3PXP")
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
    }

    @Test
    fun profilePhotoBank_has40000UniqueDesignsPerCategory() {
        for (cat in PpCategory.entries) {
            val seen = HashSet<Int>(cat.totalCount)
            for (i in 0 until cat.totalCount) {
                val p = ProfilePhotoBank.permute40k(i, cat)
                assertTrue("Out of bounds for $cat at $i: $p", p in 0 until cat.totalCount)
                seen.add(p)
            }
            assertEquals("Duplicate indices found for $cat", cat.totalCount, seen.size)
            assertNotEquals(
                ProfilePhotoBank.permute40k(0, cat),
                ProfilePhotoBank.permute40k(1, cat)
            )
        }
    }
}
