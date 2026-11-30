# Fixture case-2026-11-30 (anonimizado)

## Origen de datos

| Campo | Origen |
| --- | --- |
| DTC P0579 / P2299, freeze 27 km/h, 1382.25 rpm, carga 0.39 %, 59 °C, riel freeze 32890 kPa | Corroborado en `jac-informe-1.pdf` (24-nov-2026, app 1.19.4) y cifras del prompt de auditoría |
| Pedal D/E 19.61 / 9.80, par 40/31, ECU 14.37 V, riel vivo 107800 kPa, 922 km desde clear | `SYNTHETIC_FROM_PROMPT` — el PDF `jac-informe (10).pdf` del 30-nov **no está en el repositorio** |
| Mode 06 anómalos (A8, UASID desconocido, límites invertidos, ceros) | `SYNTHETIC_FROM_PROMPT` (reproduce defectos DI-001…DI-005) |
| Pérdida de enlace 323.5 s / UNABLE/PARTIAL | `SYNTHETIC_FROM_PROMPT` |

VIN y MAC no se incluyen. Conclusión esperada: evidencia compatible con conflicto pedales/crucero/limitación de par; **sin causa raíz**; comunicación e inválidos limitan el descarte.
