package app.jac.diagnosticlab

import app.jac.diagnosticlab.analysis.HealthAssessment
import app.jac.diagnosticlab.analysis.HealthInput
import app.jac.diagnosticlab.analysis.HealthStatus
import app.jac.diagnosticlab.elm.Exchange
import app.jac.diagnosticlab.elm.ObdFrame
import app.jac.diagnosticlab.elm.ResponseKind
import app.jac.diagnosticlab.obd.DtcCategory
import app.jac.diagnosticlab.obd.DtcHit
import app.jac.diagnosticlab.obd.DtcReadResult
import app.jac.diagnosticlab.obd.DtcScope
import app.jac.diagnosticlab.obd.FreezeNote
import app.jac.diagnosticlab.obd.Mode06Decoder
import app.jac.diagnosticlab.obd.Mode06Status
import app.jac.diagnosticlab.obd.PidCatalog
import app.jac.diagnosticlab.report.WorkshopInput
import app.jac.diagnosticlab.report.WorkshopReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * Fixture case-2026-11-30 (SPEC-037): conclusión sin causa raíz;
 * Mode 06 anómalos no cuentan como avería mecánica confirmada.
 */
class Case20261130FixtureTest {

    private fun fixtureText(): String {
        val stream = checkNotNull(javaClass.classLoader!!.getResourceAsStream("fixtures/case-2026-11-30/summary.json"))
        return stream.bufferedReader().readText()
    }

    private fun mode06Exchange(bytes: List<Int>): Exchange {
        val raw = bytes.joinToString(" ") { "%02X".format(it) }
        return Exchange(
            0, "06", raw, ResponseKind.OBD_DATA, "", true, 0,
            listOf(ObdFrame("7E8", bytes, true, raw)),
        )
    }

