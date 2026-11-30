package app.jac.diagnosticlab

import app.jac.diagnosticlab.elm.Exchange
import app.jac.diagnosticlab.elm.ObdFrame
import app.jac.diagnosticlab.elm.ResponseKind
import app.jac.diagnosticlab.obd.Mode06Decoder
import app.jac.diagnosticlab.obd.Mode06Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC-037 R1–R3 — estados Mode 06. */
class Mode06IntegrityTest {

    private fun exchange(bytes: List<Int>, truncated: Boolean = false): Exchange {
        val raw = bytes.joinToString(" ") { "%02X".format(it) }
        return Exchange(
            0, "0685", raw, ResponseKind.OBD_DATA, "", true, 0,
            listOf(ObdFrame("7E8", bytes, true, raw, truncated = truncated)),
        )
    }

    @Test
    fun unknownUasidIsNotVehicleFault() {
        // MID 96 TID 00 UASID EE (desconocido) value/min/max = 1/0/2
        val bytes = listOf(0x46, 0x96, 0x00, 0xEE, 0x00, 0x01, 0x00, 0x00, 0x00, 0x02)
        val r = Mode06Decoder.decode(exchange(bytes)).single()
        assertEquals(Mode06Status.UNKNOWN_UNIT, r.status)
        assertFalse(r.status.isVehicleFaultCandidate)
        assertTrue(r.status.isDataQualityIssue)
        assertFalse(r.passed)
        assertFalse(r.unitKnown)
    }

    @Test
    fun invertedLimitsAreInvalidRangeNotSwapped() {
        val status = Mode06Decoder.evaluateStatus(
            mid = 0xB2,
            uasidKnown = true,
            rawValue = 50,
            rawMin = 100,
            rawMax = 10,
        )
        assertEquals(Mode06Status.INVALID_RANGE, status)
    }

    @Test
    fun misfireCylinder7IncompatibleWithFourCylinderDiesel() {
        // MID A8 = cilindro 7 (A8-A1=7)
        val bytes = listOf(0x46, 0xA8, 0xFF, 0x24, 0x00, 0x05, 0x00, 0x00, 0x00, 0x10)
        val r = Mode06Decoder.decode(exchange(bytes), cylinderCount = 4).single()
        assertEquals(Mode06Status.INCOMPATIBLE_VEHICLE_PROFILE, r.status)
        assertTrue(r.monitorName.contains("7"))
    }

    @Test
    fun allZerosAreInsufficientEvidenceNotPassed() {
        val status = Mode06Decoder.evaluateStatus(
            mid = 0x85,
            uasidKnown = true,
            rawValue = 0,
            rawMin = 0,
            rawMax = 0,
        )
        assertEquals(Mode06Status.INSUFFICIENT_EVIDENCE, status)
        assertFalse(status.isVehicleFaultCandidate)
    }

    @Test
    fun truncatedFrameMarksQualityIssue() {
        val bytes = listOf(0x46, 0x85, 0x01, 0x1A, 0x00, 0x64, 0x00, 0x50, 0x00, 0x78)
        val r = Mode06Decoder.decode(exchange(bytes, truncated = true)).single()
        assertEquals(Mode06Status.TRUNCATED_RESPONSE, r.status)
    }

    @Test
    fun validInRangeStillPasses() {
        val bytes = listOf(0x46, 0x85, 0x01, 0x1A, 0x00, 0x64, 0x00, 0x50, 0x00, 0x78)
        val r = Mode06Decoder.decode(exchange(bytes)).single()
        assertEquals(Mode06Status.PASSED, r.status)
        assertTrue(r.passed)
    }

    @Test
    fun outOfRangeIsFailedVehicleCandidate() {
        val bytes = listOf(0x46, 0x85, 0x02, 0x1A, 0x00, 0x10, 0x00, 0x50, 0x00, 0x78)
        val r = Mode06Decoder.decode(exchange(bytes)).single()
        assertEquals(Mode06Status.FAILED, r.status)
        assertTrue(r.status.isVehicleFaultCandidate)
    }
}
