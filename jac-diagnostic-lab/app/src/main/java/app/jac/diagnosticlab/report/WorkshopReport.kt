package app.jac.diagnosticlab.report

import app.jac.diagnosticlab.analysis.HealthItem
import app.jac.diagnosticlab.analysis.HealthStatus
import app.jac.diagnosticlab.dynamic.GuidedTests
import app.jac.diagnosticlab.bt.LinkOutage
import app.jac.diagnosticlab.dynamic.TestResult
import app.jac.diagnosticlab.dynamic.TraceFrame
import app.jac.diagnosticlab.elm.Exchange
import app.jac.diagnosticlab.elm.ResponseKind
import app.jac.diagnosticlab.evidence.ManualInspection
import app.jac.diagnosticlab.evidence.ReadingReportDocument
import app.jac.diagnosticlab.evidence.sha256Hex
import app.jac.diagnosticlab.profile.JacT8Catalog
import app.jac.diagnosticlab.obd.DtcCategory
import app.jac.diagnosticlab.obd.DtcReadResult
import app.jac.diagnosticlab.obd.FreezeNote
import app.jac.diagnosticlab.obd.FreezeValue
import app.jac.diagnosticlab.obd.Mode06Result
import app.jac.diagnosticlab.obd.MonitorState
import app.jac.diagnosticlab.obd.Readiness
import app.jac.diagnosticlab.obd.Signal
import app.jac.diagnosticlab.obd.VehicleInfo
import app.jac.diagnosticlab.profile.Mode09Record
import app.jac.diagnosticlab.profile.ProfileResolution
import app.jac.diagnosticlab.profile.ResolutionStatus
import app.jac.diagnosticlab.profile.VinYear
import app.jac.diagnosticlab.ui.Present
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Todo lo leído en la sesión. Se arma desde LabState; aquí no hay Android para poder probarlo. */
data class WorkshopInput(
    val appVersion: String,
    val sessionId: String,
    val generatedAtMs: Long,
    val declaredModel: String,
    val declaredYear: String,
    val vin: String?,
    val protocol: String,
    val adapterId: String,
    val adapterVoltage: String,
    val scanAtMs: Long?,
    val dtcs: List<DtcReadResult>,
    val freezeNotes: List<FreezeNote>,
    val freezeValues: List<FreezeValue>,
    val signals: List<Signal>,
    val rawByPid: Map<Int, String>,
    val supportedPids: Set<Int>,
    val readiness: Readiness?,
    val readinessCycle: Readiness?,
    val mode06: List<Mode06Result>,
    val vehicleInfo: VehicleInfo?,
    val ecuIdentification: List<Mode09Record>,
    val profile: ProfileResolution?,
    val health: List<HealthItem>,
    val exchanges: List<Exchange>,
    val errors: List<String>,
    val tests: List<TestResult> = emptyList(),
    val catalogVersion: String = JacT8Catalog.v1.version,
    val manualInspection: ManualInspection? = null,
    /** SPEC-035: muestras de la última captura (cronología y gráficos), cortes de enlace y relato del conductor. */
    val traceFrames: List<TraceFrame> = emptyList(),
    val linkOutages: List<LinkOutage> = emptyList(),
    val narrative: DriverNarrative? = null,
)

/* ───────── Documento estructurado: lo dibuja WorkshopPdf y se aplana a texto para la huella ───────── */

enum class Tone { CHECK, ATTENTION, OK, INFO, MUTED }

sealed interface Block
data class Para(val text: String, val tone: Tone? = null, val bold: Boolean = false) : Block
data class KeyValues(val rows: List<Pair<String, String>>) : Block
data class Table(val headers: List<String>, val weights: List<Float>, val rows: List<List<String>>, val tones: List<Tone?> = emptyList()) : Block
data class Finding(val tone: Tone, val label: String, val title: String, val detail: String)
data class Findings(val items: List<Finding>) : Block
data class Steps(val title: String, val items: List<String>) : Block
data class ChartSeries(val name: String, val unit: String, val points: List<Pair<Float, Float>>)
data class Chart(val title: String, val series: List<ChartSeries>) : Block
data class Section(val number: Int, val title: String, val blocks: List<Block>)
data class SummaryBox(val verdict: String, val tone: Tone, val counts: List<Pair<String, Tone>>, val codes: List<Pair<String, Tone>>, val lines: List<String>)
data class WorkshopDoc(
    val title: String,
    val subtitle: String,
    val meta: List<Pair<String, String>>,
    val summary: SummaryBox,
    val sections: List<Section>,
    val footer: String,
) {
    fun toLines(): List<String> = buildList {
        add(title); add(subtitle)
        meta.forEach { add("${it.first}: ${it.second}") }
        add(summary.verdict); summary.lines.forEach { add(it) }
        sections.forEach { s ->
            add(""); add("${s.number}. ${s.title}")
            s.blocks.forEach { b ->
                when (b) {
                    is Para -> add(b.text)
                    is KeyValues -> b.rows.forEach { add("${it.first}: ${it.second}") }
                    is Table -> { add(b.headers.joinToString(" | ")); b.rows.forEach { add(it.joinToString(" | ")) } }
                    is Findings -> b.items.forEach { add("• ${it.label} ${it.title}. ${it.detail}") }
                    is Steps -> { add(b.title); b.items.forEachIndexed { i, t -> add("  ${i + 1}. $t") } }
                    is Chart -> { add("Gráfico: ${b.title}"); b.series.forEach { sr -> add("  ${sr.name} (${sr.unit}): ${sr.points.size} puntos" + (sr.points.minOfOrNull { it.second }?.let { mn -> " · mín ${"%.1f".format(Locale.ROOT, mn)} · máx ${"%.1f".format(Locale.ROOT, sr.points.maxOf { it.second })}" } ?: "")) } }
                }
            }
        }
    }
}

/** Qué verificar por código. Texto genérico (definición SAE J2012 + práctica de taller), no procedimiento JAC. */
data class DtcHint(val meaning: String, val related: List<Int>, val checks: List<String>)

/**
 * SPEC-034 R11 — Diagnóstico diferencial que separa estrictamente hechos observables de hipótesis
 * (corte de torque/potencia vs. apagado total de motor) y evalúa si recomendar el Set Crítico de 8 PIDs.
 */
data class DifferentialDiagnosis(
    val observedFacts: List<String>,
    val torqueCutHypothesis: String,
    val engineStallHypothesis: String,
    val recommendCriticalSet: Boolean,
    val criticalSetReasons: List<String>,
)

object WorkshopReport {
    const val SCOPE_NOTE = "Verificación genérica según la definición pública SAE J2012/J1979 y práctica de taller. " +
        "El procedimiento, los valores nominales y el torque son del manual de taller JAC, que no es público (research/gaps.md G-01)."

