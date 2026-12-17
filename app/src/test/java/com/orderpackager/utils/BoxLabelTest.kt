package com.orderpackager.utils

import com.orderpackager.data.db.entity.OrderPosition
import com.orderpackager.ui.screen.CompletionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class BoxLabelTest {
    @Test
    fun `summary adds tare once for multiple positions`() {
        val first = OrderPosition(orderId = 1, cyclicItemId = 1, cyclicItemName = "A", weightKg = 2f)
        val state = CompletionState(positions = listOf(first, first.copy(cyclicItemId = 2, weightKg = 3f)))
        assertEquals(null, state.copy(tareText = "").tareKg)
        assertEquals(null, state.copy(tareText = "-1").tareKg)
        assertEquals(5.45f, state.copy(tareText = "0.45").totalWeight, 0.001f)
        assertEquals(5f, state.totalWeight, 0.001f)
        assertEquals(5.45f, state.copy(tareText = "0,45").totalWeight, 0.001f)
    }


    @Test
    fun `box number contains NBX date time four random digits and B suffix`() {
        val date = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 23, 15, 42, 0)
            set(Calendar.MILLISECOND, 0)
        }.time

        val boxNumber = BoxNumberGenerator.generate(date)

        assertTrue(boxNumber.matches(Regex("NBX10231542\\d{4}B")))
        assertEquals(16, boxNumber.length)
    }

    @Test
    fun `summary label matches requested content and excludes client data`() {
        val boxNumber = "NBX102315421234B"
        val zpl = PrintHelper.buildOrderSummaryZpl(
            boxNumber = boxNumber,
            batchNumber = "LOTE-77",
            totalWeightKg = 18.86f,
            boxLengthCm = 70f,
            boxWidthCm = 45f,
            boxHeightCm = 50f,
            date = "23.10.2026 15:42",
            appName = "Order Packer",
            version = "v1.13",
            developer = "Viacheslav Fitlin"
        )

        assertTrue(zpl.contains("^PW800"))
        assertTrue(zpl.contains("^LL1200"))
        assertTrue(zpl.contains("Onza España"))
        assertTrue(zpl.contains("^BCN,120,N,N,N^FD$boxNumber^FS"))
        assertTrue(zpl.contains("^FD1234B^FS"))
        assertTrue(zpl.contains("Packed in Malaga: 23.10.2026 15:42"))
        assertTrue(zpl.contains("^FO60,515^A0N,72,72^FDBatch: LOTE-77^FS"))
        assertTrue(zpl.contains("Weight total: 18.86 kg"))
        assertTrue(zpl.contains("Sizes: 70x45x50 cm"))
        assertTrue(zpl.contains("^BQN,2,9^FDLA,$boxNumber^FS"))
        assertTrue(zpl.contains("^FO315,1055^A0N,34,34^FDOrder Packer^FS"))
        assertTrue(zpl.contains("^FO315,1105^A0N,27,27^FDVersion v1.13^FS"))
        assertTrue(zpl.contains("^FO315,1145^A0N,27,27^FDViacheslav Fitlin^FS"))
        assertTrue(zpl.contains("^PQ2"))
        assertFalse(zpl.contains("^PQ1"))

        assertFalse(zpl.contains("Иванов"))
        assertFalse(zpl.contains("Фамилия"))
        assertFalse(zpl.contains("Позиций"))
        assertFalse(zpl.contains("Orders"))
        assertFalse(zpl.contains("^FO40,1100^GB720,2,2^FS"))
        assertFalse(zpl.contains("^FO40,1120"))
    }

    @Test
    fun `all printed elements fit inside 1200 dot label`() {
        val zpl = PrintHelper.buildOrderSummaryZpl(
            boxNumber = "NBX102315421234B",
            batchNumber = "LOTE-77",
            totalWeightKg = 18.86f,
            boxLengthCm = 70f,
            boxWidthCm = 45f,
            boxHeightCm = 50f,
            date = "23.10.2026 15:42",
            appName = "Order Packer",
            version = "v1.13",
            developer = "Viacheslav Fitlin"
        )

        val yCoordinates = Regex("\\^FO\\d+,(\\d+)")
            .findAll(zpl)
            .map { it.groupValues[1].toInt() }
            .toList()

        assertTrue(yCoordinates.isNotEmpty())
        assertTrue(yCoordinates.all { it in 0 until 1200 })
        assertEquals(1145, yCoordinates.maxOrNull())
    }
}
