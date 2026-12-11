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
            composition = "Clothes, Shoes",
            compositionTitle = "Contents:",
            date = "11.12.2026 10:30",
            appInfo = "Order Packer v1.24 - Viacheslav Fitlin"
        )

        assertTrue(zpl.contains("^FDWeight: 3.25 kg^FS"))
        assertTrue(zpl.contains("^FDContents:^FS"))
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

        assertTrue(zpl.contains("^FB720,6,8,L,0^FD$composition^FS"))
        assertTrue(zpl.contains("fragile household items"))
        assertFalse(zpl.contains("^FO40,360^GB"))
        assertTrue(zpl.contains("^FO40,590^GB"))
    }
}
