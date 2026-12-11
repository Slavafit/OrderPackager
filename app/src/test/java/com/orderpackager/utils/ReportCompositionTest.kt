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
                otherText = "coats"
            ),
            OrderPosition(
                id = 2,
                orderId = 10,
                cyclicItemId = 102,
                cyclicItemName = "Lopez",
                otherText = "shoes"
            )
        )

        val rows = ShareHelper.cyclicClientCompositions(positions) { it.otherText }

        assertEquals(listOf("Garcia" to "coats", "Lopez" to "shoes"), rows)
    }
}
