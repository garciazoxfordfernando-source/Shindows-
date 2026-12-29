# CI/CD, Publicación y Seguridad — Skindows

## 1. Workflows de GitHub Actions

### 1.1 Integración continua (`.github/workflows/ci.yml`)
- **Disparadores:** `push` a `main`, `pull_request` hacia `main` y `workflow_dispatch`.
- **Permisos:** `contents: read` (estrictamente solo lectura; nunca publica Releases).
- **Entorno:** `ubuntu-latest`, Temurin JDK 21, Android SDK `platforms;android-36.1` y `build-tools;36.0.0`, caché mediante `gradle/actions/setup-gradle@v4`.
- **Validaciones:**
  1. Comprueba que `buildTypes.debug` en `app/build.gradle.kts` contiene `isDebuggable = false`.
  2. Resuelve dependencias (`:app:dependencies --configuration debugCompileClasspath`).
  3. Ejecuta pruebas unitarias Robolectric (`:app:testDebugUnitTest`).
  4. Compila el APK (`:app:assembleDebug`).
  5. Comprueba que el APK no contenga archivos `*.jks`, `*.keystore` ni `.env`.
  6. Verifica mediante `aapt2 dump badging` que el APK **no** incluya la marca `application-debuggable`.
  7. Genera archivo SHA-256.
- **Artifacts publicados:**
  - `skindows-debug-nondebuggable-<commit-sha>` (APK + `.sha256`, retención 14 días).
  - `skindows-unit-test-reports-<commit-sha>` (reportes XML/HTML, retención 14 días, `if: always()`).

### 1.2 Publicación controlada (`.github/workflows/release.yml`)
- **Disparadores:** tags semánticos `v*.*.*` (`push.tags`) o `workflow_dispatch` requiriendo `tag` exacto y `confirm_release = true`. Nunca se ejecuta en Pull Requests ni pushes normales a ramas.
- **Permisos:** `contents: read` global; `contents: write` únicamente en el job `release`.
- **Validación de tag:** regex `^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$`. Marca `--prerelease` automáticamente si incluye sufijo (`-alpha`, `-beta`, `-rc`).
- **Assets adjuntos al Release:**
  - `Skindows-<tag>-debug-nondebuggable.apk`
  - `Skindows-<tag>-debug-nondebuggable.apk.sha256`
  - **Código fuente automático de GitHub:** GitHub adjunta `Source code (zip)` y `Source code (tar.gz)` para el commit exacto del tag.
- **Exclusiones garantizadas:** el workflow limpia `debug.keystore` en un paso `if: always()` y nunca sube keystores, `.env` ni secretos.

## 2. Gestión de firma en CI/CD (`DEBUG_KEYSTORE_BASE64`)

`app/build.gradle.kts` referencia `${rootDir}/debug.keystore` en `signingConfigs.debugConfig`.

- **Para mantener compatibilidad de actualización entre compilaciones de CI:**
  1. En **Settings → Secrets and variables → Actions** del repositorio, crea el secreto `DEBUG_KEYSTORE_BASE64` con el contenido Base64 de tu `debug.keystore` (en una sola línea: `base64 -w 0 debug.keystore`).
  2. El workflow restaura `debug.keystore` únicamente en eventos que **no** sean `pull_request`.
  3. En `pull_request` (o si el secreto no está definido), genera un `debug.keystore` efímero solo durante la ejecución del job.
- **Nota importante sobre `my-upload-key.jks`:**
  - `signingConfigs.release` referencia `${rootDir}/my-upload-key.jks` (con contraseñas leídas desde `STORE_PASSWORD` y `KEY_PASSWORD`).
  - Asegúrate de que `my-upload-key.jks` **nunca** se suba al repositorio ni a artifacts/releases.
  - Si alguna vez se creó con datos de prueba o estuvo expuesto, genera y rota una clave de subida nueva antes de publicar en canales oficiales.

## 3. Procedimiento para publicar una versión

1. Asegúrate de que el commit en `main` haya pasado `Skindows Android CI`.
2. Actualiza `versionCode` y `versionName` en `app/build.gradle.kts` si corresponde.
3. Crea un tag semántico anotado desde el commit validado y súbelo (solo cuando quieras publicar):
   ```bash
   git tag -a v1.0.1 -m "Skindows v1.0.1"
   git push origin v1.0.1
   ```
4. El workflow `Skindows Controlled Release` verificará el build `Debug (isDebuggable = false)`, ejecutará pruebas y publicará el Release con APK, SHA-256 y notas enlazando los archivos automáticos de código fuente.

## 4. Consideraciones de seguridad del proyecto

- **`StartFreeformReceiver`:** protegido con el permiso de nivel `signature` `com.skindows.freeform.permission.START_FREEFORM`, verificación explícita de `intent.action` y validación regex de `packageName` y `activityName`. Además, se eliminó su registro dinámico duplicado en `FloatingServiceHelper`.
- **`RecentActivity` y `FloatingActivity`:** restringidas a `android:exported="false"`.
- **`ShortcutLaunchActivity` y `NotificationIntentService`:** validación regex de identificadores de paquete/actividad y `userId >= 0`.
- **`QUERY_ALL_PACKAGES`:** necesario para listar las apps instaladas y permitir al usuario elegir cuáles abrir en ventana Freeform.
- **`HiddenApiBypass` y reflexión en `ControlService`:** inherente a la gestión de ventanas Freeform sobre Shizuku; se recomienda mantener caché de métodos/campos (ya aplicado) y vigilar cambios en cada versión mayor de Android.
- **Backups (`android:allowBackup="true"`):** las reglas XML actuales (`backup_rules.xml` y `data_extraction_rules.xml`) están en plantilla; revísalas si no deseas respaldar preferencias locales.

## 5. Matriz de pruebas y alcance de verificación

| Nivel | Herramienta / Entorno | Estado actual | Qué cubre |
| --- | --- | --- | --- |
| Revisión estática de código | Inspección manual | Aplicada | Bugs, seguridad, manifiesto, ProGuard, CI/CD |
| Compilación y resolución Gradle | `./gradlew :app:assembleDebug` (`isDebuggable = false`) | Verificable en entorno/CI | Sintaxis Kotlin, AIDL, recursos, Compose, empaquetado APK |
| Pruebas unitarias / Robolectric | `./gradlew :app:testDebugUnitTest` | Verificable en entorno/CI | Coordinador, barra adaptable, controles flotantes, receptores, Shell drain, Room |
| Pruebas instrumentadas | Espresso / UI Automator | No ejecutables en CI sin emulador | No configuradas en CI actual |
| Emulador Android | Android Emulator | No disponible en entorno de desarrollo | Pendiente de validación manual |
| Dispositivo físico (Shizuku + Freeform) | Equipo real (Xiaomi/Samsung/Pixel/etc.) | Pendiente | Movimiento fluido, resize nativo OEM, minimización/restauración real |
| Soak / estrés prolongado | Dispositivo físico | Pendiente | Estabilidad con 5+ ventanas y memoria durante horas |
| Auditoría dinámica de seguridad | MobSF / adb | Pendiente | Análisis en tiempo de ejecución y permisos efectivos por fabricante |
