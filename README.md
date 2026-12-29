# Skindows

**Skindows** (`com.skindows.freeform`) es una utilidad Android que complementa las ventanas **Freeform nativas de Android y del fabricante** mediante un centro de control flotante unificado, barra de arrastre adaptable, controles flotantes independientes (Atrás y Minimizar a burbuja) e integración con **Shizuku**.

> Skindows **no** sustituye el sistema Freeform nativo ni utiliza root, Xposed/LSPosed ni modificaciones de SystemUI.

## Características principales

- **Centro de control flotante unificado (`ChooseAppFloatingView`):** pestañas de Aplicaciones, Ventanas activas y Tamaños iniciales, con desplazamiento libre 2D y modo colapsable a píldora.
- **Barra de arrastre adaptable (`FreeformDragBarView`):** se sincroniza con el ancho y posición reales de la ventana Freeform, soporta arrastre directo y modo teletransporte.
- **Controles flotantes independientes (`FreeformWindowControlsView`):** botones **Atrás (`←`)** y **Minimizar (`Min`)** posicionados fuera del área de la barra superior y sincronizados con la ventana activa.
- **Minimización a burbuja (`BubbleManager`):** mueve tareas a segundo plano y restaura el `taskId` original con sus límites guardados.
- **Integración con Shizuku (`ShizukuManager`, `ControlService`):** ejecución de operaciones de ventanas mediante `IControlService.aidl` cuando el usuario concede permiso.
- **Interfaz principal simplificada (Compose + Material 3):** enfocada en estado/conexión de Shizuku, diagnóstico y ajustes generales.

## Arquitectura resumida

- `app/src/main/java/com/skindows/freeform/core/`: aplicación, preferencias (`DataStore`) y capacidades del dispositivo.
- `app/src/main/java/com/skindows/freeform/window/`: coordinación de ventanas, repositorio, límites iniciales y lanzador Freeform.
- `app/src/main/java/com/skindows/freeform/overlay/`: centro de control, barra de arrastre, controles flotantes, burbujas y guía interactiva.
- `app/src/main/java/com/skindows/freeform/shizuku/`: enlace con Shizuku, `ControlService` (AIDL) y ejecución de comandos.
- `app/src/main/java/com/skindows/freeform/service/`, `receiver/`, `launcher/`, `accessibility/`, `notification/`: servicios en primer plano, receptores, accesos directos y notificaciones.
- `app/src/main/java/com/skindows/freeform/ui/`: pantallas Jetpack Compose (Inicio, Diagnóstico, Ajustes).

## Requisitos

- Android `minSdk 24`, `targetSdk 36`, `compileSdk 36.1`.
- JDK 21 (para compilación local y CI).
- Gradle `9.3.1` (incluido vía `./gradlew`).
- Para funciones avanzadas sobre ventanas Freeform: **Shizuku** instalado y en ejecución con permiso concedido.
- Permiso de superposición (`SYSTEM_ALERT_WINDOW`) para los controles y centro flotante.

## Variante de compilación obligatoria

La variante configurada para verificación y distribución en este repositorio es **`Debug` con `isDebuggable = false`** (establecido explícitamente en `app/build.gradle.kts` dentro de `buildTypes.debug`).

```bash
# Resolver dependencias y ejecutar pruebas unitarias (Robolectric)
./gradlew :app:testDebugUnitTest

# Compilar APK Debug (isDebuggable = false)
./gradlew :app:assembleDebug
```

El APK generado se ubica en:
`app/build/outputs/apk/debug/app-debug.apk`

## CI/CD y obtención de versiones

- **CI (`.github/workflows/ci.yml`):** se ejecuta en `push`/`pull_request` hacia `main` y de forma manual (`workflow_dispatch`). Valida `isDebuggable = false`, ejecuta `:app:testDebugUnitTest`, compila `:app:assembleDebug`, comprueba que el APK no incluya keystores ni `.env`, verifica que no sea depurable y sube el APK + SHA-256 + reportes como *artifacts* (sin crear Releases).
- **Release controlado (`.github/workflows/release.yml`):** solo se dispara con tags semánticos `v*.*.*` (o `workflow_dispatch` con confirmación explícita). Publica un GitHub Release con el APK versionado (`Skindows-vX.Y.Z-debug-nondebuggable.apk`), su `.sha256` y los archivos automáticos de GitHub **`Source code (zip)`** y **`Source code (tar.gz)`** del tag exacto.

Consulta [docs/CI_CD_AND_SECURITY.md](docs/CI_CD_AND_SECURITY.md) para instrucciones de firma, secretos, publicación y matriz de pruebas.

## Compatibilidad y limitaciones

- El comportamiento real de ventanas Freeform depende de la versión de Android y la capa del fabricante (MIUI/HyperOS, One UI, ColorOS, etc.).
- `ControlService` usa reflexión sobre APIs internas (`ServiceManager`, `IActivityManager`, `IActivityTaskManager`, `ActivityOptions.setLaunchWindowingMode`) junto con `HiddenApiBypass`. Cambios en futuras versiones de Android u OEM pueden afectar operaciones concretas; el usuario debe validar en dispositivo físico.
- Las pruebas automatizadas en CI se ejecutan en JVM con Robolectric y **no sustituyen** pruebas en un dispositivo físico con Shizuku y Freeform real.

## Seguridad y manejo de claves

- Nunca subas `*.jks`, `*.keystore`, `.env`, APKs ni credenciales al repositorio.
- `.gitignore` excluye `*.jks`, `*.keystore`, `my-upload-key.jks`, `debug.keystore`, `.env`, `.env.*` (manteniendo `.env.example`), `*.apk` y `*.aab`.
- Si utilizas una clave de firma personalizada para CI, configúrala únicamente como secreto de GitHub Actions (`DEBUG_KEYSTORE_BASE64`).
