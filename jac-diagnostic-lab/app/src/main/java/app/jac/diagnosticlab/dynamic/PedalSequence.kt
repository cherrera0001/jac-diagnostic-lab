package app.jac.diagnosticlab.dynamic

import app.jac.diagnosticlab.analysis.HealthStatus
import java.util.Locale

/** SPEC-036 R1/R2: secuencia guiada de pedales con avisos temporizados. */
object PedalSequence {
    const val ID = "PEDALS"

    data class Step(val text: String, val durationMs: Long, val urgent: Boolean)

    private const val S = 1000L

    val steps: List<Step> = buildList {
        add(Step("Prepárese: motor en ralentí, pies fuera de los pedales.", 5 * S, false))
        repeat(5) { i ->
            add(Step("¡PISE EL FRENO a fondo! (${i + 1}/5)", 4 * S, true))
            add(Step("Suelte el freno. (${i + 1}/5)", 4 * S, false))
        }
        repeat(3) { i ->
            add(Step("¡PISE EL EMBRAGUE a fondo! (${i + 1}/3)", 4 * S, true))
            add(Step("Suelte el embrague. (${i + 1}/3)", 4 * S, false))
        }
        repeat(3) { i ->
            add(Step("¡ACELERE suave hasta ~2000 rpm! (${i + 1}/3)", 5 * S, true))
            add(Step("Suelte el acelerador. (${i + 1}/3)", 5 * S, false))
        }
        add(Step("Quieto: no toque ningún pedal.", 10 * S, false))
    }

    val totalMs: Long = steps.sumOf { it.durationMs }

    /** Aviso vigente en [elapsedMs]; `null` al terminar la secuencia. */
    fun step(elapsedMs: Long): Step? {
        var t = elapsedMs
        for (s in steps) {
            if (t < s.durationMs) return s
            t -= s.durationMs
        }
        return null
    }

    fun cue(elapsedMs: Long): String? = step(elapsedMs)?.text
}

/** SPEC-036 R3: coherencia de las pistas D/E del pedal y caídas de E a 0. */
object PedalTrackAnalysis {
    data class Dropouts(val count: Int, val samples: Int, val shareOfSamples: Double, val medianIntervalMs: Long?, val atMs: List<Long>)

    /**
     * Caída = pista E en 0 % mientras D está en su valor de reposo o por encima (D no puede estar a 0:
     * si D también es 0 es un pedal sin señal, otro caso). [restD] es el mínimo de D de la captura.
     */
    fun dropouts(frames: List<TraceFrame>, dKey: String = GuidedTests.PEDAL, eKey: String = GuidedTests.PEDAL_E): Dropouts {
        val both = frames.filter { it.values[dKey] != null && it.values[eKey] != null }
        val restD = both.minOfOrNull { it.values.getValue(dKey) }
        val hits = both.filter { f -> val d = f.values.getValue(dKey); f.values.getValue(eKey) == 0.0 && d > 0.0 && restD != null && d >= restD }
            .map { it.atMs }
        val gaps = hits.zipWithNext { a, b -> b - a }.sorted()
        val median = if (gaps.size >= 4) gaps[gaps.size / 2] else null
        return Dropouts(hits.size, both.size, if (both.isEmpty()) 0.0 else hits.size.toDouble() / both.size, median, hits)
    }

    /** Relación D/E sin las caídas (E > 1): no debe esconder las caídas, que se informan aparte. */
    fun ratios(frames: List<TraceFrame>, dKey: String = GuidedTests.PEDAL, eKey: String = GuidedTests.PEDAL_E): List<Double> =
        frames.mapNotNull { f ->
            val d = f.values[dKey]; val e = f.values[eKey]
            if (d != null && e != null && e > 1) d / e else null
        }

    fun metrics(frames: List<TraceFrame>): List<TestMetric> {
        val dr = dropouts(frames)
        if (dr.samples == 0) return listOf(TestMetric("Caídas de la pista E a 0", null, "", HealthStatus.NO_DATA, "Sin lecturas de pedal D y E."))
        val pct = dr.shareOfSamples * 100
        val note = buildString {
            append("%d de %d muestras (%.1f %%) con la pista E en 0 y D normal. ".format(Locale.ROOT, dr.count, dr.samples, pct))
            dr.medianIntervalMs?.let { append("Intervalo mediano %.2f s (si es regular apunta a una tarea periódica de la ECU o del bus, no a un fallo al azar). ".format(Locale.ROOT, it / 1000.0)) }
            append("No concluyente: no se atribuye el corte a este dato; falta medir el interruptor de freno.")
        }
        return listOf(TestMetric("Caídas de la pista E a 0", dr.count.toDouble(), "", if (pct >= 1.0) HealthStatus.ATTENTION else HealthStatus.OK, note))
    }

    fun events(frames: List<TraceFrame>): List<TraceEvent> =
        dropouts(frames).atMs.map { TraceEvent(it, "PISTA E A 0", "Pista E del pedal en 0 % con D normal (no concluyente).") }
}
