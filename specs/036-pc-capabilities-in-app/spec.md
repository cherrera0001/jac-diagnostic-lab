# SPEC-036 — Capacidades de la herramienta de PC en la app

**Objetivo (usuario, 2026-11-28):** «estas mismas capacidades debes proveerlas a la app». Origen: sesión del 2026-11-28 con `tools/pc_obd.py`, `tools/web_obd.py` y `tools/did_scan.py`.

**Hallazgo que motiva R1-R3.** La prueba `BRAKE` calculaba la relación D/E del pedal descartando `E <= 1`, así que **ocultaba** las caídas de la pista E a 0 % que la sesión de PC midió (35 de 894 muestras, 3,9 %, periódicas ≈1,25 s, también en reposo). Eso no demuestra la causa del corte; es un dato que el informe debe mostrar.

### R1 — Prueba guiada «Pedales» (freno, embrague, acelerador)
**Comportamiento:** prueba estacionaria de 109 s con un solo multi-PID (`0C 49 4A 04 0D 42`). Secuencia con aviso en pantalla: 5 s quieto; 5 × freno (4 s pisado / 4 s suelto); 3 × embrague; 3 × acelerador suave a ~2000 rpm (5 s / 5 s); 10 s quieto. Precondición: vehículo detenido y motor en marcha.
**Verificado por:** `PedalSequenceTest`.

### R2 — Aviso sonoro
**Comportamiento:** cada cambio de aviso suena: 2 pitidos si la acción es «pisar/acelerar» (rojo), 1 pitido si es «soltar/quieto». Permite hacer la secuencia sin mirar la pantalla.
**Verificado por:** `PedalSequenceTest` (la clasificación urgente/no urgente); el sonido se valida en el teléfono.

### R3 — Caídas de la pista E del pedal
**Comportamiento:** se cuentan las muestras con `E = 0` y `D` en valor de reposo o mayor; se informa conteo, porcentaje y, con ≥ 5 caídas, el intervalo mediano. Estado ATENCIÓN si ≥ 1 %. El texto dice siempre «no concluyente»: no se atribuye el corte a este dato. La relación D/E se calcula sin las caídas, que se informan aparte.
**Verificado por:** `PedalTrackAnalysisTest` (datos reales 2026-11-28).

### Fuera de esta entrega (pendiente de validar en el vehículo)
- **R4 — Identificación UDS 22** (`F180/F187/F189/F18A/F18C/F190/F192/F194/F19C`): exige reconocer respuestas `62` y `7F` en `ElmParser` y abrir `ReadOnlyGate`/`ObdCommandPolicy` a `22F1xx` y a `ATSH7E0` exactos. Toca el núcleo del parser; se hace con prueba en el coche.
- **No se porta:** monitor de bus (`ATMA`/filtro abierto). El clon ELM327 usado no lo soporta y se satura (ver `tools/`).