    private val rail = DtcHint("Presión de riel fuera de lo comandado.", listOf(0x23, 0x59, 0x6D, 0x0C, 0x04), listOf(
        "Con escáner de marca comparar presión de riel real contra deseada en ralentí y a 2500 rpm.",
        "Revisar filtro de combustible, aire en la línea de baja presión y bomba de cebado.",
        "Revisar sensor de presión de riel y su conector (pines, humedad, corrosión).",
        "Prueba de retorno de inyectores según procedimiento de marca.",
    ))
    private val maf = DtcHint("Señal de flujo de aire incoherente.", listOf(0x10, 0x66, 0x0B, 0x0F, 0x0C), listOf(
        "Filtro de aire y ducto entre MAF y turbo: fugas, abrazaderas, roturas.",
        "Conector del MAF; comparar flujo en ralentí caliente con el valor del manual.",
    ))
    private val boost = DtcHint("Presión de sobrealimentación fuera de lo comandado.", listOf(0x0B, 0x70, 0x33, 0x0C, 0x04), listOf(
        "Mangueras de presión del turbo e intercooler: fugas audibles o aceite en uniones.",
        "Actuador del turbo (geometría variable o wastegate) y su mando.",
        "Sensor MAP y su manguera; con motor apagado MAP ≈ presión barométrica (PID 33).",
    ))
    private val coolant = DtcHint("Temperatura de motor fuera de lo esperado.", listOf(0x05, 0x67, 0x0C, 0x46), listOf(
        "Comparar PID 05 con un termómetro en la salida del termostato.",
        "Termostato: tiempo hasta llegar a temperatura de trabajo (prueba «Calentamiento»).",
        "Sensor ECT y su conector.",
    ))
    private val position = DtcHint("Señal de giro del motor perdida o incoherente.", listOf(0x0C, 0x0D), listOf(
        "Sensor y rueda fónica: distancia, limalla, daño.",
        "Conector y cableado hasta la ECU; osciloscopio si es posible.",
    ))
    private val glow = DtcHint("Circuito de precalentamiento.", listOf(0x05, 0x42), listOf(
        "Medir resistencia de cada bujía incandescente.",
        "Relé o módulo de precalentamiento, fusible y alimentación.",
    ))
    private val egr = DtcHint("EGR no sigue lo comandado.", listOf(0x2C, 0x2D, 0x69, 0x10), listOf(
        "Válvula EGR: carbonilla, movimiento libre, conector.",
        "Comparar EGR comandada contra real (PID 69).",
    ))
    private val dpf = DtcHint("Filtro de partículas o su sensor.", listOf(0x7A, 0x7C, 0x8B, 0x78), listOf(
        "Sensor de presión diferencial del DPF y sus dos mangueras: rotas, invertidas o tapadas.",
        "Nivel de hollín y kilómetros desde la última regeneración (escáner de marca).",
        "Regeneración forzada solo con el procedimiento de marca. Esta app no la ejecuta.",
    ))
    private val speed = DtcHint("Señal de velocidad.", listOf(0x0D, 0x0C), listOf("Sensor de velocidad, cableado y señal del ABS si comparte el dato."))
    private val voltage = DtcHint("Tensión del sistema fuera de rango.", listOf(0x42), listOf(
        "Medir batería con multímetro (motor apagado y en marcha). El valor del adaptador no sirve como medición.",
        "Alternador, masas del motor y chasis, bornes.",
    ))
    private val brake = DtcHint(
        "P0579 (definición genérica SAE J2012): circuito de entrada A del mando multifunción de control crucero, rango/rendimiento — " +
            "no atribuye sola el interruptor de freno sin calibración JAC. P2299: posición incompatible freno/acelerador. " +
            "La evidencia OBD genérica es compatible con un conflicto de pedales, crucero o limitación electrónica de par; " +
            "no confirma causa raíz. Ver diferencial H01–H12.",
        listOf(0x49, 0x4A, 0x0C, 0x0D, 0x04, 0x61),
        listOf(
            "H01/H02: luces de freno e interruptor (ajuste, tope de goma) con multímetro — no hay PID de freno.",
            "H03: conector y cableado del interruptor (humedad, pines).",
            "H04: pistas APP D/E (PID 49/4A) en prueba «Pedales» / freno contra acelerador.",
            "H05: referencia 5 V y masas de sensores.",
            "H07: mando de crucero en el volante (si existe).",
            "H08: no provocar el corte en vía pública (SAFE-001).",
            "H12: descartar error de adaptador/parser si hay PARTIAL/UNABLE_TO_CONNECT en la sesión.",
        ),
    )
    private val pedal = DtcHint("Pistas del pedal del acelerador no coinciden.", listOf(0x49, 0x4A, 0x11), listOf(
        "Dos pistas del pedal: medir tensión de cada una en reposo y a fondo.",
        "Conector del pedal y masa de referencia.",
    ))
    private val injector = DtcHint("Circuito del inyector.", listOf(0x0C, 0x23), listOf(
        "Circuito del inyector: resistencia, cableado, conector.",
        "Balance de cilindros con escáner de marca.",
    ))
    private val ecu = DtcHint("Falla interna o de alimentación de la ECU.", listOf(0x42), listOf("Alimentación y masas de la ECU. Diagnóstico de marca antes de cambiar o reprogramar."))

    val hints: Map<String, DtcHint> = buildMap {
        listOf("P0087", "P0088", "P0093", "P0190").forEach { put(it, rail) }
        listOf("P0101", "P0102", "P0103").forEach { put(it, maf) }
        listOf("P0106", "P0234", "P0299", "P2263").forEach { put(it, boost) }
        listOf("P0115", "P0128").forEach { put(it, coolant) }
        listOf("P0335", "P0340").forEach { put(it, position) }
        listOf("P0380", "P0670").forEach { put(it, glow) }
        listOf("P0400", "P0401", "P0403").forEach { put(it, egr) }
        listOf("P0471", "P2002", "P242F", "P2452", "P2453", "P2463").forEach { put(it, dpf) }
        put("P0500", speed)
        listOf("P0562", "P0563").forEach { put(it, voltage) }
        listOf("P0571", "P0579", "P2299").forEach { put(it, brake) }
        listOf("P2135", "P2138").forEach { put(it, pedal) }
        listOf("P0201", "P0202", "P0203", "P0204").forEach { put(it, injector) }
        put("P0606", ecu)
    }

    /** Lo que falta leer para que el informe esté completo. Vacío = se puede generar. */
    fun missing(i: WorkshopInput): List<String> = buildList {
        if (i.scanAtMs == null) add("Escaneo completo (todos los PID, monitores, Mode 06 y Mode 09)")
        DtcCategory.entries.forEach { c -> if (i.dtcs.none { it.category == c }) add("Códigos ${plural(c)}") }
        if (i.ecuIdentification.isEmpty()) add("Identificación de la ECU (Mode 09)")
    }