    @Test
    fun fixtureAnomalousMode06AreNotVehicleFaults() {
        val a8 = listOf(0x46, 0xA8, 0xFF, 0x24, 0x00, 0x05, 0x00, 0x00, 0x00, 0x10)
        val unknown = listOf(0x46, 0x96, 0x00, 0xEE, 0x00, 0x01, 0x00, 0x00, 0x00, 0x02)
        val inverted = listOf(0x46, 0xB2, 0x01, 0x1A, 0x00, 0x32, 0x00, 0x64, 0x00, 0x0A)
        val zeros = listOf(0x46, 0x85, 0x01, 0x1A, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        val separate = listOf(
            Mode06Decoder.decode(mode06Exchange(a8)).single(),
            Mode06Decoder.decode(mode06Exchange(unknown)).single(),
            Mode06Decoder.decode(mode06Exchange(inverted)).single(),
            Mode06Decoder.decode(mode06Exchange(zeros)).single(),
        )
        assertEquals(Mode06Status.INCOMPATIBLE_VEHICLE_PROFILE, separate[0].status)
        assertEquals(Mode06Status.UNKNOWN_UNIT, separate[1].status)
        assertEquals(Mode06Status.INVALID_RANGE, separate[2].status)
        assertEquals(Mode06Status.INSUFFICIENT_EVIDENCE, separate[3].status)
        assertTrue(separate.none { it.status.isVehicleFaultCandidate })

        val health = HealthAssessment.evaluate(
            HealthInput(
                values = mapOf("0C" to 1382.0, "0D" to 27.0, "42" to 14.37, "05" to 59.0),
                storedDtcs = listOf("P0579", "P2299"),
                pendingDtcs = listOf("P0579"),
                mode06 = separate,
                adapterVoltage = 14.2,
            ),
        )
        assertTrue(
            health.none { it.system == "Autopruebas" && it.status == HealthStatus.CHECK },
        )
        assertTrue(health.any { it.title.contains("Calidad Mode 06") || it.title.contains("no evaluables") })
    }

    @Test
    fun fixtureConclusionMatchesPromptWithoutRootCause() {
        val raw = fixtureText()
        assertTrue(raw.contains("\"pdf_30_nov\": \"MISSING\""))
        assertTrue(raw.contains("SYNTHETIC_FROM_PROMPT"))
        assertTrue(raw.contains("compatible con un conflicto"))
        assertTrue(raw.contains("No existe confirmación de causa raíz"))
        assertTrue(raw.contains("comunicación") && raw.contains("inválidos"))

        val p0579 = DtcHit("P0579", 0x05, 0x79, DtcScope.GENERIC, "SAE", "7E8", DtcCategory.STORED)
        val p2299 = DtcHit("P2299", 0x22, 0x99, DtcScope.GENERIC, "SAE", "7E8", DtcCategory.STORED)
        val dtcs = listOf(
            DtcReadResult(DtcCategory.STORED, ResponseKind.OBD_DATA, listOf(p0579, p2299), false, "", ""),
            DtcReadResult(DtcCategory.PENDING, ResponseKind.OBD_DATA, listOf(p0579), false, "", ""),
        )
        // PidCatalog.decode espera solo bytes de datos (sin el byte PID).
        val signals = PidCatalog.decode(0x0C, listOf(0x56, 0x99)) +
            PidCatalog.decode(0x0D, listOf(0x1B)) +
            PidCatalog.decode(0x31, listOf(0x03, 0x9A)) +
            PidCatalog.decode(0x42, listOf(0x39, 0x70))
        val mode06 = listOf(
            Mode06Decoder.decode(
                mode06Exchange(listOf(0x46, 0xA8, 0xFF, 0x24, 0x00, 0x05, 0x00, 0x00, 0x00, 0x10)),
            ).single(),
            Mode06Decoder.decode(
                mode06Exchange(listOf(0x46, 0x96, 0x00, 0xEE, 0x00, 0x01, 0x00, 0x00, 0x00, 0x02)),
            ).single(),
        )
        val linkBad = Exchange(0, "010C", "UNABLE TO CONNECT", ResponseKind.UNABLE_TO_CONNECT, "", true, 5000)
        val input = WorkshopInput(
            appVersion = "v1.22.0 (43)",
            sessionId = "case-2026-11-30",
            generatedAtMs = 0,
            declaredModel = "JAC T8",
            declaredYear = "2023",
            vin = null,
            protocol = "6",
            adapterId = "ELM327",
            adapterVoltage = "14.2V",
            scanAtMs = 1_000,
            dtcs = dtcs,
            freezeNotes = listOf(FreezeNote("7E8054202000579", "P0579", "")),
            freezeValues = emptyList(),
            signals = signals,
            rawByPid = emptyMap(),
            supportedPids = setOf(0x0C, 0x0D, 0x31, 0x42),
            readiness = null,
            readinessCycle = null,
            mode06 = mode06,
            vehicleInfo = null,
            ecuIdentification = emptyList(),
            profile = null,
            health = emptyList(),
            exchanges = listOf(linkBad),
            errors = emptyList(),
        )
        val text = WorkshopReport.build(input, ZoneId.of("UTC")).lines.joinToString("\n")
        assertTrue(text.contains("P0579"))
        assertTrue(text.contains("P2299"))
        assertTrue(text.contains("H01") || text.contains("Diferencial"))
        assertFalse(text.contains("la falla es persistente"))
        assertTrue(
            text.contains("No se dispone necesariamente de evidencia") ||
                text.contains("códigos almacenados después del último borrado"),
        )
        val hRows = WorkshopReport.differentialH01H12Rows(input)
        assertEquals(12, hRows.size)
        assertTrue(hRows.any { it[0] == "H07" && it[2].contains("P0579") })
        assertTrue(hRows.any { it[0] == "H12" })

        val diff = WorkshopReport.buildDifferentialDiagnosis(input)
        val blob = (diff.observedFacts + listOf(diff.torqueCutHypothesis, diff.engineStallHypothesis)).joinToString("\n")
        assertTrue(blob.contains("P0579") || blob.contains("P2299") || text.contains("freno"))
        assertTrue(blob.contains("NO CAUSA RAÍZ CONFIRMADA"))
        assertFalse(blob.contains("[CAUSA RAÍZ CONFIRMADA]"))
        assertTrue(diff.recommendCriticalSet)
    }
}
