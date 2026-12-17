package com.orderpackager.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionLabelTest {
    @Test
    fun `position label uses supplied localized captions`() {
        val zpl = PrintHelper.buildZpl(
            name = "Position 12",
            weightText = "Weight: 3.25 kg",
            composition = "Clothes, jackets\nShoes",
            compositionTitle = "Contents:",
            date = "11.12.2026 10:30",
            appInfo = "Order Packer v1.24 - Viacheslav Fitlin"
        )

        assertTrue(zpl.contains("^FDWeight: 3.25 kg^FS"))
        assertTrue(zpl.contains("^FDContents:^FS"))
        assertTrue(zpl.contains("^FO40,290^A0N,28,21^FDClothes, jackets^FS"))
        assertTrue(zpl.contains("^FO40,324^A0N,28,21^FDShoes^FS"))
        assertFalse(zpl.contains("Вес:"))
        assertFalse(zpl.contains("Состав:"))
    }

    @Test
    fun `long composition is printed in a multiline field without fifty character truncation`() {
        val composition =
            "Clothes, Shoes, Cosmetics, Accessories, Bag, Other: fragile household items"
        val zpl = PrintHelper.buildZpl(
            name = "Position 12",
            weightText = "Weight: 3.25 kg",
            composition = composition,
            compositionTitle = "Contents:",
            date = "11.12.2026 10:30",
            appInfo = "Order Packer v1.24 - Viacheslav Fitlin"
        )

        val printed = zpl.lines().filter { it.contains("^A0N,28,21^FD") }
            .joinToString(" ") { it.substringAfter("^FD").substringBefore("^FS") }
        assertTrue(printed == composition)
        assertTrue(zpl.contains("^FO40,990^GB"))
    }

    @Test
    fun `extra items continue on a numbered label`() {
        val contents = (1..21).joinToString("\n") { "Product number $it" }
        val zpl = PrintHelper.buildZpl("A", "3 kg", contents, "Contents", "Date", "App")
        assertTrue(zpl.contains("^FDContents 1/2^FS"))
        assertTrue(zpl.contains("^FDContents 2/2^FS"))
        assertTrue(zpl.contains("^FO40,290^A0N,28,21^FDProduct number 21^FS"))
    }
}