    /** Códigos únicos con todas sus categorías (un P0579 almacenado y pendiente es un solo código). */
    fun codes(i: WorkshopInput): List<Pair<String, List<DtcCategory>>> =
        i.dtcs.flatMap { r -> r.codes.map { it.code.uppercase() to r.category } }
            .groupBy({ it.first }, { it.second }).map { (c, cats) -> c to cats.distinct().sortedBy { it.ordinal } }

    /** «7F 0A 13»: la ECU rechazó el servicio. No equivale a «sin códigos». */
    fun refused(r: DtcReadResult): Boolean {
        val compact = r.raw.uppercase().replace(Regex("[^0-9A-F]"), "")
        return r.codes.isEmpty() && compact.contains("7F${sid(r.category)}")
    }

    /**
     * Algunas ECU rellenan con 0 los PID que no guardaron en el cuadro congelado. Si barométrica o
     * tensión valen 0 con el motor girando, los ceros del cuadro no son mediciones.
     */
    fun freezeZerosUnreliable(i: WorkshopInput): Boolean {
        fun v(pid: Int) = i.freezeValues.firstOrNull { it.pid == pid }?.signals?.firstOrNull()?.value
        val rpm = v(0x0C) ?: 0.0
        return rpm > 300 && (v(0x33) == 0.0 || v(0x42) == 0.0)
    }

    /**
     * SPEC-034 R11: Construye el diagnóstico diferencial separando estrictamente hechos observables
     * de hipótesis (corte de torque/potencia tipo brake override P0579/P2299 vs. apagado total de motor
     * por caída de presión de riel 0x23 o tensión ECU 0x42), y determina si recomendar el Set Crítico de 8 PIDs.
     */
    /** SPEC-037 R5 — hipótesis abiertas; ninguna es causa raíz confirmada solo por DTC. */
    fun differentialH01H12Rows(i: WorkshopInput): List<List<String>> {
        val codes = codes(i).map { it.first }.toSet()
        val hasBrakeCodes = codes.any { it == "P0579" || it == "P2299" || it == "P0571" }
        val linkBad = i.exchanges.count { it.kind.name.contains("UNABLE") || it.kind.name.contains("PARTIAL") || it.kind.name.contains("DISCONNECT") }
        val mode06Bad = i.mode06.count { it.status.isDataQualityIssue }
        fun open(favor: String, missing: String) = "ABIERTA — a favor: $favor · falta: $missing"
        fun insuf(missing: String) = "INSUFICIENTE — falta: $missing"
        return listOf(
            listOf("H01", "Interruptor pedal de freno", if (hasBrakeCodes) open("P2299/P0579 genéricos", "multímetro ON/OFF") else insuf("DTC freno/APP")),
            listOf("H02", "Desajuste / tope interruptor", if (hasBrakeCodes) open("síntoma + DTC", "inspección mecánica") else insuf("inspección")),
            listOf("H03", "Conector/cableado freno", insuf("continuidad / diagramas JAC no públicos")),
            listOf("H04", "APP pistas D/E", open("PID 49/4A si leídos", "prueba Pedales / osciloscopio")),
            listOf("H05", "Referencia 5 V y masas", insuf("multímetro en sensores")),
            listOf("H06", "Interruptor embrague", insuf("no hay PID; medir en banco")),
            listOf("H07", "Mando crucero (P0579 J2012)", if ("P0579" in codes) open("P0579 presente", "confirmación JAC") else insuf("P0579")),
            listOf("H08", "Brake override / limitación par", if (hasBrakeCodes) open("síntoma + P2299", "par 0x62 en evento") else insuf("captura crítica")),
            listOf("H09", "Presión combustible", insuf("correlacionar 0x23/0x59/0x6D con timestamps")),
            listOf("H10", "Alimentación ECU / reinicio", insuf("caída 0x42 + osciloscopio")),
            listOf("H11", "Comunicación entre módulos", if (linkBad > 0) open("$linkBad intercambios débiles", "repetir quieto") else insuf("buses propietarios")),
            listOf("H12", "Error adquisición/parser/adaptador", if (mode06Bad > 0 || linkBad > 0) open("Mode06 calidad=$mode06Bad / link=$linkBad", "repetir con enlace estable") else insuf("sesión limpia")),
        )
    }

