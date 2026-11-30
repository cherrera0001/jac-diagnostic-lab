# Changelog

## v1.22.0 — 2026-11-30 (JAC Diagnostic Lab) — SPEC-037 PR-1: integridad Mode 06

Origen: auditoría `docs/audits/2026-11-30-diagnostic-integrity.md`. Spec `specs/037-diagnostic-integrity/`, ADR-003.

- **Mode06Status (`obd/Diagnostics.kt`):** `PASSED`/`FAILED`/calidad (`UNKNOWN_UNIT`, `INVALID_RANGE`, `INCOMPATIBLE_VEHICLE_PROFILE`, truncado/malformado, evidencia insuficiente). `passed` queda derivado solo de `PASSED`.
- **Health / PDF / UI / JSON:** solo `FAILED` cuenta como avería de vehículo; el resto es calidad de dato.
- **P0579/P2299:** wording de persistencia sin inferir el mismo evento; tabla diferencial H01–H12; evento ROAD «CAÍDA DE RPM CON DEMANDA».
- **Fixture** `case-2026-11-30` + tests Mode 06. Informe PDF 30-nov aún ausente (`BRECHA`).
- Versión `1.22.0` (`versionCode` 43). **VEHICLE_VALIDATION_PENDING** (sin ADB en esta sesión).

## v1.21.0 — 2026-11-28 (JAC Diagnostic Lab) — SPEC-036: capacidades de la herramienta de PC en la app

Origen: sesión con `tools/pc_obd.py` y `tools/web_obd.py` (PC por BLE). Especificación en `specs/036-pc-capabilities-in-app/spec.md`.

- **R1 — Prueba «Pedales: freno, embrague y acelerador» (`dynamic/PedalSequence.kt`):** 109 s, un solo multi-PID (`0C 49 4A 04 0D 42`). 5 × freno, 3 × embrague, 3 × acelerador suave y 10 s quieto, con aviso en pantalla.
- **R2 — Aviso sonoro (`ui/AppShell.kt`):** 2 pitidos cuando hay que pisar o acelerar (aviso rojo) y 1 cuando hay que soltar. Permite hacer la secuencia sin mirar la pantalla.
- **R3 — Caídas de la pista E del pedal (`PedalTrackAnalysis`):** corrige un fallo de la prueba `BRAKE`, que descartaba `E ≤ 1` al calcular la relación D/E y **escondía** las caídas de E a 0 %. Ahora se cuentan, con porcentaje e intervalo mediano, y aparecen como métrica y evento `PISTA E A 0` en la prueba. Texto siempre «no concluyente»: no se atribuye el corte a este dato.
- **Datos que lo motivan:** en la JAC T8 la pista E cayó a 0 en 35 de 894 muestras (3,9 %), con intervalos regulares (≈1,25 s) y también en reposo.
- **Pruebas:** 8 nuevas (`PedalSequenceTest`); 229 en total, 0 fallos. Lint sin errores. Versión `1.21.0` (`versionCode` 42).
- **Pendiente de validar en vehículo:** el sonido y el orden de los avisos solo se comprueban en el teléfono. **No incluido todavía:** identificación UDS 22 de la ECU (R4 de la especificación), porque exige tocar el parser y debe probarse en el coche.

## v1.20.0 — 2026-11-24 (JAC Diagnostic Lab) — SPEC-035: captura resiliente e informe fiable (Fase 1)

Origen: revisión crítica del informe `jac-informe-1.pdf`. Especificación en `specs/035-capture-resilience-and-report/spec.md`.

- **R1/R2 — Captura resiliente (`bt/LinkRecoveryPolicy.kt`, `LabController.kt`):** antes la prueba terminaba a las 5 rondas sin respuesta y la reconexión nunca se usaba dentro de la captura (29 `DISCONNECTED` seguidos). Ahora, tras 3 rondas perdidas se reabre el transporte y se reinicializa el ELM sin salir de la prueba, con espera creciente (2→10 s), hasta 10 intentos fallidos o 5 min de corte. Cada corte se registra con hora, motivo, duración, intentos y resultado (evento `ENLACE` en CSV/cronología/informe); el hueco no se rellena. La reconexión manual y la de la captura comparten `relink()`.
- **R3 — Sin contradicciones:** la presión de riel mínima de la captura entra en el diferencial; con 3290 kPa deja de decir «sin caída confirmada de riel».
- **R4/R5 — Cronología y gráficos:** tabla de eventos (hora, km/h, RPM, pedal D/E, riel; último valor ≤ 2 s antes) y línea de tiempo de −6 s a +4 s por evento (hasta 6) en el PDF (`report/EventTimeline.kt`, bloque `Chart`).
- **R6/R7 — Valores no válidos y límites del perfil (`report/ValueValidity.kt`):** PID 61/62 con byte 0 (−125 %) se rotula «no válido»; las medidas que el perfil de 8 PIDs no lee salen «FUERA DE PERFIL», no como falla.
- **R8 — Relato del conductor (`report/DriverNarrative.kt`, pestaña Informe):** marcha, embrague, temperatura, síntoma y notas; opcional, persistente y solo aparece en el informe si se llena.
- **Pruebas:** 22 nuevas (`LinkRecoveryPolicyTest`, `EventTimelineTest`, `ValueValidityTest`, `WorkshopReportPhase1Test`); 221 en total, 0 fallos. Lint: 0 errores, 45 avisos preexistentes. Versión `1.20.0` (`versionCode` 41).
- **Pendiente de validar en vehículo:** la recuperación del enlace usa el stack Bluetooth real y el dibujo de los gráficos del PDF usa `android.graphics`; ninguno se puede ejercitar en pruebas JVM. SHA-256: `999221fa962af79e720f3bb09aa58b8d5167656b117e5e5ad9e99c9d7a3c4e4a`

