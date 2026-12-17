package com.orderpackager.utils

import com.orderpackager.data.db.entity.OrderPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportCompositionTest {

    @Test
    fun `composition remains linked to cyclic list client name`() {
        val positions = listOf(
            OrderPosition(
                id = 1,
                orderId = 10,
                cyclicItemId = 101,
                cyclicItemName = "Garcia",
                weightKg = 2.5f,
                otherText = "coats\nshirts"
            ),
            OrderPosition(
                id = 2,
                orderId = 10,
                cyclicItemId = 102,
                cyclicItemName = "Lopez",
                weightKg = 1.25f,
                otherText = "shoes"
            )
        )

        val rows = ShareHelper.cyclicClientCompositions(
            positions + positions.last().copy(id = 3, cyclicItemId = 103, weightKg = 0f),
            formatWeight = { "%.2f kg".format(java.util.Locale.US, it) },
            formatLine = { name, contents -> "$name: $contents" },
            compositionText = { it.otherText }
        )

        assertEquals(listOf(
            "Garcia — 2.50 kg: \ncoats\nshirts",
            "Lopez — 1.25 kg: \nshoes",
            "Lopez — 0.00 kg: \nshoes"
        ), rows)
    }
}