    fun buildDifferentialDiagnosis(i: WorkshopInput): DifferentialDiagnosis {
        val codeSet = codes(i).map { it.first }.toSet()
        val byPid = i.signals.groupBy { it.pid }
        fun liveVal(pid: Int): Double? = byPid[pid]?.firstOrNull()?.value
        fun freezeVal(pid: Int): Double? = i.freezeValues.firstOrNull { it.pid == pid }?.signals?.firstOrNull()?.value
        val zerosBad = freezeZerosUnreliable(i)

        val brakeCodes = codeSet.intersect(setOf("P0579", "P2299", "P0571", "P2135", "P2138")).sorted()
        val railCodes = codeSet.intersect(setOf("P0087", "P0088", "P0093", "P0190")).sorted()
        val voltCodes = codeSet.intersect(setOf("P0562", "P0563", "P0606")).sorted()

        val rail23Live = liveVal(0x23)
        val rail23Freeze = freezeVal(0x23)?.takeUnless { zerosBad && it == 0.0 }
        val volt42Live = liveVal(0x42)
        val volt42Freeze = freezeVal(0x42)?.takeUnless { zerosBad && it == 0.0 }
        val rpmLive = liveVal(0x0C)
        val pedalDLive = liveVal(0x49)
        val torqueLive = liveVal(0x62)

        val allEvents = i.tests.flatMap { it.events }
        val torqueCutEvents = allEvents.filter {
            it.kind == "CAÍDA DE RPM CON DEMANDA" || it.kind == "CORTE DE POTENCIA" || it.kind == "CORTE POR FRENO"
        }
        val stallEvents = allEvents.filter { it.kind == "MOTOR DETENIDO" || it.kind.startsWith("CAÍDA BRUSCA") }
        val railDropEvents = allEvents.filter { it.kind == "CAÍDA PRESIÓN RIEL" }
        val voltDropEvents = allEvents.filter { it.kind == "CAÍDA DE TENSIÓN" }

        val railMinTests = i.tests.flatMap { it.metrics }.filter { it.name.startsWith("Presión riel mínima") }.mapNotNull { it.value }.minOrNull()
        val railDropObserved = railCodes.isNotEmpty() ||
            (railMinTests != null && railMinTests < 15_000.0) ||
            railDropEvents.isNotEmpty() ||
            (rail23Live != null && (rpmLive ?: 0.0) >= 500.0 && rail23Live < 15_000.0) ||
            (rail23Freeze != null && rail23Freeze < 15_000.0)
        val voltDropObserved = voltCodes.isNotEmpty() ||
            voltDropEvents.isNotEmpty() ||
            (volt42Live != null && volt42Live < 11.5) ||
            (volt42Freeze != null && volt42Freeze < 11.5)

        val facts = buildList {
            if (codeSet.isEmpty()) add("DTCs observados: ninguno en ECU de motor.")
            else add("DTCs observados: ${codeSet.sorted().joinToString(", ")}.")
            val railFact = buildList {
                rail23Live?.let { add("en vivo %.0f kPa".format(Locale.ROOT, it)) }
                rail23Freeze?.let { add("cuadro congelado %.0f kPa".format(Locale.ROOT, it)) }
            }.joinToString(" / ").ifBlank { "no capturado" }
            val voltFact = buildList {
                volt42Live?.let { add("en vivo %.2f V".format(Locale.ROOT, it)) }
                volt42Freeze?.let { add("cuadro congelado %.2f V".format(Locale.ROOT, it)) }
            }.joinToString(" / ").ifBlank { "no capturado" }
            add("Presión de riel (PID 0x23): $railFact · Tensión ECU (PID 0x42): $voltFact.")
            railMinTests?.let { add("Presión de riel mínima registrada en la captura: %.0f kPa%s.".format(Locale.ROOT, it, if (it < 15_000.0) " (por debajo de 15 000 kPa: compatible con motor detenido o en arranque)" else "")) }
            if (rpmLive != null || pedalDLive != null || torqueLive != null) {
                add("Lecturas en vivo: RPM=${rpmLive?.let { "%.0f".format(Locale.ROOT, it) } ?: "—"}, Pedal D (0x49)=${pedalDLive?.let { "%.1f%%".format(Locale.ROOT, it) } ?: "—"}, Par real (0x62)=${torqueLive?.let { "%.1f%%".format(Locale.ROOT, it) } ?: "—"}.")
            }
            if (torqueCutEvents.isNotEmpty() || stallEvents.isNotEmpty() || railDropEvents.isNotEmpty() || voltDropEvents.isNotEmpty()) {
                add("Eventos dinámicos registrados: cortes de par=${torqueCutEvents.size}, paros/caídas RPM=${stallEvents.size}, caídas riel=${railDropEvents.size}, caídas tensión=${voltDropEvents.size}.")
            }
        }

        val torqueHyp = buildString {
            append("[HIPÓTESIS — NO CAUSA RAÍZ CONFIRMADA] ")
            if (brakeCodes.isNotEmpty() || torqueCutEvents.isNotEmpty()) {
                append("Evidencia compatible con corte comandado de torque/potencia (ej. brake override ${brakeCodes.ifEmpty { listOf("P0579/P2299") }.joinToString("/")})")
                append(": la ECU reduce el par/inyección (PID 0x62 / 0x04) ante conflicto freno-acelerador (PID 0x49/0x4A) sin que necesariamente colapsen la presión de riel (0x23) ni la tensión ECU (0x42). ")
            } else {
                append("Sin códigos de conflicto freno/acelerador (P0579/P2299) ni eventos de corte de par registrados en esta sesión; ")
                append("para confirmar o descartar brake override se requiere observar pedal (0x49/0x4A) sostenido frente a caída de par (0x62) y carga (0x04) con motor girando. ")
            }
            append("No constituye causa raíz confirmada sin verificación eléctrica del interruptor de freno y pistas del pedal.")
        }

        val stallHyp = buildString {
            append("[HIPÓTESIS — NO CAUSA RAÍZ CONFIRMADA] ")
            when {
                railDropObserved && voltDropObserved ->
                    append("Evidencia compatible con apagado total de motor por pérdida combinada de presión de riel (PID 0x23 / ${railCodes.joinToString().ifBlank { "caída medida" }}) y caída de tensión ECU (PID 0x42 / ${voltCodes.joinToString().ifBlank { "caída medida" }}). ")
                railDropObserved ->
                    append("Evidencia compatible con apagado total de motor por caída de presión de riel de combustible (PID 0x23 ${railCodes.joinToString().ifBlank { "bajo umbral" }}${railMinTests?.let { ", mínima registrada %.0f kPa".format(Locale.ROOT, it) }.orEmpty()}), diferenciable de un recorte electrónico por freno porque el riel colapsa antes o junto con las RPM (0x0C). ")
                voltDropObserved ->
                    append("Evidencia compatible con apagado total de motor o reinicio de ECU por caída de tensión de alimentación (PID 0x42 ${voltCodes.joinToString().ifBlank { "< 11,5 V" }}), diferenciable de brake override por pérdida eléctrica en bornes/masas/relé principal. ")
                stallEvents.isNotEmpty() ->
                    append("Se registraron ${stallEvents.size} paro(s)/caída(s) brusca(s) de RPM sin caída confirmada de riel (0x23) ni tensión (0x42) en los datos disponibles; se requiere captura rápida sincronizada de 0x23 y 0x42 durante el evento para distinguir apagado total de recorte de par. ")
                else ->
                    append("No se observó caída de presión de riel (PID 0x23) ni de tensión ECU (PID 0x42) en esta sesión; no obstante, su ausencia en reposo no descarta un apagado total intermitente en ruta sin captura en el instante de la falla.")
            }
        }

        val linkLossKinds = setOf(
            ResponseKind.DISCONNECTED,
            ResponseKind.TIMEOUT,
            ResponseKind.UNABLE_TO_CONNECT,
            ResponseKind.CAN_ERROR,
            ResponseKind.BUS_INIT_ERROR,
            ResponseKind.STOPPED,
            ResponseKind.PARTIAL,
        )
        val reasons = buildList {
            val linkDrops = i.exchanges.count { it.kind in linkLossKinds }
            val linkErrors = i.errors.any { err ->
                val l = err.lowercase(Locale.ROOT)
                "enlace" in l || "desconect" in l || "timeout" in l || "perdido" in l || "satur" in l
            }
            if (linkDrops > 0 || linkErrors) {
                add("se detectó pérdida de enlace o fallos de comunicación OBD ($linkDrops intercambio(s) fallidos)")
            }
            val mode02Failed = i.exchanges.any { it.command.trim().startsWith("02") && it.kind != ResponseKind.OBD_DATA }
            val mode02Missing = zerosBad || mode02Failed || (codeSet.isNotEmpty() && i.freezeValues.isEmpty())
            if (mode02Missing) {
                add("existen datos no capturados o rellenados con cero en cuadro congelado (Mode 02)")
            }
        }

        return DifferentialDiagnosis(
            observedFacts = facts,
            torqueCutHypothesis = torqueHyp,
            engineStallHypothesis = stallHyp,
            recommendCriticalSet = reasons.isNotEmpty(),
            criticalSetReasons = reasons,
        )
    }