## v1.19.4 — 2026-11-24 (JAC Diagnostic Lab) — Android Auto: tablero de una sola fila

- **`car/CarDashboardModel.glanceTiles` + `JacCarDashboardScreen`:** la grilla del auto muestra 3 mosaicos en una fila (Motor, Refrigerante con la tensión ECU en su línea de estado, Estado/DTC) para que no se corte la segunda fila en pantallas de poca altura. Si el DPF está regenerando, «DPF regenera · No apagar» reemplaza al de refrigerante. Turbo/riel, DPF y temperaturas siguen en la vista de detalle (clic en Motor o Refrigerante).
- Pruebas nuevas en `CarDashboardModelTest`. Versión `1.19.4` (`versionCode` 40). Instalada en el teléfono; **pendiente de validar visualmente en DHU y en la JAC T8**. SHA-256: `2d6c87a6ba67b16d911618922e0509a9e8487c3b7459fb7b078f3123480deee4`

## v1.19.3 — 2026-11-24 (JAC Diagnostic Lab) — Android Auto: rediseño del tablero

- **Hallazgo con el Desktop Head Unit:** con la categoría `POI` (v1.19.2) y «Fuentes desconocidas» activa, Android Auto detecta `JacCarAppService` (`GH.AppNotifier: Posting notification for new app`) y la app abre.
- **Mosaicos (`car/CarTileRenderer.kt`):** tarjeta de 256 px con valor grande, unidad y estado dentro de la imagen (se recorta con «…»); el título pasa a una palabra (`Motor`, `Refrigerante`, `Turbo`…) y se elimina el subtítulo, así las 2 filas caben sin desplazar y nada se trunca.
- **Ícono de app:** manómetro ámbar sobre fondo oscuro en lugar del rectángulo amarillo; se ve en la cabecera y en el dock de Android Auto.
- Versión `1.19.3` (`versionCode` 39). Pendiente de validar en la pantalla de la JAC T8. SHA-256: `c5e4de0a0f913bb6aeec381d5ff6a0fbee04d4e2c331ae638bb631613306d822`

## v1.19.2 — 2026-11-24 (JAC Diagnostic Lab) — Android Auto: categoría POI

- **`AndroidManifest.xml`:** el `CarAppService` pasa de la categoría `androidx.car.app.category.IOT` a `androidx.car.app.category.POI`. Con la v1.19.1 Android Auto 18.1 ya listaba el paquete pero la app no aparecía en el selector del vehículo.
- Prueba `r25` actualizada. Versión `1.19.2` (`versionCode` 38). Pendiente de validar en la pantalla de la JAC T8.

## v1.19.1 — 2026-11-24 (JAC Diagnostic Lab) — Auditoría y corrección de compatibilidad con Android Auto

- **`AndroidManifest.xml`:** la clave de metadatos era incorrecta (`androidx.car.app.minCarAppApiLevel`); ahora es `androidx.car.app.minCarApiLevel` (valor `1`). El servicio declara `android:icon` y la app usa `@mipmap/ic_launcher` (nuevos íconos adaptativos y `ic_car_status`).
- **`build.gradle.kts`:** agrega `androidx.car.app:app-projected:1.7.0`, necesario para proyectar en Android Auto.
- **`JacCarAppService`:** `onCreateSession(SessionInfo)`; la tira de acciones de la grilla tiene una sola acción con título y la segunda solo con ícono (`ACTIONS_CONSTRAINTS_SIMPLE` lanzaba `IllegalArgumentException` con dos títulos); textos vacíos protegidos; la acción «Conectar» comprueba `BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN` y avisa en la pantalla del auto si faltan.
- **Verificado sin cambios:** `automotive_app_desc.xml` con `<uses name="template" />`, categoría `IOT`, `createHostValidator()` (todos los hosts en debug, lista de hosts conocidos en release). No se requiere `ACCESS_SURFACE` (la app no usa superficie).
- **Pruebas:** `r25` ampliada y regresión de la tira de acciones; `:app:testDebugUnitTest` y `:app:assembleDebug` en verde. Versión `1.19.1` (`versionCode` 37).
- **Uso:** en Android Auto activar Opciones de desarrollador y «Fuentes desconocidas» para que la app aparezca en el selector.
- SHA-256: `446c795c374db9b2bd86a1294bdb5cbffb26c37d1decddf1b2486dfd65f9aa76`

## v1.19.0 — 2026-11-22 (JAC Diagnostic Lab) — SPEC-034 R7–R11: Combustible estimado, captura continua en segundo plano, Set Crítico de 8 PIDs y Diagnóstico Diferencial

