# Skindows

**Skindows** (`com.skindows.freeform`) es una utilidad Android que complementa las ventanas **Freeform nativas de Android y del fabricante** mediante un centro de control flotante unificado, barra de arrastre adaptable, controles flotantes independientes (Atrás y Minimizar a burbuja) e integración con **Shizuku**.

> Skindows **no** sustituye el sistema Freeform nativo ni utiliza root, Xposed/LSPosed ni modificaciones de SystemUI.

## Características principales

- **Centro de control flotante unificado (`ChooseAppFloatingView`):** pestañas de Aplicaciones, Ventanas activas y Tamaños iniciales, con desplazamiento libre 2D y modo colapsable a píldora.
- **Barra de arrastre adaptable (`FreeformDragBarView`):** sincronizada con el ancho y posición reales de la ventana Freeform, con arrastre directo y modo teletransporte.
- **Controles flotantes independientes (`FreeformWindowControlsView`):** botones **Atrás (`←`)** y **Minimizar (`Min`)** posicionados fuera del área de la barra superior.
- **Minimización a burbuja (`BubbleManager`):** conserva y restaura el `taskId` original con sus límites guardados.
- **Integración con Shizuku (`ShizukuManager`, `ControlService`):** operaciones de ventanas mediante `IControlService.aidl` cuando el usuario concede permiso.
- **Interfaz principal simplificada (Compose + Material 3):** enfocada en estado/conexión de Shizuku, diagnóstico y ajustes generales.

## Versionado automático y reproducible

- **Fuente única de verdad:** `version.properties` (`1.0.0`, `VERSION_CODE_BASE=100`).
- **Resolver determinista sin Android SDK:** `scripts/resolve_version.py` (`versionCode = VERSION_CODE_BASE + git_commit_count`, `versionName` en SemVer 2.0.0).
- **Cero incrementos dobles en reintentos o ejecuciones simultáneas**, sin números aleatorios y sin sobrescribir artefactos ni Releases anteriores.
- Cada APK incluye `VERSION_CODE`, `VERSION_NAME`, `GIT_SHA`, `BUILD_DATE_UTC` y `BUILD_NUMBER` en `BuildConfig`, más `build-metadata.json` y archivos `.sha256`.

Consulta [docs/VERSIONING_STRATEGY.md](docs/VERSIONING_STRATEGY.md).

## Compilar en GitHub Actions (sin instalar Android SDK)

- **CI (`.github/workflows/ci.yml`):** se ejecuta en cada actualización (`push` / `pull_request` a `main` o manual). Genera los APKs actualizados (**Debug `isDebuggable = false`** siempre, y **Release firmado** cuando los Secrets estén configurados) como *artifacts* inmutables en la pestaña **Actions**. **No** crea Releases automáticamente.
- **Release controlado (`.github/workflows/release.yml`):** solo se dispara con tags semánticos `v*.*.*` (o `workflow_dispatch` con confirmación). Publica ambos APKs (**Debug no depurable** y **Release firmado**), sus `.sha256`, `build-metadata.json` y los archivos automáticos de código fuente de GitHub (`zip` y `tar.gz`).

Consulta la guía paso a paso (incluyendo creación del keystore sin Android SDK y configuración de Secrets) en [docs/CI_CD_AND_SECURITY.md](docs/CI_CD_AND_SECURITY.md).

## Compilación y pruebas locales (opcional)

```bash
# Pruebas de versionado (Python 3 stdlib, sin Android SDK)
python3 -m unittest discover -s scripts -p 'test_*.py' -v

# Pruebas unitarias Android (Robolectric) y APK Debug (isDebuggable = false)
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## Compatibilidad y seguridad

- El comportamiento real de ventanas Freeform depende de la versión de Android y del fabricante (MIUI/HyperOS, One UI, ColorOS, etc.).
- Nunca subas `*.jks`, `*.keystore`, `.env`, APKs ni contraseñas al repositorio (excluidos en `.gitignore`).