    fun buildDoc(i: WorkshopInput, zone: ZoneId = ZoneId.systemDefault()): WorkshopDoc {
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(zone)
        fun t(ms: Long) = fmt.format(Instant.ofEpochMilli(ms))
        val codes = codes(i)
        val freezeDtc = i.freezeNotes.firstNotNullOfOrNull { it.dtc }
        val zerosBad = freezeZerosUnreliable(i)
        val byPid = i.signals.groupBy { it.pid }
        fun live(pid: Int) = byPid[pid]?.let { list -> list.joinToString("; ") { show(it) + if (list.size > 1) " (${it.name})" else "" } }
        fun frozen(pid: Int) = i.freezeValues.firstOrNull { it.pid == pid }?.signals?.joinToString("; ") { s ->
            show(s) + if (zerosBad && s.value == 0.0) " (no capturado)" else ""
        }
        val runtime = byPid[0x1F]?.firstOrNull()?.value
        val cleared = byPid[0x31]?.firstOrNull()?.value
        val problems = i.health.filter { it.status == HealthStatus.CHECK }
        val warnings = i.health.filter { it.status == HealthStatus.ATTENTION }
        val incomplete = missing(i)

        val verdictTone = when { codes.isNotEmpty() || problems.isNotEmpty() -> Tone.CHECK; warnings.isNotEmpty() -> Tone.ATTENTION; else -> Tone.OK }
        val verdict = when {
            codes.isNotEmpty() -> "Requiere revisión: ${codes.size} código(s) de falla — ${codes.joinToString(", ") { it.first }}"
            problems.isNotEmpty() -> "Requiere revisión: ${problems.size} problema(s)"
            warnings.isNotEmpty() -> "Sin códigos. ${warnings.size} aviso(s) a revisar"
            else -> "Sin códigos ni hallazgos en lo que informa la ECU de motor"
        }
        val summary = SummaryBox(
            verdict = verdict,
            tone = verdictTone,
            counts = listOf("${problems.size} problema(s)" to Tone.CHECK, "${warnings.size} aviso(s)" to Tone.ATTENTION,
                "${i.health.count { it.status == HealthStatus.OK }} OK" to Tone.OK, "${i.signals.size} datos" to Tone.INFO),
            codes = codes.map { (c, cats) -> "$c ${cats.joinToString("+") { short(it) }}" to if (DtcCategory.STORED in cats) Tone.CHECK else Tone.ATTENTION },
            lines = buildList {
                add("Luz de falla (MIL): ${when (i.readiness?.milOn) { true -> "ENCENDIDA"; false -> "apagada"; null -> "sin dato" }}" +
                    (cleared?.let { " · códigos borrados hace ${it.toLong()} km" } ?: ""))
                i.vehicleInfo?.calibrationIds?.takeIf { it.isNotEmpty() }?.let { add("ECU: ${it.joinToString()} · CVN ${i.vehicleInfo.cvns.joinToString().ifBlank { "—" }}") }
                if (incomplete.isNotEmpty()) add("INCOMPLETO. Falta: ${incomplete.joinToString("; ")}")
            },
        )

        val sections = mutableListOf<Section>()
        var n = 0

        // Diagnóstico principal: lo que el mecánico necesita leer primero.
        sections += Section(++n, "Diagnóstico principal", buildList {
            if (codes.isEmpty()) {
                add(Para("La ECU de motor no tiene códigos almacenados ni pendientes.", Tone.OK, bold = true))
                add(Para("Si hay un síntoma, puede estar en otro módulo (ABS, carrocería, transmisión) que el OBD genérico no ve, o requerir escáner de marca."))
            }
            codes.groupBy { hints[it.first] }.forEach { (hint, group) ->
                add(Para(group.joinToString(" + ") { "${it.first} (${it.second.joinToString(", ") { c -> label(c) }})" }, Tone.CHECK, bold = true))
                add(Para(group.joinToString(" · ") { "${it.first}: ${Present.dtcTitle(it.first)}" }))
                if (hint != null) add(Para(hint.meaning))
                if (freezeDtc != null && group.any { it.first == freezeDtc }) {
                    val ctx = listOfNotNull(frozen(0x0D)?.let { "velocidad $it" }, frozen(0x0C), frozen(0x04)?.let { "carga $it" },
                        frozen(0x05)?.let { "refrigerante $it" }).joinToString(", ")
                    add(Para("Cuando se guardó $freezeDtc: $ctx.", Tone.INFO))
                }
                if (cleared != null && cleared < 2000) {
                    add(
                        Para(
                            "Existen códigos almacenados después del último borrado registrado hace ${cleared.toLong()} km. " +
                                "No se dispone necesariamente de evidencia que demuestre que son los mismos códigos anteriores ni que el evento sea el mismo.",
                            Tone.ATTENTION,
                        ),
                    )
                }
                if (hint != null) add(Steps("Qué revisar, en este orden", hint.checks))
                if (hint === brake) {
                    add(
                        Para(
                            "Límite del OBD genérico: el estado del interruptor de freno no es un dato estándar J1979. " +
                                "Este adaptador no puede leerlo; las pruebas guiadas solo muestran correlaciones APP/RPM/carga.",
                            Tone.MUTED,
                        ),
                    )
                    add(Para("Diferencial H01–H12 (SPEC-037)", Tone.INFO, bold = true))
                    val hRows = differentialH01H12Rows(i)
                    add(
                        Table(
                            headers = listOf("Id", "Hipótesis", "Estado"),
                            weights = listOf(0.6f, 3.2f, 2.2f),
                            rows = hRows,
                            tones = hRows.map { Tone.INFO },
                        ),
                    )
                }
            }
            i.tests.filter { it.testId == "BRAKE" }.maxByOrNull { it.startedAtMs }?.let { add(Para("Prueba freno contra acelerador (${t(it.startedAtMs)}): ${it.summary}", tone(it.verdict), bold = true)) }

            // SPEC-034 R11: Diagnóstico Diferencial (Hechos observables vs. Hipótesis) y recomendación del Set Crítico de 8 PIDs.
            val diff = buildDifferentialDiagnosis(i)
            add(Para("Diagnóstico diferencial (Hechos observables vs. Hipótesis)", Tone.INFO, bold = true))
            add(
                Table(
                    headers = listOf("Clasificación", "Detalle"),
                    weights = listOf(1.6f, 4.4f),
                    rows = listOf(
                        listOf("HECHO OBSERVABLE", diff.observedFacts.joinToString(" ")),
                        listOf("HIPÓTESIS · Corte de torque / potencia (brake override)", diff.torqueCutHypothesis),
                        listOf("HIPÓTESIS · Apagado total de motor (riel 0x23 / tensión 0x42)", diff.engineStallHypothesis),
                    ),
                    tones = listOf(Tone.INFO, Tone.ATTENTION, Tone.ATTENTION),
                ),
            )
            if (diff.recommendCriticalSet) {
                add(
                    Para(
                        "Recomendación automática para la siguiente captura — Set Crítico de 8 PIDs (Captura rápida de falla): " +
                            "dado que ${diff.criticalSetReasons.joinToString(" y ")}, utilizar el perfil ligero «Captura rápida de falla» " +
                            "limitado exclusivamente a ${GuidedTests.CRITICAL_FAULT_PIDS_LABEL} para evitar saturar el adaptador ELM327 y prevenir pérdidas de enlace.",
                        Tone.ATTENTION,
                        bold = true,
                    ),
                )
            }
            add(Para(SCOPE_NOTE, Tone.MUTED))
        })

        val ranked = i.health.filter { it.status == HealthStatus.CHECK || it.status == HealthStatus.ATTENTION || it.status == HealthStatus.INFO }
            .sortedByDescending { it.status.rank }
        sections += Section(++n, "Hallazgos", listOf(
            if (ranked.isEmpty()) Para("Sin hallazgos.") else Findings(ranked.map { Finding(tone(it.status), it.status.label, "${it.system}: ${it.title}", "${it.detail} Evidencia: ${it.evidence}.") }),
        ))

        sections += Section(++n, "Vehículo e identificación de la ECU", buildList {
            add(KeyValues(buildList {
                add("Vehículo declarado" to listOf(i.declaredModel, i.declaredYear).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "sin declarar" })
                add("VIN (0902)" to (i.vin?.let { v -> v + (VinYear.decode(v)?.let { " · año modelo $it (ISO 3779)" } ?: "") } ?: "no entregado"))
                i.vehicleInfo?.let { v ->
                    add("Calibración CALID (0904)" to v.calibrationIds.joinToString().ifBlank { "—" })
                    add("CVN (0906)" to v.cvns.joinToString().ifBlank { "—" })
                    add("Nombre de ECU (090A)" to (v.ecuName ?: "—"))
                }
                i.profile?.let { p ->
                    val who = p.matches.joinToString { "${it.candidate.supplier} ${it.candidate.family}" }.ifBlank { "sin identificador documentado" }
                    add("Perfil de ECU" to "${statusText(p.status)} — $who")
                    p.matches.firstOrNull()?.let { add("Fuente del perfil" to "«${it.identifier}» en ${originText(it.origin.name)}; fuentes ${it.candidate.sourceIds.joinToString()}") }
                }
                add("Norma OBD" to (byPid[0x1C]?.firstOrNull()?.let { show(it) } ?: "—"))
                add("Protocolo" to i.protocol.ifBlank { "—" })
                add("Adaptador" to "${i.adapterId.ifBlank { "—" }} · tensión estimada ${i.adapterVoltage.ifBlank { "—" }} (no es medición de batería)")
                add("Motor en marcha total (7F)" to (byPid[0x7F]?.firstOrNull()?.value?.let { "%.0f h".format(Locale.ROOT, it / 3600) } ?: "—"))
            }))
            if (i.profile?.status == ResolutionStatus.PARTIAL) add(Para("El perfil no se pudo resolver: fotografiar la etiqueta física de la ECU.", Tone.ATTENTION))
            if (i.ecuIdentification.isNotEmpty()) add(Table(listOf("Comando", "ECU", "Respuesta", "ms"), listOf(1f, 0.8f, 4f, 0.7f),
                i.ecuIdentification.flatMap { r ->
                    if (r.perEcu.isEmpty()) listOf(listOf(r.command, "—", r.note.ifBlank { r.kind }, "${r.elapsedMs}"))
                    else r.perEcu.map { e -> listOf(r.command, e.ecu ?: "?", e.values.joinToString(", "), "${r.elapsedMs}") }
                }))
        })

