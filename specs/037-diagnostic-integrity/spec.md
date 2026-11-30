# SPEC-037 — Diagnostic Integrity, Electrical Fault Isolation and Evidence Quality

**Estado:** en implementación (PR-1 Mode 06)  
**Baseline:** v1.21.0 (`f9b08a4`)  
**Constitución:** Evidence First, No False Confidence, Strict TDD

## Problema

El informe de taller y Mode 06 tratan incertidumbre de datos (UASID desconocido, límites invertidos, MID incompatible, ceros) como falla del vehículo vía un booleano `passed`. El texto de persistencia DTC y los eventos ROAD inferen causa sin evidencia directa del freno.

## Objetivos PR-1 (verificables)

### R1 — Estados Mode 06
El decoder expone `Mode06Status` ∈ {PASSED, FAILED, NOT_SUPPORTED, NOT_COMPLETED, UNKNOWN_UNIT, INVALID_RANGE, INCOMPATIBLE_VEHICLE_PROFILE, TRUNCATED_RESPONSE, MALFORMED_RESPONSE, INSUFFICIENT_EVIDENCE}.  
**Verificado por:** `Mode06IntegrityTest`.

### R2 — No alertar mecánico por calidad de dato
Health, PDF, UI y JSON no clasifican UNKNOWN_UNIT / INVALID_RANGE / INCOMPATIBLE_* / TRUNCATED / MALFORMED / INSUFFICIENT_EVIDENCE como «fuera de límite» del vehículo.  
**Verificado por:** `Mode06IntegrityTest`, `HealthAndDynamicTest`, `WorkshopReportTest`.

### R3 — Bytes originales
Cada `Mode06Result` conserva raw value/min/max y el status; no se inventan escalas para UASID desconocido.  
**Verificado por:** `Mode06IntegrityTest`.

### R4 — Wording persistencia DTC
Sustituir «los códigos se borraron hace N km y volvieron: la falla es persistente» por redacción que no afirma identidad ni persistencia del mismo evento.  
**Verificado por:** `WorkshopReportIntegrityTest` / aserción en report tests.

### R5 — Diferencial H01–H12
El informe lista hipótesis H01–H12 para P0579/P2299 con a favor / contra / faltante / siguiente, sin causa raíz confirmada solo por DTC.  
**Verificado por:** fixture case-2026-11-30 + test de conclusión.

### R6 — Eventos observacionales
ROAD no etiqueta «CORTE DE POTENCIA»; usa observación de caída de RPM con demanda.  
**Verificado por:** `HealthAndDynamicTest.roadDetectsPowerCutWithPedalHeld`.

## Fuera de PR-1 (gates posteriores)

- Motor Signal transversal (§6 misión).
- Freeze Frame por-PID + NRC (§7 profundo).
- BLE connection generation / ISO-TP (§8).
- Captura forense circular (§9).
- Ficha eléctrica taller (§10).
- PDF 14 secciones (§13).
- UDS 22 allowlist simulador (SPEC-036 R4).

## Estados de verificación

| Capacidad PR-1 | Estado |
| --- | --- |
| Unit tests Mode06 / report / guided | SOFTWARE_VERIFIED (al verde) |
| Teléfono / T8 | VEHICLE_VALIDATION_PENDING |
| Informe PDF 30-nov real | pendiente de aporte del propietario |
