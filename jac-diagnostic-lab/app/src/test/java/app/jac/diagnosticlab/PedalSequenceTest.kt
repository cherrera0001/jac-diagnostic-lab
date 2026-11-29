package app.jac.diagnosticlab

import app.jac.diagnosticlab.analysis.HealthStatus
import app.jac.diagnosticlab.dynamic.GuidedTests
import app.jac.diagnosticlab.dynamic.PedalSequence
import app.jac.diagnosticlab.dynamic.PedalTrackAnalysis
import app.jac.diagnosticlab.dynamic.TraceFrame
import app.jac.diagnosticlab.security.ObdCommandPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC-036 R1-R3. Datos reales: JAC T8 2023, sesión de PC del 2026-11-28 (ralentí, pedal D 19,6 % / E 9,8 %). */
class PedalSequenceTest {
    @Test fun sequenceLastsAboutTwoMinutesAndEndsQuiet() {
        assertEquals(109_000L, PedalSequence.totalMs)
        assertNull(PedalSequence.cue(PedalSequence.totalMs))
        assertFalse(PedalSequence.step(PedalSequence.totalMs - 1)!!.urgent)
    }

    @Test fun actionStepsAreUrgentAndReleaseStepsAreNot() {
        assertFalse(PedalSequence.step(0)!!.urgent)               // preparación
        assertTrue(PedalSequence.step(5_000)!!.urgent)            // pisar freno 1
        assertTrue(PedalSequence.step(5_000)!!.text.contains("FRENO"))
        assertFalse(PedalSequence.step(9_000)!!.urgent)           // soltar freno 1
        val embrague = PedalSequence.steps.first { it.text.contains("EMBRAGUE") }
        assertTrue(embrague.urgent)
        assertEquals(5 + 3 + 3, PedalSequence.steps.count { it.urgent })
    }

    @Test fun pedalsTestIsInTheCatalogAndNeedsOneMultiPidRequest() {
        val t = GuidedTests.byId(PedalSequence.ID)
        assertTrue(t.pids.size <= 6)
        assertEquals(PedalSequence.totalMs, t.durationMs)
        // la petición multi-PID que usa la prueba debe estar permitida por la política
        val cmd = "01" + t.pids.joinToString("") { "%02X".format(it) }
        assertEquals(ObdCommandPolicy.Decision.ALLOW, ObdCommandPolicy.evaluate(cmd).decision)
    }

    private fun frames(vararg de: Triple<Long, Double, Double>) =
        de.map { (t, d, e) -> TraceFrame(t, mapOf(GuidedTests.PEDAL to d, GuidedTests.PEDAL_E to e)) }

    @Test fun dropoutsOfTrackEAreCountedNotHidden() {
        // 4 muestras normales y 2 caídas de E a 0 con D normal (como en la unidad real)
        val fr = frames(
            Triple(0, 19.6, 9.8), Triple(170, 19.6, 0.0), Triple(340, 19.6, 9.8),
            Triple(510, 19.6, 9.8), Triple(680, 19.6, 0.0), Triple(850, 19.6, 9.8),
        )
        val d = PedalTrackAnalysis.dropouts(fr)
        assertEquals(2, d.count)
        assertEquals(6, d.samples)
        // la relación D/E las deja fuera y la métrica las informa aparte
        assertEquals(4, PedalTrackAnalysis.ratios(fr).size)
        val m = PedalTrackAnalysis.metrics(fr).first()
        assertEquals(2.0, m.value!!, 0.0)
        assertEquals(HealthStatus.ATTENTION, m.status)
        assertTrue(m.note.contains("No concluyente"))
    }

    @Test fun cleanCaptureHasNoDropoutAttention() {
        val fr = frames(Triple(0, 19.6, 9.8), Triple(100, 36.9, 18.8), Triple(200, 19.6, 9.8))
        val m = PedalTrackAnalysis.metrics(fr).first()
        assertEquals(0.0, m.value!!, 0.0)
        assertEquals(HealthStatus.OK, m.status)
    }

    @Test fun bothTracksAtZeroIsNotADropout() {
        val fr = frames(Triple(0, 0.0, 0.0), Triple(100, 19.6, 9.8))
        assertEquals(0, PedalTrackAnalysis.dropouts(fr).count)
    }

    @Test fun regularDropoutsReportTheMedianInterval() {
        // caídas cada 1,25 s como en la captura real
        val fr = (0 until 60).map { i ->
            TraceFrame(i * 250L, mapOf(GuidedTests.PEDAL to 19.6, GuidedTests.PEDAL_E to if (i % 5 == 2) 0.0 else 9.8))
        }
        val d = PedalTrackAnalysis.dropouts(fr)
        assertTrue(d.count >= 10)
        assertEquals(1250L, d.medianIntervalMs)
    }

    @Test fun analyzeProducesAResultWithTheDropoutMetric() {
        val fr = (0 until 40).map { i ->
            TraceFrame(i * 170L, mapOf(GuidedTests.RPM to 780.0, GuidedTests.PEDAL to 19.6,
                GuidedTests.PEDAL_E to if (i % 12 == 3) 0.0 else 9.8, GuidedTests.VOLT to 14.3))
        }
        val r = GuidedTests.analyze(GuidedTests.byId(PedalSequence.ID), fr)
        assertNotNull(r.metrics.firstOrNull { it.name.startsWith("Caídas de la pista E") })
        assertTrue(r.events.any { it.kind == "PISTA E A 0" })
        assertTrue(r.summary.contains("No concluyente"))
    }
}
