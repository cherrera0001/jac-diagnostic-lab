# Auditoría — integridad diagnóstica (2026-11-30)

**HEAD auditado:** `f9b08a4` (v1.21.0 / versionCode 42)  
**Rama de trabajo:** `fix/diagnostic-integrity-spec037`  
**Baseline tests:** `:app:testDebugUnitTest` BUILD SUCCESSFUL (pre-cambio)  
**APK en teléfono:** no verificada (sin ADB en la sesión) → `VEHICLE_VALIDATION_PENDING`  
**Verificación software de esta PR:** pendiente de cierre de gate → objetivo `SOFTWARE_VERIFIED`

## Brecha de evidencia — informe 30-nov

| Artefacto pedido | Estado |
| --- | --- |
| `jac-informe (10).pdf` (v1.20.0 / 41, 30-nov-2026) | **Ausente** en workspace y Downloads |
| JSON de sesión del mismo informe | **Ausente** |
| Sustitutos | `jac-informe-1.pdf` (24-nov, v1.19.4), `jac-informe-pc-20261128.*`; cifras del prompt marcadas `SYNTHETIC_FROM_PROMPT` en el fixture |

## Matriz de cobertura por archivo

| Archivo | Revisado | Probado | Corregido (PR-1) | Pendiente |
| --- | --- | --- | --- | --- |
| `LabController.kt` | sí | parcial | export Mode06 status | BLE/recovery profundo |
| `obd/Diagnostics.kt` | sí | sí | Mode06Status + decoder | — |
| `obd/Decoders.kt` | sí | existente | no | DTC NRC fino |
| `obd/PidCatalog.kt` | sí | existente | no | semántica riel 23/59/6D |
| `obd/FreezeFrame.kt` | sí | existente | no (wording en report) | validación por PID |
| `obd/CapabilityDiscovery.kt` | sí | existente | no | — |
| `elm/Protocol.kt` | sí | existente | no | ISO-TP association |
| `elm/ElmSession.kt` | sí | existente | no | — |
| `bt/Bluetooth.kt` | sí | existente | no | connection generation |
| `bt/LinkRecoveryPolicy.kt` | sí | existente | no | — |
| `analysis/HealthAssessment.kt` | sí | actualizar | no tratar incertidumbre como falla | — |
| `analysis/JacAnalysis.kt` | sí | existente | no | alinear H01–H12 |
| `dynamic/GuidedTests.kt` | sí | actualizar | rename evento ROAD | forense circular |
| `dynamic/PedalSequence.kt` | sí | existente | no | ficha eléctrica |
| `dynamic/EventForensics.kt` | sí | parcial | no | captura 8 PIDs |
| `evidence/EvidenceEngine.kt` | sí | actualizar | status Mode06 | Signal unificado |
| `report/WorkshopReport.kt` | sí | actualizar | persistencia + H01–H12 + Mode06 | PDF 14 secciones |
| `report/WorkshopPdf.kt` | sí | via report | via doc model | — |
| `report/ValueValidity.kt` | sí | existente | no | — |
| `profile/VehicleProfiles.kt` | sí | existente | cilindros para Mode06 | — |
| `telemetry/*` | sí | existente | no | — |
| `security/ObdCommandPolicy.kt` | sí | existente | no | UDS allowlist |

## Inventario de defectos

| ID | Severidad | Hallazgo | PR |
| --- | --- | --- | --- |
| DI-001 | P0 | Mode06 `passed: Boolean` sin incertidumbre | PR-1 |
| DI-002 | P0 | UASID desconocido evaluado como OK/FUERA | PR-1 |
| DI-003 | P0 | Límites invertidos → rango vacío / fallo engañoso | PR-1 |
| DI-004 | P0 | MID A8 «cilindro 7» sin perfil de cilindros | PR-1 |
| DI-005 | P0 | Ceros Mode06 contados como PASSED | PR-1 |
| DI-006 | P0 | Health/PDF/UI tratan `!passed` como avería | PR-1 |
| DI-007 | P0 | Wording «falla persistente» por km desde clear | PR-1 |
| DI-008 | P0 | Evento ROAD «CORTE DE POTENCIA» infiere causa | PR-1 |
| DI-009 | P0 | Informe 30-nov / JSON ausente | abierto |
| DI-010 | P1 | Señal transversal unificada | PR-2+ |
| DI-011 | P1 | BLE/GATT generation + ISO-TP | PR-2+ |
| DI-012 | P1 | PDF 14 secciones / cobertura PID | PR-2+ |

## Conclusión de apertura

La línea base compila y pasa unit tests. El defecto Mode06 es reproducible en código y tests existentes (`mode06PassAndFail`). PR-1 corrige DI-001…DI-008 con SPEC-037; el resto queda en gates posteriores sin afirmar causa raíz del síntoma de freno.
