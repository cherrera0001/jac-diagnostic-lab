# Specs Master Prompt v4.0 — índice (revisado 2026-11-30, app 1.21.0 → 1.22.0)

| Spec | Estado |
| --- | --- |
| 001–003 | Verificadas |
| 020-repository-recovery | Sprint 0 hecho; teléfono con la misma versionName que HEAD: pendiente |
| 021-transport-reliability | Cubierto en parte por **024** |
| 022-obd-capability-discovery | Verificada en replay; req. 5 cerrado por SPEC-031 R10 |
| 023-live-telemetry-engine | Verificada en replay |
| 024-bluetooth-reliability | Verificada en replay; E2E con hardware pendiente |
| 024-oem-vehicle-profiles (alias) | → **031** |
| 025-diagnostic-intelligence | Parcial → diferencial H01–H12 en **037** |
| 026-reverse-engineering-research | → `research/` (OSINT, fuentes, APIs, JDS) |
| 027-telemetry-storage | Verificada en replay |
| 028-dashboard-experience | Parcial |
| 029-automotive-security | Parcial |
| 030-validation-and-release | CI con pruebas, lint, APK y SHA-256 |
| **031-vehicle-fingerprint-profiles** | **1.9.0** — huella, perfil de ECU por evidencia, identificación Mode 09 (R5–R11) |
| **032-app-version-visible** | **1.9.0** — versión en el pie y en PDF/JSON/TXT (R12) |
| **033-workshop-report** | **1.10.0–1.11.0** — informe de taller; wording persistencia corregido en **037** |
| **034-evidence-engine-mvp** | Entregada; Mode06 facts actualizan status en **037** |
| **035-capture-resilience-and-report** | **1.20.0** |
| **036-pc-capabilities-in-app** | **1.21.0** — pedales; R4 UDS pendiente |
| **037-diagnostic-integrity** | **PR-1** — Mode06Status, H01–H12, fixture 2026-11-30 (ADR-003) |

Auditorías:
- `jac-diagnostic-lab/docs/audits/current-codebase-assessment.md`
- `jac-diagnostic-lab/docs/audits/latest-code-assessment.md`
- `jac-diagnostic-lab/docs/audits/2026-11-30-diagnostic-integrity.md`
- `IMPLEMENTATION-REPORT.md` (2026-11-18)