        sections += Section(++n, "Códigos de falla", buildList {
            add(Table(listOf("Lectura", "Servicio", "Resultado"), listOf(1.3f, 0.8f, 4f), DtcCategory.entries.map { c ->
                val r = i.dtcs.firstOrNull { it.category == c }
                listOf(plural(c).replaceFirstChar { it.uppercase() }, sid(c), when {
                    r == null -> "no leído"
                    refused(r) -> "la ECU no admite este servicio (respuesta negativa). No significa «sin códigos»."
                    r.codes.isEmpty() -> if (r.kind == ResponseKind.OBD_DATA || r.confirmedEmpty) "ninguno" else "sin respuesta válida (${r.kind})"
                    else -> r.codes.joinToString { it.code }
                })
            }, DtcCategory.entries.map { c -> val r = i.dtcs.firstOrNull { it.category == c }; when { r == null -> Tone.MUTED; r.codes.isNotEmpty() -> Tone.CHECK; refused(r) -> Tone.MUTED; else -> null } }))
            if (codes.isNotEmpty()) add(Table(listOf("Código", "Tipo", "Descripción genérica (SAE J2012)", "ECU"), listOf(0.9f, 1.6f, 3.6f, 0.6f),
                codes.map { (c, cats) -> listOf(c, cats.joinToString(" + ") { label(it) }, Present.dtcTitle(c) + if (c == freezeDtc) " — guardó el cuadro congelado" else "",
                    i.dtcs.flatMap { it.codes }.firstOrNull { it.code.equals(c, true) }?.ecu ?: "—") },
                codes.map { if (DtcCategory.STORED in it.second) Tone.CHECK else Tone.ATTENTION }))
            codes.mapNotNull { hints[it.first] }.distinct().forEach { h ->
                add(Para("Datos relacionados: ahora contra el momento de la falla", bold = true))
                add(Table(listOf("PID", "Parámetro", "Ahora", "Al guardarse la falla"), listOf(0.6f, 2.2f, 1.6f, 1.8f), h.related.map { pid ->
                    val name = byPid[pid]?.firstOrNull()?.name ?: i.freezeValues.firstOrNull { it.pid == pid }?.signals?.firstOrNull()?.name ?: "—"
                    listOf(hex(pid), name, live(pid) ?: if (pid in i.supportedPids) "sin respuesta" else "no soportado", frozen(pid) ?: "—")
                }))
            }
        })

        sections += Section(++n, "Cuadro congelado (Mode 02)", buildList {
            i.freezeNotes.forEach { add(Para("Código que lo guardó: ${it.dtc ?: "ninguno"}. Respuesta: ${it.raw.trim().replace("\n", " ")}")) }
            if (zerosBad) add(Para("Esta ECU rellena con 0 los datos que no capturó (barométrica o tensión en 0 con el motor girando es imposible). Los ceros marcados «no capturado» no son mediciones.", Tone.ATTENTION))
            if (i.freezeValues.isEmpty()) add(Para("Sin valores congelados (no hay código guardado o la ECU no los entrega)."))
            else add(Table(listOf("PID", "Parámetro", "Valor", "Bytes"), listOf(0.6f, 2.6f, 1.6f, 1.6f),
                i.freezeValues.flatMap { f -> f.signals.map { s -> listOf(hex(f.pid), s.name, show(s) + if (zerosBad && s.value == 0.0) " · no capturado" else "", f.raw) } },
                i.freezeValues.flatMap { f -> f.signals.map { s -> if (zerosBad && s.value == 0.0) Tone.MUTED else null } }))
        })