- **Trazabilidad GitHub Issues / Projects:** revisión de `#1 (SAFE-001)` (OPEN, `P0/diag/safety`, Project #22 `JAC T8 / C4A Automotive Security`) y mapeo formal en `specs/034-evidence-engine-mvp/spec.md`.
- **R7 — Estimación de combustible sin mirar el tablero (`analysis/FuelEstimator.kt`, `LabController.kt`, `ui/AppShell.kt`, `car/CarDashboardModel.kt`):**
  - Jerarquía estricta: lee `PID 0x2F` (*Fuel Tank Level Input*) si la ECU lo soporta; en caso contrario integra consumo acumulado con `PID 0x5E` (*Fuel Rate*, L/h) o respaldo `PID 0x10` (MAF g/s, perfil diésel/gasolina) a partir del evento manual persistente **«Estanque lleno»**.
  - Invariante en código que exige etiquetar siempre el resultado en litros como **`ESTIMACIÓN/INFERENCIA`** (`isInference = true`, `isDirectMeasurement = false`), nunca como medición directa, con exportación a `DiagnosticInference` (R1).
- **R8 — Captura continua en segundo plano (`bt/BackgroundCaptureNotification.kt`, `bt/Bluetooth.kt`, `LabController.kt`):**
  - `DiagnosticConnectionService` (`foregroundServiceType="connectedDevice"`) reforzado con `PendingIntent` a `MainActivity`, acción `ACTION_STOP` y actualización dinámica de la notificación persistente (`ongoing = true`, `BigTextStyle`) durante conexión, `LIVE`, `FAST_FAULT`, `ROAD`, monitor continuo y reconexión, manteniendo activa la captura OBD-II y persistencia de evidencia con pantalla apagada o usando otra app.
- **R9 — Soporte Android Auto verificado (`car/JacCarAppService.kt`, `car/CarDashboardModel.kt`, `AndroidManifest.xml`, `res/xml/automotive_app_desc.xml`):**
  - Librería oficial `androidx.car.app:app:1.7.0`, categoría `IOT` compatible con modo desarrollador / Fuentes desconocidas, pantalla glanceable en solo lectura (estado de enlace, DTCs activos, lecturas clave y combustible estimado R7).
- **R10 — Perfil de Captura Rápida de Falla (`dynamic/GuidedTests.kt`, `LabController.kt`, `ui/AppShell.kt`):**
  - Modo ligero `FAST_FAULT` («Captura rápida de falla») limitado exclusivamente al **Set Crítico de 8 PIDs** (`0x49, 0x4A, 0x04, 0x62, 0x0C, 0x0D, 0x23, 0x42`) accesible directo desde **En vivo** y **Pruebas** para evitar saturar el ELM327 y detectar caídas de presión de riel (`0x23`) y tensión (`0x42`).
- **R11 — Diagnóstico Diferencial en Informe Técnico (`report/WorkshopReport.kt`, `report/WorkshopPdf.kt`):**
  - En *Diagnóstico principal* agrega tabla estructurada **Diagnóstico diferencial (Hechos observables vs. Hipótesis)** distinguiendo evidencia compatible con corte de torque/potencia (*brake override* `P0579`/`P2299`) frente a apagado total de motor (caída de riel `0x23` o tensión `0x42`).
  - Ante pérdida de enlace o datos no capturados / rellenados con cero en Mode 02, agrega automáticamente la recomendación de usar el Set Crítico de 8 PIDs en la siguiente captura.
- **Pruebas TDD y entrega:** `r23`–`r27` en `EvidenceEngineTest` y `WorkshopReportTest`; `:app:testDebugUnitTest`, `:app:lintDebug` y `:app:assembleDebug` en verde; APK `jac-diagnostic-lab-1.19.0-debug.apk` instalado en Xiaomi `2512BPNDAG` (`versionCode=36`, `versionName=1.19.0`) y publicado en GitHub Releases (`v1.19.0`).

## v1.18.0 — 2026-11-22 (JAC Diagnostic Lab) — Soporte nativo de Android Auto (tablero horizontal y pausado para la JAC T8)

- **Integración oficial de Android Auto (`androidx.car.app:app:1.7.0`, `car/JacCarAppService.kt`):**
  - Declaración `CarAppService` (categoría `IOT`, `minCarAppApiLevel = 1`) y `res/xml/automotive_app_desc.xml` para proyectar directo en la pantalla OEM de la JAC T8 (`HS209A` / Android Auto) sin modificar el firmware de la radio.
  - **Tablero principal horizontal (grilla 3×2, `GridTemplate`)** con mosaicos circulares minimalistas (`car/CarTileRenderer.kt`, 160×160 px cacheados) y refresco pausado cada 1,2 s: **Motor (RPM/velocidad/carga)**, **Refrigerante real (°C)**, **Batería ECU (PID 0x42)**, **Turbo / Riel**, **DPF / Regeneración activa («No apagar»)** y **Estado / DTC**.
  - **Vista «Motor y DPF · Detalle» (`PaneTemplate`, 4 filas)** y **«Estado y Códigos» (`ListTemplate`, hasta 6 filas)** con botón rápido **«Marcar evento»** y controles directos **«Conectar» / «En vivo» / «Pausar»** compartiendo el mismo `LabController` (sin duplicar conexiones Bluetooth).
- **Guía de marchas calibrada para JAC T8 2.0T diésel 6M (`analysis/DrivingGuidanceEngine.kt`, `ui/AppShell.kt`, `car/CarDashboardModel.kt`):**
  - Relaciones de 6 velocidades ajustadas (100 km/h a ~2050 rpm ya se reconoce correctamente como `6ª` y no `5ª`); filtro de embrague/punto muerto rodando (`rpm < 1050` a `> 18 km/h`) para evitar saltos falsos durante el cambio; umbral de subir marcha ajustado a diésel (2300 rpm en caliente / 2200 rpm en frío); recomendación explícita de marcha destino (`SUBIR A 3ª`, `BAJAR A 4ª`, `2ª → 3ª`) visible tanto en Modo Tablero del teléfono como en el mosaico de Android Auto.
- **Pruebas:** `CarDashboardModelTest` (4 casos: estado desconectado honesto + límites de plantillas, diésel normal en vivo, alertas de sobrecalentamiento ≥ 105 °C / batería baja < 11,8 V / regeneración DPF activa / DTCs almacenados, y calibración 6ª marcha / filtro de embrague / recomendación `2ª → 3ª`). **PENDING_VALIDATION conectado por USB en la JAC T8.**

## v1.17.0 — 2026-11-22 (JAC Diagnostic Lab) — Pestaña «Señales»: espectro RF nativo (Wi-Fi, 4G/5G, GNSS, FFT magnético) y Escudo defensivo del vehículo

- **Hub «Señales» (`ui/SignalsTab.kt`, reemplaza la etiqueta «Tags» con 3 sub-vistas limpias):**
  - **BLE / Tags:** conserva intacto todo el módulo de rastreadores, categorías, GATT/DULT, apodos y flecha direccional compartiendo el escáner entre sub-vistas.
  - **Redes y RF (`signals/RadioScanner.kt`, `signals/RadioMath.kt`):**
    - **Wi-Fi (2,4 / 5 / 6 GHz):** gráfico de ocupación por canal (2,4 GHz), frecuencia exacta en MHz, ancho de canal (20/40/80/160 MHz), estándar Wi-Fi 4/5/6/7, RSSI, nivel de cifrado (`Abierta`, `WEP`, `WPA2`, `WPA3`) y detección de posibles **Evil Twin** (mismo SSID con seguridad contradictoria).
    - **Celular (5G NR / 4G LTE / 3G / 2G):** conversión de `EARFCN` y `NR-ARFCN` (3GPP TS 38.104) a frecuencia real en MHz, banda (incluidas bandas de Chile B2/B4/B7/B28/n78), `RSRP`, `RSRQ`, `SINR`, `PCI` y capacidad teórica de Shannon–Hartley.
    - **Satélites GNSS:** conteo de satélites visibles/usados por constelación (GPS, Galileo, GLONASS, BeiDou), `C/N0` promedio y frecuencias portadoras reales (L1/L5).
    - **FFT magnético en vivo:** magnitud en µT (normal terrestre 25–65 µT; picos > 120 µT útiles para barrer chasis buscando cajas GPS imantadas) + espectro de oscilación calculado por FFT radix-2 con ventana de Hann.
  - **Seguridad (`signals/SignalsCore.kt`):** auditoría defensiva automática en vivo (dongle OBD Bluetooth expuesto, rastreador en alerta `0x41`, downgrade celular a 2G GSM, Wi-Fi Evil Twin / abiertas, degradación GNSS y anomalía magnética), exportación JSON a Descargas + bóveda privada, y guía defensiva de puertas de entrada fuera del teléfono (llaves 315/433 MHz, Keyless 125 kHz, portones y SDR recomendado).
- **Manifiesto:** agrega `ACCESS_WIFI_STATE` y `CHANGE_WIFI_STATE` (permisos normales, sin nuevos diálogos ni permiso de internet).
- **Pruebas:** `SignalsTest` (6 casos: canales Wi-Fi, EARFCN/NR-ARFCN a MHz, Shannon–Hartley, FFT seno 10 Hz, Evil Twin y auditoría de 5 vectores simultáneos + JSON). **PENDING_VALIDATION en dispositivo físico.**

## v1.16.0 — 2026-11-22 (JAC Diagnostic Lab) — Tags: diferenciación por categoría BLE e identificación activa GATT/DULT

- **Categorización real de dispositivos BLE cercanos (`tracker/TrackerCore.kt`, `tracker/BleAdParser.kt`, `tracker/DeviceNaming.kt`):**
  - Nueva categoría visual (`DeviceCategory`) con insignia por fila y filtros rápidos (`Todos`, `Rastreadores`, `Audio`, `Relojes`, `Teléf./PC`, `Con nombre`): distingue `Rastreador`, `Audio`, `Reloj / Pulsera`, `Teléfono / PC`, `TV / Hogar`, `Periférico`, `Auto / OBD`, `Baliza` y `BLE`.
  - Extrae campos BLE estándar que antes se descartaban: **GAP Appearance** (`AD Type 0x19` en `ScanRecord.bytes`), **`BluetoothClass`** del dispositivo, **Xiaomi MiBeacon (`0xFE95`)**, **Samsung SmartTag (`0xFD59`/`0xFD5A`)**, **Microsoft Swift Pair (`0x0006`)**, **Harman/JBL (`0x0057`)**, **Huami/Amazfit (`0x0157`)**, **Logitech (`0x01DA`)**, modo FMDN (`0x40` normal vs `0x41` alerta anti-rastreo) y recorrido completo de bloques **TLV Apple Continuity** (detecta Find My `0x12` aunque vaya tras `0x10`).
- **Identificación activa opcional bajo demanda (`tracker/GattInspector.kt`):**
  - Botón **«Identificar»** en la vista «Buscar» (el escaneo sigue siendo 100 % pasivo salvo que el usuario lo pulse): consulta solo lectura sobre **GAP** (`0x2A00` nombre, `0x2A01` apariencia), **Device Information** (`0x2A29` fabricante, `0x2A24` modelo, `0x2A26` firmware), **Batería** (`0x2A19`) y el servicio estándar **IETF DULT** (`15190001-12F4-C226-88ED-2AC5579F2A85` / `8E0C0001-1D68-FB92-BF61-48377421680E`: `Get_Manufacturer_Name 0x0004`, `Get_Model_Name 0x0005`, `Get_Accessory_Category 0x0006`). Si el tag rechaza la conexión (normal junto a su dueño), lo informa honestamente.
  - Botón **«Datos BLE»** en «Buscar» para inspeccionar IDs de fabricante, prefijo hexadecimal, servicios UUID, apariencia GAP y resultado GATT/DULT de cualquier dispositivo.
- **Claridad honesta sobre nombres de tags:** el nombre personalizado («Llaves», «Mochila»…) es propio de la app Google Find Hub / Apple Find My y vive cifrado en la nube; nunca se transmite por Bluetooth.
- **Pruebas:** `BleAdParserTest` (5 pruebas: `AD 0x19`, Apple multi-TLV, respuestas DULT `0x0804`, diferenciación de 9 categorías incluido `0xFE95` MiBeacon y FMDN `0x41`, y `attachGatt` actualizando identidad). **PENDING_VALIDATION con tag físico.**

## v1.15.0 — 2026-11-22 (JAC Diagnostic Lab) — Tags: nombres BLE reales, calibración espacial silenciosa y diseño minimalista

- **Nombres reales e identidad inferida (`tracker/DeviceNaming.kt`, `tracker/TrackerCore.kt`, `tracker/TrackerScanner.kt`):**
  - Captura el nombre desde `scanRecord.deviceName`, alias del sistema (Android 11+) y `device.name`, fusionando paquetes ADV + respuesta de escaneo sin que un nombre corto (`0x08`) pise al completo (`0x09`).
  - Cuando un dispositivo no anuncia nombre por privacidad (como los tags Find My / Find Hub), muestra fabricante Bluetooth SIG, subtipo Apple (`AirPods / Beats`, `iPhone/iPad/Mac`, `Find My`…) o servicio conocido, declarando «sin nombre anunciado».
  - Apodos persistentes por teléfono (guardados en `SharedPreferences`, accesibles desde un diálogo limpio en «Buscar» sin ensuciar la pantalla del radar) e incluidos en la exportación GeoJSON y GPX.
  - Lista con filtros rápidos (`Todos`, `Rastreadores`, `Con nombre`), contador en vivo y tendencia (`↑`/`↓`).
- **Calibración espacial silenciosa por debajo (`tracker/PositionEstimator.kt`):**
  - El escáner alimenta el estimador GPS + RSSI en segundo plano por cada dispositivo mientras caminas: al abrir «Buscar» el recorrido ya cuenta sin obligarte a abrir un mapa.
  - Agrupa lecturas muy cercanas (< 1,5 m) suavizando el RSSI en ese punto para no sesgar el ajuste cuando te detienes.
  - Calibra la región de incertidumbre con la varianza residual real (`σ²`), `R²` y `RMS`, y pondera el centroide por verosimilitud gaussiana: rechaza recorridos en línea recta (ambigüedad simétrica) y señales ruidosas / tags en movimiento en lugar de inventar una flecha.
  - Seguro para hilos (`@Synchronized` + copia instantánea en `estimate()` + contador de versión para no recalcular en vacío).
- **Vista «Buscar» minimalista (`ui/TrackerTab.kt`):**
  - Dial de precisión con anillos concéntricos, marca sutil del norte, arco de sector de incertidumbre (se estrecha al caminar), flecha suavizada, núcleo de proximidad «Aquí cerca», detección de señal perdida (> 10 s), soporte del botón Atrás del sistema (`BackHandler`) y acceso opcional al mapa solo si el usuario lo pide.
- **Correcciones:** `SightingBook` sincronizado para hilos; captura de `bestPoint` cuando el GPS fija después de un paquete inicial sin GPS; eliminación de escritura de estado durante composición en el desenrollado del ángulo.
- **Pruebas:** `PositionEstimatorTest` (7 casos: caminata en L, rechazo de línea recta, rechazo de ruido puro, colapso de lecturas quietas, filtro de baja precisión GPS, `Geo`, reinicio), `DeviceNamingTest` (8 casos: prioridad de nombres, inferencia Apple/servicios, fusión ADV+SCAN_RSP, GPS tardío, alimentación silenciosa) y `TrackerTest` ampliado (exportación con apodo y posición estimada). **PENDING_VALIDATION con dispositivo físico en exterior e interior.**

## v1.14.0 — 2026-11-21 (JAC Diagnostic Lab) — Tags: flecha de dirección y diseño minimalista

- **Flecha orientativa en «Buscar» (`tracker/DirectionEstimator.kt`):** Bluetooth normal no entrega dirección, así que se estima: el usuario gira despacio con el teléfono plano delante, la app cruza la brújula (`TYPE_ROTATION_VECTOR`) con el RSSI de cada sector de 22,5° y la flecha apunta hacia el sector más fuerte (media circular ponderada; el cuerpo apantalla la señal por detrás). **Si el contraste entre el mejor sector y el opuesto es < 5 dB no se dibuja flecha** («Sin dirección clara: avance y gire otra vez») en vez de inventarla. Las muestras caducan a los 25 s. Cerca de la etiqueta (≥ −55 dBm) muestra «Está aquí».
- **Diseño minimalista:** lista de una línea por dispositivo (punto de color + tipo + banda), vista Buscar a pantalla completa con anillo, flecha, una frase de instrucción y dBm en pequeño; arco de progreso mientras se gira; descripción accesible para TalkBack.
- Pruebas: `DirectionEstimatorTest` (7: rumbo hacia 0/90/200/315°, cruce del norte, giro insuficiente, señal plana sin flecha, caducidad, reinicio, ángulo relativo con signo). **PENDING_VALIDATION con un tag físico:** la precisión real depende del teléfono, del cuerpo y del entorno.

## v1.13.0 — 2026-11-21 (JAC Diagnostic Lab) — pestaña «Tags»: rastreadores BLE cercanos

- **Nueva pestaña «Tags»:** escaneo BLE pasivo (no se conecta), clasificación por firma pública (Apple Find My tipo 0x12; Google Find Hub trama 0xFEAA 0x40/0x41; Samsung SmartTag, Tile, Chipolo; fabricante Xiaomi 0x038F), modo **Buscar** caliente/frío con RSSI suavizado, tendencia y banda de proximidad, y **mapa de avistamientos**: cada avistamiento con la posición del teléfono; el punto es donde la señal fue más fuerte. Exporta GeoJSON y GPX (Descargas/JAC-lectura + copia privada) y abre el punto en cualquier app de mapas (`geo:`; sin API ni clave).
- **Límites declarados en pantalla:** un Xiaomi Tag se anuncia como accesorio de la red Apple o Google elegida al configurarlo: por BLE no se distingue el fabricante. La ubicación en la nube de un tag solo la ve su dueño (Find My / Find Hub); no hay API pública. Las firmas están **sin validar con dispositivos físicos** (PENDING_VALIDATION).
- **Manifiesto:** se quita `neverForLocation` de `BLUETOOTH_SCAN` y se pide ubicación en ejecución solo al escanear tags (Android filtra anuncios tipo baliza con ese flag). Cambia la declaración de permisos para tiendas.
- Pruebas: `TrackerTest` (clasificación, bandas, tendencia, mejor punto, GeoJSON lon/lat, GPX).

## v1.12.1 — 2026-11-21 (JAC Diagnostic Lab) — «Borrar y limpiar»: partir desde cero

- **Un solo botón «Borrar y limpiar»** (reemplaza el flujo de tres pasos y la frase escrita): copia privada automática (PDF + JSON) → vacía los datos de la sesión (muestras, pruebas, salud, capturas, registro) y abre una sesión nueva → Mode 04 → relee 03/07/0A para mostrar el estado real de la ECU. Un diálogo de confirmación. Casilla para vaciar también el historial de telemetría (se archiva antes en la bóveda privada).
- La compuerta exige solo lo técnico de J1979: ECU respondiendo y velocidad 0. Sin velocidad vigente ya no bloquea (la ECU decide). El resultado informa lo que la ECU dijo (aceptó / rechazó `7F 04 xx` / sin respuesta / códigos que reaparecen); los permanentes (0A) se indican.
- **Issue SAFE-001 corregido:** el alcance ahora incluye borrar y limpiar; criterios actualizados; sigue abierto hasta identificar y corregir la causa.
- Pruebas actualizadas (`ClearDtcGateTest`). **PENDING_VALIDATION en vehículo:** aceptación de Mode 04 por la ECU DCM6.2.

## v1.12.0 — 2026-11-21 (JAC Diagnostic Lab) — borrado seguro de códigos y forense de paros al frenar

Motivo: el síntoma sigue activo (≈10 paros en 30 min de conducción). Se necesita partir de cero y capturar el evento, no solo leer códigos.

- **Borrar códigos (Mode 04) por compuerta (`security/ClearDtcGate.kt`):** exige ECU respondiendo, velocidad vigente = 0 (sin velocidad no se asume detenido), evidencia «antes de borrar» (PDF + JSON, ≤ 10 min) y escribir BORRAR. La autorización del comando `04` es de un solo uso y dura 20 s; cualquier otra forma (`0400`, `04;03`, UDS `14`, etc.) sigue bloqueada. Tras el borrado relee 03/07/0A y solo declara «confirmado» si la relectura es válida y vacía; informa rechazo `7F 04 xx`, sin respuesta, o códigos que reaparecen. No borra permanentes (0A) y lo dice.
- **Forense de paros (`dynamic/EventForensics.kt`), dentro de «Registro en ruta»:** detecta MOTOR DETENIDO (RPM < 300 viniendo de ≥ 600) y CAÍDA BRUSCA DE RPM con el pedal aún pisado; levantar el pie o el embrague no cuenta. Por evento guarda velocidad, pedal D/E, tensión, riel y turbo, y marca si fue frenando/detenido (inferido de la velocidad). Pondera 5 hipótesis rivales (freno, alimentación eléctrica, pedal, combustible, turbo) como «compatible / no respaldada / sin datos». Ordena qué medir; **no identifica la pieza** y declara que falta el estado eléctrico del interruptor de freno.
- Corregido: `README` ya no afirma que la app nunca borra códigos.
- Pruebas: `ClearDtcGateTest` (precondiciones, autorización, decodificación 44 / 7F 04 22 / NO DATA, resultado sin falso «confirmado») y `EventForensicsTest` (paro frenando, pie fuera no es evento, 10 eventos, caída de tensión, sin datos ≠ descartado). **PENDING_VALIDATION en vehículo:** si la ECU DCM6.2 acepta Mode 04 y el comportamiento real de la detección con el ELM327.
- SAFE-001 sigue abierto: el borrado no es una solución.

## v1.11.2 — 2026-11-21 (JAC Diagnostic Lab) — informe profesional con sello C4A y almacenamiento seguro

- **Causa raíz del formato perdido:** solo la tarjeta «Informe para el taller» usaba el generador profesional (`WorkshopPdf`). El botón «Guardar informe PDF» del asistente y «PDF del informe» de Exportar usaban un volcado de texto plano. Ahora las tres rutas usan `WorkshopPdf`; una sesión guardada sin lectura en vivo se dibuja dentro del mismo marco (`renderPlain`).
- **Sello C4A · c4a.cl** (vectorial, sin imágenes): en cada cabecera, en la portada, en el pie y en una caja final «Sello de integridad» con la huella SHA-256 del contenido. Es una huella de integridad, no una firma digital ni una certificación.
- **Guardado seguro:** cada informe se copia además a un almacén privado de la app (`filesDir/vault/<sesión>/`, con `allowBackup=false`) con `MANIFEST.sha256.txt` verificable y escritura atómica.
- **Exportación segura:** «Exportar cifrado (.jacenc)»: ZIP + manifiesto, AES-256-GCM, clave PBKDF2-HMAC-SHA256 (210 000 iteraciones), encabezado autenticado. Contraseña mínima de 8 caracteres.
- Pruebas: `SecureArchiveTest` (8: ida y vuelta, contraseña errónea, alteración de cabecera/cuerpo, vault y path traversal). El render visual del PDF no es comprobable en JVM: **PENDING_VALIDATION en dispositivo**.

## v1.11.1 — 2026-11-21 (JAC Diagnostic Lab) — Iteración A (P0)

Corrige semántica de medición. Verificado por CI (tests, lint, APK); **no validado aún en vehículo**.

- **CI:** `gradlew` estaba en Git sin bit ejecutable (modo 100644) y el runner fallaba con exit 126; ahora 100755 y el workflow invoca `bash ./gradlew`.
- **DTC (P0.2):** nuevo `DtcReadState` (NOT_READ, READ_ERROR, UNSUPPORTED, VALID_EMPTY, VALID_WITH_CODES). «Sin códigos» solo si Mode 03 respondió válido y vacío; no leído, error o `7F` (p. ej. Mode 0A `7F 0A 13`) se muestra como SIN DATO, nunca OK.
- **Plausibilidad (P0.3):** nuevo estado `UNVERIFIED`. Presión diferencial DPF negativa o fuera de rango, NaN e infinitos ya no reciben OK; se indica revisar bytes crudos y fórmula antes de atribuir avería.
- **Contexto temporal (P0.4):** sin velocidad vigente no se presume vehículo detenido ni ralentí; `signalAgesMs` permite descartar señales de otro instante (ventana 5 s).
- **Prueba de freno (P0.5):** el texto separa observable, inferencia y medida faltante (interruptor de freno, ambos contactos); ya no afirma que la ECU recibió el freno. SAFE-001 sigue abierto.
- Incluye SPEC-034 (EvidenceEngine) que estaba sin confirmar en el árbol.
- Pendiente: P0.6 remediación (ver informe), P1–P5.

## v1.11.0 — 2026-11-18 (JAC Diagnostic Lab) — validada en la unidad real

Primera lectura completa de la unidad con la app nueva: [research/validation/2026-11-18-unidad-real.md](research/validation/2026-11-18-unidad-real.md).

- **ECU confirmada por lectura: Delphi DCM6.2** (CALID 0904 = `DCM6.2`, CVN `A7BB65AE`). El catálogo suma «DCM6.2» como identificador de familia (S21): el perfil pasa de `PARTIAL` a `IDENTIFIED`. La variante AP / AP-6D sigue sin determinar.
- **Informe de taller profesional:** PDF con diseño propio (`report/WorkshopPdf.kt`): encabezado con ficha del vehículo, resumen con semáforo y códigos, **diagnóstico principal primero** (significado práctico del grupo de códigos, contexto del cuadro congelado, historial de borrado, pasos en orden), hallazgos con etiquetas de gravedad, tablas con columnas, «página X de Y» y espacio de firma del taller.
- Correcciones con datos reales: código con varias categorías una sola vez; `7F 0A 13` = «servicio no admitido»; ceros imposibles del cuadro congelado marcados «no capturado»; sin alerta de frío con el motor recién encendido; el PDF se guarda una sola vez.
- **Pestaña Estado con detalle:** cada problema, aviso y código se toca para ver qué es, con qué dato se detectó y qué revisar; botón «Ver los N datos leídos».
- **Prueba nueva «Freno contra acelerador» (P2299/P0579):** detecta si la ECU corta el par al frenar con el acelerador pisado y si las pistas del pedal van en proporción. Pendiente de ejecutar en la unidad.
- **Enlace BLE:** reconexión automática (hasta 3) cuando el clon v2.1 se cuelga; un escaneo sin respuesta ya no borra los datos buenos.

## v1.10.1 — 2026-11-18 (JAC Diagnostic Lab)

Corrección encontrada en el vehículo: tras un comando sin respuesta (020200) Android rechazaba las escrituras GATT y la app registraba «TIMEOUT 0 ms» para siempre. Ahora reintenta, declara el enlace caído, cancela el comando pendiente del ELM con CR y detiene el monitor tras 12 fallos seguidos.

## v1.10.0 — 2026-11-18 (JAC Diagnostic Lab)

Informe para el taller y ajuste de dimensiones. [SPEC-033](specs/033-workshop-report/spec.md)

- **Informe de taller (pestaña Informe):** «Leer todo y generar informe» ejecuta el escaneo completo si falta algo y genera el PDF solo al terminar. Si se genera igual, dice «INCOMPLETO» y qué falta (R13).
- Contenido (R14): vehículo y ECU (VIN y año ISO 3779, CALID/CVN por ECU, perfil con fuentes); resumen (MIL, DTC con categoría, salud ATENCIÓN/REVISAR, monitores incompletos, Mode 06 fuera de límite); **detalle por código** con los datos relacionados ahora y en el cuadro congelado y pasos de verificación genéricos (J2012 + práctica de taller, marcados como no-JAC); cuadro congelado completo; todas las señales con bytes; monitores; Mode 06; salud; registro de comunicación (comandos por tipo, latencias, fallos, errores).
- Se guarda en Descargas/JAC-lectura: `JAC-taller-<sesión>.pdf` + `.sha256` + `.json` con cada comando y sus bytes.
- **Cuadro congelado completo:** el escaneo lee `02PP00` (Mode 02, solo lectura) para 18 PID cuando hay código guardado.
- **Dimensiones (R15):** la cabecera usa el alto real de la barra de estado; barra de pestañas de 60 dp; pie de versión sobre la barra del sistema. Casilla «Ocultar VIN» legible sobre fondo oscuro.
- Límite: no existe información oficial JAC pública para taller de la T8 (manual, valores nominales). El informe usa lo que responde la ECU y definiciones públicas, y lo dice.

## v1.9.0 — 2026-11-18 (JAC Diagnostic Lab)

Identificación de ECU y perfil JAC T8 por evidencia observable. [SPEC-031](specs/031-vehicle-fingerprint-profiles/spec.md) [ADR-002](adr/ADR-002-perfil-por-evidencia-observable.md) [research/](research/)

- Botón «Identificar ECU (Mode 09)» en Capacidad: 0900 y luego 0902 (VIN), 0904 (CALID), 0906 (CVN), 090A (nombre ECU) si la ECU los declara. Cada respuesta guarda raw, hora, latencia y valores **por cabecera de ECU** (R11). El escaneo completo usa el mismo módulo.
- VIN: se lee directamente cuando la ECU lo declara; ya no hay casilla de autorización. La exportación sigue ofreciendo anonimizarlo para compartir.
- Perfil del vehículo: cruza CALID, nombre de ECU y el texto de la etiqueta física con candidatos documentados — Delphi DCM6.2AP, DCM6.2AP-6D, familia JAC P/N 1026400FD020, Delphi MT80, Bosch EDC17C81 y Bosch MD1CS089 — sin mezclar modelos. Estados `IDENTIFIED`, `SUPPLIER_ONLY`, `AMBIGUOUS`, `PARTIAL` (R6). Año del VIN (ISO 3779) contra el declarado (R5).
- Catálogo versionado `jac-t8-profiles/catalog-v1.json` con fuente, nivel de evidencia y hash por entrada; una prueba impide que se aparte del código (R9). Las señales OEM de terceros quedan `UNKNOWN_ENCODING` y no se consultan (R7). Mapa de cobertura frente al bitmap de la ECU (R8).
- Mapa Mode 01 por páginas en función pura probada (R10; cierra SPEC-022 req. 5).
- JSON exportado: `extended.profile` y `extended.ecuIdentification`.
- Investigación: 37 fuentes con SHA-256 (JAC Chile/China/Global, tesis UPS 2024, JDS, XTOOL, Dimsport, AutoTuner, Alientech, MDC Repuestos…). La API pública de JAC Global no incluye la T8.
- Nota: la mención «ECU Delphi DCM6.2» de v1.8.0 no tiene una respuesta Mode 09 archivada que la respalde; queda como no verificada hasta la próxima identificación.
- Versión siempre visible: pie central bajo las pestañas («JAC Diagnostic Lab v1.9.0 (22)»), leída del paquete instalado. La misma cadena va en el pie del PDF, la primera línea del TXT y `appVersion` del JSON. [SPEC-032](specs/032-app-version-visible/spec.md)
- Corrección: el pie del PDF decía «JAC Diagnostic Lab 1.0.0» fijo en todas las versiones; por eso informes de sesión mostraban 1.0.0.
- Sin cambios de política: 04, UDS de escritura, calibraciones y actuadores siguen bloqueados.

## v1.8.0 — 2026-11-18 (JAC Diagnostic Lab)

Rediseño completo y diagnóstico de salud real. Validado contra la JAC T8 con el motor en marcha (ECU Delphi DCM6.2, CAN 11/500).

- Interfaz nueva: Estado (veredicto + mosaicos por sistema), En vivo (medidores con mini-gráfico), Pruebas, Datos (señales agrupadas), Informe. Lo anterior queda en «Herramientas avanzadas».
- Escaneo completo: cada PID que la ECU declara (68 en esta unidad, 82–84 señales), con catálogo J1979 de varias señales (riel, turbo, EGR, DPF, EGT, NOx, torque, regeneración).
- Peticiones multi-PID (hasta 6 por trama CAN), con respaldo PID a PID.
- Monitores 0101/0141 decodificados como diésel o gasolina. La mariposa abierta en ralentí ya no se marca en diésel (DIAG-002).
- Mode 06 (pruebas a bordo, mín/máx, aprobado/fallado) y Mode 09 (calibración, CVN, nombre ECU, rendimiento en uso). VIN sigue exigiendo autorización.
- Evaluación de salud por sistema con reglas genéricas de taller. No es especificación JAC y no hay porcentaje global.
- Pruebas guiadas: ralentí, calentamiento/termostato, aceleración libre, carga eléctrica y registro en ruta/banco con detección de corte de potencia (SAFE-001), falta de turbo, caída de tensión, regeneración DPF y marca manual. Cada prueba se guarda como CSV.
- Política: se permiten 01 multi-PID, 06xx, 09xx y tres comandos exactos de control de flujo ISO-TP. 04, UDS de escritura y cabeceras siguen bloqueados.
- Correcciones: reintento de 0100 mientras la ECU despierta; protocolo CAN deducido por la cabecera; relectura de DTC fallidos; un toque duplicado ya no muestra error; CSV con punto decimal en cualquier idioma.
- Limitación conocida: el clon ELM327 v2.1 corta las respuestas ISO-TP tras 4 tramas consecutivas, incluso con FC estándar. Algunas pruebas Mode 06 y contadores 090B llegan incompletos y se marcan.

## v0.6.0 — 2026-11-11

Copia muestra el PDF junto a JSON, TXT y CSV. El archivo se arma al pulsar y no se crea si la sesión no tiene contenido. [R1](specs/001-exportacion/spec.md) [R2](specs/001-exportacion/spec.md) [ADR-001](adr/ADR-001-el-archivo-se-arma-al-pulsar.md)

## v0.5.0 — 2026-11-11

La pestaña Seguridad muestra nueve pasos de validación, cada uno con un resultado. No incluye lecturas de una unidad.

- Resultados posibles: comprobado en esta aplicación, te toca a ti, o sin comprobar.
- No hay porcentaje de seguridad. Comprobado no autoriza a circular.
- El mismo listado entra en el PDF local.
- El detalle técnico queda detrás de un botón.

## v0.4.0 — 2026-11-11

La pantalla de entrada guía la lectura en ocho pasos numerados y guarda un informe PDF local con su huella. No incluye lecturas de una unidad.

- Pestaña Hoy: un paso a la vez, con el rol de quien lo hace.
- El PDF y el archivo `.sha256` se escriben en Descargas, carpeta `JAC-lectura`. La huella del archivo no va dentro del PDF.
- El texto del informe traduce solo números conocidos y no condena una pieza.
- Pruebas: `ProtocolTest` 15, `SecurityPolicyTest` 9, `ObdCommandPolicyTest` 4. Cero fallos.
- El informe de una medición sigue fuera del repositorio.

## v0.2.0 — 2026-11-11

Corte de software de la evaluación. No incluye lecturas de una unidad.

- Allowlist de solo lectura. El servicio `04` no se envía.
- Dashboard Seguridad y modelo TARA T-001 a T-010.
- README de entrada con el proceso, los diagramas y el uso.
- Pruebas: `ProtocolTest` 15, `SecurityPolicyTest` 6, `ObdCommandPolicyTest` 4. Cero fallos.
- El informe de una medición queda fuera del repositorio.

## v0.1.0 — 2026-11-11

Primera APK de diagnóstico de solo lectura: enlace Classic y BLE, sesión ELM, lectura de DTC y exportación local.
