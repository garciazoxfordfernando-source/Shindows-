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

## Publicación automática en GitHub Releases (sin Android SDK)

Cada actualización incorporada a la rama `main` dispara `.github/workflows/ci.yml` (`Skindows Auto-Build & Auto-Release`):

1. Verifica entorno (`fetch-depth: 0`, JDK 21, Android SDK, `isDebuggable = false`).
2. Ejecuta pruebas de versionado (Python) y pruebas unitarias Android (Robolectric).
3. Calcula una versión SemVer y `versionCode` únicos y monótonos (`scripts/resolve_version.py --mode auto-release`).
4. Compila y verifica el **APK Debug (`isDebuggable = false`)** — y opcionalmente el **APK Release firmado** si los Secrets de Release están configurados.
5. Crea automáticamente la etiqueta única (`vX.Y.Z`) y publica una **GitHub Release** con el archivo **`.apk` adjunto directamente** en la sección **Releases**, `.sha256`, `build-metadata.json`, notas automáticas con cambios y resultados **reales** de las pruebas, y los archivos automáticos `Source code (zip)` y `Source code (tar.gz)`.
6. Conserva los artefactos de Actions como respaldo sin sobrescribir publicaciones anteriores.

Consulta [docs/VERSIONING_STRATEGY.md](docs/VERSIONING_STRATEGY.md) y [docs/CI_CD_AND_SECURITY.md](docs/CI_CD_AND_SECURITY.md).

## Compilación y pruebas locales (opcional)

```bash
# Pruebas de versionado y generador de notas (Python 3 stdlib, sin Android SDK)
python3 -m unittest discover -s scripts -p 'test_*.py' -v

# Pruebas unitarias Android (Robolectric) y APK Debug (isDebuggable = false)
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