        val running = (byPid[0x0C]?.firstOrNull()?.value ?: 0.0) > 300
        val sorted = i.signals.sortedBy { it.pid }
        sections += Section(++n, "Datos en vivo (${i.signals.size} señales de ${i.supportedPids.size} PID declarados)", listOf(
            Table(listOf("PID", "Parámetro", "Valor", "Estado", "Bytes"), listOf(0.5f, 2.6f, 1.6f, 1.0f, 1.6f),
                sorted.map { s -> listOf(hex(s.pid), s.name, show(s), liveStatus(s, running, runtime)?.label ?: "", i.rawByPid[s.pid].orEmpty()) },
                sorted.map { s -> liveStatus(s, running, runtime)?.let { tone(it) } }),
            Para("Estado: rangos genéricos de taller, no tolerancias JAC. Vacío = sin rango de referencia en la app.", Tone.MUTED),
        ))

        sections += Section(++n, "Monitores de preparación", buildList {
            val a = i.readiness; val b = i.readinessCycle
            if (a == null) add(Para("Sin dato.")) else add(Table(listOf("Monitor", "Desde el último borrado", "Este ciclo"), listOf(2.4f, 1.6f, 1.6f),
                a.supported.map { m -> listOf(m.name, m.state.label, b?.monitors?.firstOrNull { it.name == m.name }?.state?.label ?: "—") },
                a.supported.map { m -> if (m.state == MonitorState.INCOMPLETE) Tone.ATTENTION else null }))
            i.vehicleInfo?.inUsePerformance?.takeIf { it.isNotEmpty() }?.let { ipt -> add(Para("Rendimiento en uso (090B): " + ipt.joinToString(", ") { (k, v) -> "$k $v" }, Tone.MUTED)) }
        })

        sections += Section(++n, "Pruebas a bordo (Mode 06)", listOf(
            if (i.mode06.isEmpty()) Para("La ECU no entregó resultados Mode 06.") else Table(
                listOf("MID/TID", "Monitor", "Valor", "Mín", "Máx", "Estado"),
                listOf(0.9f, 2.0f, 0.9f, 0.7f, 0.7f, 1.2f),
                i.mode06.map {
                    listOf(
                        "${hex(it.mid)}/${hex(it.tid)}",
                        it.monitorName,
                        "${num(it.value)} ${it.unit}".trim(),
                        num(it.min),
                        num(it.max),
                        it.status.label,
                    )
                },
                i.mode06.map {
                    when {
                        it.status.isVehicleFaultCandidate -> Tone.CHECK
                        it.status.isDataQualityIssue -> Tone.INFO
                        else -> null
                    }
                },
            ),
            Para("Los estados de calidad (UASID desconocido, rango inválido, perfil incompatible, truncado) no son avería mecánica confirmada.", Tone.MUTED),
        ))

        i.narrative?.takeIf { it.hasContent }?.let { nar ->
            sections += Section(++n, "Relato del conductor", listOf(
                KeyValues(nar.rows()),
                Para("Es testimonio del conductor, no una medición; sirve para orientar qué revisar.", Tone.MUTED),
            ))
        }

        val timelineEvents = i.tests.flatMap { it.events }.distinctBy { it.atMs to it.kind }
        if (timelineEvents.isNotEmpty()) {
            val rows = EventTimeline.rows(i.traceFrames, timelineEvents)
            fun f0(v: Double?) = v?.let { "%.0f".format(Locale.ROOT, it) } ?: "—"
            sections += Section(++n, "Cronología de eventos", buildList {
                add(Para("${timelineEvents.size} evento(s); se muestran ${rows.size}. Cada valor es el último leído hasta 2 s antes del evento («—» = no se leyó en ese margen).", Tone.MUTED))
                add(Table(listOf("Hora", "Evento", "km/h", "RPM", "Pedal D %", "Pedal E %", "Riel kPa"), listOf(1.1f, 2.4f, 0.7f, 0.8f, 0.9f, 0.9f, 1f),
                    rows.map { r -> listOf(t(r.atMs).takeLast(8), r.kind, f0(r.speedKmh), f0(r.rpm), f0(r.pedalD), f0(r.pedalE), f0(r.railKpa)) }))
                if (i.traceFrames.isNotEmpty()) {
                    rows.take(6).forEach { r ->
                        val ev = timelineEvents.first { it.atMs == r.atMs && it.kind == r.kind }
                        val w = EventTimeline.window(i.traceFrames, ev)
                        val names = mapOf("0C" to ("RPM" to "rpm"), "49" to ("Pedal D" to "%"), "4A" to ("Pedal E" to "%"), "23" to ("Riel" to "kPa"), "0D" to ("Velocidad" to "km/h"))
                        val series = EventTimeline.CHART_KEYS.mapNotNull { k -> w.series[k]?.takeIf { it.isNotEmpty() }?.let { pts -> ChartSeries(names.getValue(k).first, names.getValue(k).second, pts) } }
                        if (series.isNotEmpty()) add(Chart("${r.kind} · ${t(r.atMs).takeLast(8)} (−6 s a +4 s)", series))
                    }
                }
            })
        }

        if (i.tests.isNotEmpty()) sections += Section(++n, "Pruebas dinámicas", i.tests.flatMap { r ->
            listOf(
                Para("${r.title} — ${t(r.startedAtMs)} · ${r.frames} muestras · ${"%.1f".format(Locale.ROOT, r.effectiveHz)} Hz", tone(r.verdict), bold = true),
                Para(r.summary),
                Table(listOf("Medida", "Valor", "Estado", "Nota"), listOf(2f, 1.2f, 1f, 3f),
                    r.metrics.map { m ->
                        val outside = m.value == null && ValueValidity.outOfProfile(r.testId, m.name)
                        listOf(m.name, m.value?.let { v -> "${num(v)} ${m.unit}".trim() } ?: "—", if (outside) "FUERA DE PERFIL" else m.status.label, if (outside) ValueValidity.profileNote() else m.note)
                    },
                    r.metrics.map { m -> if (m.value == null && ValueValidity.outOfProfile(r.testId, m.name)) Tone.MUTED else tone(m.status) }),
            )
        })

