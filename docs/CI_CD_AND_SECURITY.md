# CI/CD, Publicación y Seguridad — Skindows (sin instalar Android SDK)

Esta guía explica cómo compilar automáticamente los APKs **Debug (no depurable)** y **Release (firmado)** en GitHub Actions y cómo publicarlos en GitHub Releases **sin necesidad de instalar Android SDK en tu equipo**.

> Consulta [docs/VERSIONING_STRATEGY.md](VERSIONING_STRATEGY.md) para el detalle del versionado automático, determinista y libre de duplicados.

---

## 1. Configuración única en GitHub (sin Android SDK)

### Paso 1: Crear tu keystore de Release (solo con `keytool` de JDK, sin Android SDK)
`app/build.gradle.kts` exige `keyAlias = "upload"` para la firma `release`. Puedes generar el archivo `.jks` una sola vez en **cualquier terminal con Java (JDK 11/17/21)** o en **GitHub Codespaces** (navegador):

```bash
keytool -genkeypair -v \
  -keystore skindows-release.jks \
  -alias upload \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

Convierte el keystore a Base64 en una sola línea (para pegarlo en GitHub Secrets):

```bash
# Linux / GitHub Codespaces / Git Bash
base64 -w 0 skindows-release.jks > skindows-release.b64

# macOS
base64 -i skindows-release.jks | tr -d '\n' > skindows-release.b64
```

Guarda `skindows-release.jks` y sus contraseñas en un lugar privado y seguro. **Nunca** lo subas al repositorio.

*(Opcional pero recomendado)* Si ya tienes un `debug.keystore` y quieres poder actualizar el APK Debug encima del anterior sin desinstalar, haz lo mismo con `debug.keystore`:
```bash
base64 -w 0 debug.keystore > debug-keystore.b64
```

### Paso 2: Cargar los Secrets en GitHub
En tu repositorio de GitHub ve a **Settings → Secrets and variables → Actions → New repository secret** y agrega:

| Secret | Obligatorio | Valor |
| --- | --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Sí (para Release y para APK Release en CI) | Contenido exacto de `skindows-release.b64` |
| `RELEASE_STORE_PASSWORD` | Sí (para Release y para APK Release en CI) | Contraseña del keystore que elegiste |
| `RELEASE_KEY_PASSWORD` | Sí (para Release y para APK Release en CI) | Contraseña de la clave `upload` |
| `DEBUG_KEYSTORE_BASE64` | Opcional | Contenido exacto de `debug-keystore.b64` (si falta, CI genera uno temporal) |

> **Nota sobre `my-upload-key.jks`:** El archivo local anterior fue eliminado del espacio de trabajo. En GitHub Actions, el workflow restaura tu clave de Release exclusivamente en memoria temporal del runner como `release-ci.jks`, la inyecta mediante `KEYSTORE_PATH` y la borra siempre (`if: always()`) al finalizar.

### Paso 3: Verificar permisos de Actions
En **Settings → Actions → General**:
- **Actions permissions:** `Allow all actions and reusable workflows`.
- **Workflow permissions:** `Read repository contents and packages permissions` (el job de Release solicita `contents: write` explícitamente solo cuando se publica un tag autorizado).

---

## 2. Cómo se regeneran los APKs en cada actualización (sin crear Releases)

Workflow: `.github/workflows/ci.yml` (`Skindows Android CI`).

- Se ejecuta automáticamente en cada **`push` a `main`**, en cada **`pull_request` hacia `main`**, o manualmente desde **Actions → Skindows Android CI → Run workflow**.
- **Nunca** crea GitHub Releases automáticamente.
- **No cancela** actualizaciones en `main` (`cancel-in-progress: false` fuera de PRs), evitando perder compilaciones simultáneas.
- Usa `fetch-depth: 0` y ejecuta `scripts/test_resolve_version.py` antes de calcular la versión con `scripts/resolve_version.py`.
- Compila y verifica **sin necesidad de Android SDK local**:
  1. `Skindows-v<version>-vc<code>-debug-nondebuggable.apk` + `.sha256` (siempre).
  2. `Skindows-v<version>-vc<code>-release.apk` + `.sha256` (en `main` / `workflow_dispatch` cuando los 3 Secrets de Release están configurados).
  3. `build-metadata.json` con `versionName`, `versionCode`, `git_sha`, `commit_date_utc`, `build_number`, `run_attempt` y SHA-256.
- **Regla estricta de fallo:** Si falla una prueba, la compilación o cualquier verificación (`aapt2` / `versionCode` / `versionName` / limpieza de secretos / `application-debuggable`), **no se sube ningún APK**.
- **Dónde descargarlos:** En GitHub → pestaña **Actions** → abre la ejecución verde más reciente → sección **Artifacts** → descarga `skindows-v<version>-vc<code>-<sha>-run<n>-a<intento>`. Cada compilación conserva su propio artefacto sin sobrescribir versiones anteriores (retención: 30 días).

---

## 3. Cómo publicar ambos APKs en GitHub Releases (solo lanzamientos autorizados)

Workflow: `.github/workflows/release.yml` (`Skindows Controlled Release`).

### Opción A — Directamente desde la web de GitHub (sin Git ni Android SDK)
1. Asegúrate de que el último commit en `main` tenga check verde en **Actions → Skindows Android CI**.
2. Si cambiaste de versión `MINOR`/`MAJOR` (por ejemplo de `1.0.0` a `1.1.0`), edita `version.properties` desde el botón de lápiz en GitHub y haz commit a `main`.
3. En la página principal del repo ve a **Releases → Draft a new release**.
4. Haz clic en **Choose a tag**, escribe un tag semántico nuevo (por ejemplo `v1.0.1` o `v1.1.0-rc.1`) y selecciona **Create new tag on publish** (o crea el tag desde la pestaña **Tags**).
   - Al crearse el tag `v*.*.*`, GitHub Actions ejecutará automáticamente **Skindows Controlled Release**.
5. En ~5–10 minutos, la pestaña **Releases** mostrará la versión publicada con:
   - `Skindows-<tag>-vc<code>-debug-nondebuggable.apk` (+ `.sha256`)
   - `Skindows-<tag>-vc<code>-release.apk` (+ `.sha256`)
   - `build-metadata.json`
   - `Source code (zip)` y `Source code (tar.gz)` generados automáticamente por GitHub.

### Opción B — Ejecución manual controlada (`workflow_dispatch`)
Si el tag ya existe pero quieres disparar la publicación manualmente:
1. Ve a **Actions → Skindows Controlled Release → Run workflow**.
2. Escribe el tag exacto (ej. `v1.0.1`), marca **Confirm publishing this official GitHub Release** y pulsa **Run workflow**.

### Protecciones del workflow de Release
- Falla si el tag no cumple SemVer 2.0.0 o es inferior a `version.properties`.
- Falla si el GitHub Release ya existe (**nunca sobrescribe** un lanzamiento publicado).
- Falla si `versionCode` no es estrictamente mayor que el de tags anteriores alcanzables.
- Falla si faltan los 3 Secrets de firma Release (`RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD`).
- Nunca se ejecuta en Pull Requests ni pushes normales a ramas.

---

## 4. Consideraciones de seguridad del proyecto

- **`StartFreeformReceiver`:** protegido con el permiso de nivel `signature` `com.skindows.freeform.permission.START_FREEFORM`, verificación explícita de `intent.action` y validación regex de `packageName` y `activityName`. Sin registro dinámico duplicado.
- **`RecentActivity` y `FloatingActivity`:** restringidas a `android:exported="false"`.
- **`ShortcutLaunchActivity` y `NotificationIntentService`:** validación regex de identificadores y `userId >= 0`.
- **Propiedades Gradle sanitizadas:** `app/build.gradle.kts` valida con regex todos los valores `-Pskindows*` antes de escribirlos en `BuildConfig`.
- **`QUERY_ALL_PACKAGES`:** necesario para listar apps instaladas en el selector Freeform.
- **`HiddenApiBypass` y reflexión en `ControlService`:** inherentes a la gestión Freeform vía Shizuku; se recomienda probar cada nueva versión mayor de Android en dispositivo físico.

---

## 5. Matriz de pruebas y verificación

| Nivel | Herramienta / Entorno | Estado | Qué cubre |
| --- | --- | --- | --- |
| Pruebas de versionado | `python3 -m unittest discover -s scripts` | Verificado en entorno y CI | Determinismo, incrementos sin duplicados, reintentos, clones superficiales, SemVer |
| Compilación y Gradle | `./gradlew :app:assembleDebug` (`isDebuggable = false`) | Verificado en entorno y CI | Kotlin, AIDL, Compose, `BuildConfig` con metadatos, APK no depurable |
| Pruebas unitarias / Robolectric | `./gradlew :app:testDebugUnitTest` | Verificado en entorno y CI | Coordinador, barra adaptable, controles flotantes, receptores, shell drain, Room |
| Compilación Release firmada | GitHub Actions (`:app:assembleRelease`) | Requiere Secrets en GitHub | APK Release firmado con `keyAlias = "upload"` |
| Dispositivo físico (Shizuku + Freeform) | Equipo real | Pendiente | Movimiento, resize OEM, minimización/restauración y estabilidad prolongada |
