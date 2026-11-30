# ADR-003 — Mode 06 usa estados de integridad, no un booleano

**Fecha:** 2026-11-30  
**Estado:** aceptado  
**Contexto:** SPEC-037 R1–R3. El campo `passed: Boolean` en `Mode06Result` forzaba PASSED/FAILED ante UASID desconocido, límites invertidos, MID incompatibles y respuestas truncadas.

**Decisión:** Introducir `Mode06Status` con diez valores explícitos. `Mode06Result.passed` queda como derivado de compatibilidad (`status == PASSED`) y **no** debe usarse para alertas de Health/PDF. Las capas de presentación leen `status`.

**Consecuencias:** Tests y export JSON añaden `status`. No se invierten límites automáticamente. No se inventan escalas para UASID fuera de mapa. Cilindros de misfire se contrastan con el perfil (T8 diésel: 4).