        sections += Section(++n, "Registro de comunicación", buildList {
            val byKind = i.exchanges.groupingBy { it.kind }.eachCount()
            add(KeyValues(listOf(
                "Comandos" to "${i.exchanges.size} (" + byKind.entries.joinToString(", ") { "${it.key} ${it.value}" } + ")",
                "Latencia" to if (i.exchanges.isEmpty()) "—" else "mediana ${median(i.exchanges.map { it.elapsedMs })} ms · máxima ${i.exchanges.maxOf { it.elapsedMs }} ms",
                "Escaneo" to (i.scanAtMs?.let { t(it) } ?: "no realizado"),
            )))
            if (i.linkOutages.isNotEmpty()) {
                val rec = i.linkOutages.count { it.recovered }
                add(Para("Cortes de enlace: ${i.linkOutages.size} (recuperados: $rec). La captura se reanudó sola; el hueco no se rellena con datos inventados.", if (rec == i.linkOutages.size) Tone.INFO else Tone.ATTENTION, bold = true))
                add(Table(listOf("Inicio", "Duración", "Intentos", "Resultado"), listOf(1.3f, 1f, 0.8f, 1.6f),
                    i.linkOutages.map { o -> listOf(t(o.startMs).takeLast(8), "%.1f s".format(Locale.ROOT, o.durationMs / 1000.0), "${o.reconnectAttempts}", if (o.recovered) "recuperado" else "sin recuperar") },
                    i.linkOutages.map { o -> if (o.recovered) null else Tone.CHECK }))
            }
            val fails = i.exchanges.filter { it.kind != ResponseKind.OBD_DATA && it.kind != ResponseKind.RECOGNIZED }.takeLast(30)
            if (fails.isNotEmpty()) add(Table(listOf("Hora", "Comando", "Resultado", "ms"), listOf(1.2f, 1.2f, 3f, 0.6f),
                fails.map { listOf(t(it.atEpochMs).takeLast(8), it.command, "${it.kind} ${it.raw.trim().replace("\n", " ").take(40)}", "${it.elapsedMs}") }))
            i.errors.takeLast(10).forEach { add(Para("Error: $it", Tone.ATTENTION)) }
            add(Para("Cada comando con sus bytes exactos está en el JSON de la sesión, junto a este PDF.", Tone.MUTED))
        })

        if (i.manualInspection != null) {
            val m = i.manualInspection
            sections += Section(++n, "Inspección física guiada", buildList {
                add(KeyValues(buildList {
                    m.odometerKm?.let { add("Odómetro manual" to "${num(it)} km") }
                    m.horometerHours?.let { add("Horómetro manual" to "${num(it)} h") }
                    if (m.visualCondition.isNotBlank()) add("Estado visual" to m.visualCondition)
                    if (m.inspector.isNotBlank()) add("Registrado por" to m.inspector)
                }))
                m.observations.filter { it.isNotBlank() }.forEach { obs -> add(Para("• $obs")) }
            })
        }

        sections += Section(++n, "Origen de los datos y alcance", listOf(
            Para("Valores, códigos, monitores, Mode 06 y cuadro congelado: respuesta de la ECU de motor por OBD-II (SAE J1979) en esta sesión. Solo lectura: no se borró ningún código ni se escribió en la ECU."),
            Para("Descripciones de códigos: definición genérica SAE J2012, no texto JAC. Rangos ATENCIÓN/REVISAR: referencia genérica de la app."),
            Para("JAC no publica manual de taller, diagramas ni valores nominales para la T8, ni una API de diagnóstico. El perfil de ECU cita fuentes con nivel de evidencia (research/source-manifest.json)."),
            Para("Revisado por: ______________________   Taller: ______________________   Fecha: ____________"),
        ))

        return WorkshopDoc(
            title = "Informe técnico de diagnóstico",
            subtitle = "${i.declaredModel.ifBlank { "Vehículo" }} ${i.declaredYear}".trim() + " · OBD-II solo lectura",
            meta = listOf(
                "VIN" to (i.vin ?: "—"), "Fecha" to t(i.generatedAtMs), "Sesión" to i.sessionId.ifBlank { "—" },
                "ECU" to (i.vehicleInfo?.calibrationIds?.joinToString()?.ifBlank { null } ?: "—"),
                "App" to "JAC Diagnostic Lab ${i.appVersion}",
                "Catálogo" to i.catalogVersion,
            ),
            summary = summary,
            sections = sections,
            footer = "JAC Diagnostic Lab ${i.appVersion} · solo lectura · no autoriza a circular",
        )
    }

    /** Texto plano del documento (huella y pruebas). */
    fun build(i: WorkshopInput, zone: ZoneId = ZoneId.systemDefault()): ReadingReportDocument {
        val body = buildDoc(i, zone).toLines()
        val hash = sha256Hex(body.joinToString("\n").toByteArray(Charsets.UTF_8))
        return ReadingReportDocument(body.getOrElse(4) { "" }, body + listOf("", "Huella SHA-256 del texto: $hash"), hash)
    }

    private fun liveStatus(s: Signal, running: Boolean, runtime: Double?): HealthStatus? {
        // Motor recién arrancado: frío no es falla.
        if (s.key == "05" && (runtime ?: 9999.0) < 1200 && (s.value ?: 99.0) < 70) return null
        val st = Present.gaugeStatus(s.key, s.value, running)
        return if (st == HealthStatus.NO_DATA || st == HealthStatus.UNVERIFIED) null else st
    }

    fun tone(s: HealthStatus) = when (s) {
        HealthStatus.CHECK -> Tone.CHECK; HealthStatus.ATTENTION -> Tone.ATTENTION; HealthStatus.OK -> Tone.OK
        HealthStatus.INFO -> Tone.INFO; HealthStatus.NO_DATA, HealthStatus.UNVERIFIED -> Tone.MUTED
    }
    private fun statusText(s: ResolutionStatus) = when (s) {
        ResolutionStatus.IDENTIFIED -> "identificado"; ResolutionStatus.SUPPLIER_ONLY -> "solo proveedor"
        ResolutionStatus.AMBIGUOUS -> "ambiguo"; ResolutionStatus.PARTIAL -> "no resuelto"
    }
    private fun originText(o: String) = when (o) {
        "ECU_MODE09" -> "respuesta Mode 09 de la ECU"; "ECU_LABEL_TYPED" -> "etiqueta escrita por el usuario"; else -> o
    }
    private fun show(s: Signal) = ValueValidity.display(s, (s.text ?: (num(s.value) + if (s.unit.isNotBlank()) " ${s.unit}" else "")).trim())
    private fun label(c: DtcCategory) = when (c) { DtcCategory.STORED -> "almacenado"; DtcCategory.PENDING -> "pendiente"; DtcCategory.PERMANENT -> "permanente" }
    private fun short(c: DtcCategory) = when (c) { DtcCategory.STORED -> "ALM"; DtcCategory.PENDING -> "PEND"; DtcCategory.PERMANENT -> "PERM" }
    private fun plural(c: DtcCategory) = label(c) + "s"
    private fun sid(c: DtcCategory) = when (c) { DtcCategory.STORED -> "03"; DtcCategory.PENDING -> "07"; DtcCategory.PERMANENT -> "0A" }
    private fun num(v: Double?): String = when {
        v == null -> "sin dato"
        v % 1.0 == 0.0 -> v.toLong().toString()
        else -> "%.2f".format(Locale.ROOT, v)
    }
    private fun hex(v: Int) = "%02X".format(v)
    private fun median(xs: List<Long>): Long = xs.sorted().let { it[it.size / 2] }
}
