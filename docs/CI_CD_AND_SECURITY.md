# CI/CD, Publicación Automática y Seguridad — Skindows

Esta guía documenta la **publicación automática obligatoria en GitHub Releases** para cada actualización incorporada a `main`, sin necesidad de instalar Android SDK en tu equipo.

> Consulta [docs/VERSIONING_STRATEGY.md](VERSIONING_STRATEGY.md) para el detalle del versionado determinista y único.

---

## 1. Flujo automático en cada actualización a `main`

Workflow: `.github/workflows/ci.yml` (`Skindows Auto-Build & Auto-Release`).

Cada vez que un cambio entra a la rama `main`:

1. **`verify-and-build` (`permissions: contents: read`):**
   - Limpia cualquier carpeta `dist/` previa (nunca reutiliza APKs antiguos).
   - Comprueba el historial completo (`fetch-depth: 0`), JDK 21, Android SDK (`platforms;android-36.1`, `build-tools;36.0.0`), `gradlew`, `isDebuggable = false` y resolución de dependencias.
   - Ejecuta pruebas unitarias de versionado y notas (`scripts/test_resolve_version.py`).
   - Calcula automáticamente el nuevo `versionCode`, `versionName` y etiqueta única (`scripts/resolve_version.py --mode auto-release`), validando que `versionCode` sea estrictamente mayor que el último tag ancestro.
   - Ejecuta las pruebas Android (`:app:testDebugUnitTest`).
   - Compila el **APK Debug (`isDebuggable = false`)** (`:app:assembleDebug`).
   - Si los 3 Secrets de firma Release están configurados, compila también el **APK Release firmado** (`:app:assembleRelease`).
   - Verifica cada APK con `aapt2 dump badging` (`versionCode`, `versionName` exactos y ausencia de `application-debuggable` en Debug) y con `unzip -l` (sin `*.jks`, `*.keystore` ni `.env`).
   - Genera `.sha256` y `build-metadata.json`.
   - Sube artefactos de respaldo en Actions (**solo si todo pasó**) y los reportes XML JUnit para el siguiente job.
2. **`publish-release` (`needs: verify-and-build`, solo en `push` a `main`, `permissions: contents: write`):**
   - Descarga los APKs recién generados y los XML de prueba de **esta misma ejecución** y valida `git_sha`, `version_code` y `tag`.
   - Crea y sube una etiqueta anotada única apuntando al commit exacto (con protección contra duplicados y contra sobrescritura si el tag ya apuntara a otro commit).
   - Genera automáticamente la descripción en español (`scripts/generate_release_notes.py`) incluyendo cambios desde la etiqueta anterior, resultados **reales** de las pruebas Python y JUnit/Robolectric, checksums SHA-256 y enlace a los archivos `Source code (zip)` y `Source code (tar.gz)` de GitHub.
   - Publica la **GitHub Release** con el archivo **`.apk` adjunto directamente como asset descargable** (no como fragmento ni únicamente como artefacto de Actions), más `.sha256` y `build-metadata.json`.

> En **Pull Requests** hacia `main`, únicamente corre `verify-and-build` con `contents: read`; **no** se crean tags ni Releases desde PRs.

---

## 2. Permisos necesarios en GitHub (una sola vez)

En **Settings → Actions → General → Workflow permissions**:
- Mantén permisos mínimos (`Read repository contents and packages permissions` por defecto). El workflow solicita `contents: write` **únicamente** en el job `publish-release` y `release`.
- **No** necesitas instalar Android SDK en tu computadora: GitHub compila y adjunta el `.apk` directamente en la pestaña **Releases**.

---

## 3. Secrets opcionales (firma persistente / APK Release adicional)

En **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Para qué sirve |
| --- | --- |
| `DEBUG_KEYSTORE_BASE64` | *(Opcional)* Permite actualizar el APK Debug (`isDebuggable = false`) encima del anterior sin desinstalar. Si no se define, CI genera un `debug.keystore` efímero. |
| `RELEASE_KEYSTORE_BASE64` | *(Opcional en `ci.yml`, obligatorio en `release.yml`)* Keystore Release en Base64 (`keyAlias = "upload"`). |
| `RELEASE_STORE_PASSWORD` | Contraseña del keystore Release. |
| `RELEASE_KEY_PASSWORD` | Contraseña de la clave `upload`. |

### Cómo generar un keystore Release sin Android SDK
En cualquier terminal con Java (o GitHub Codespaces desde el navegador):
```bash
keytool -genkeypair -v -keystore skindows-release.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 skindows-release.jks > skindows-release.b64
```
Guarda el `.jks` y sus contraseñas de forma privada. **Nunca** los subas al repositorio.

---

## 4. Releases manuales opcionales (`.github/workflows/release.yml`)

Si alguna vez quieres publicar una versión SemVer manual específica (p. ej. `v2.0.0-rc.1`):
- Usa un tag que no exista todavía y dispara `.github/workflows/release.yml`.
- Los tags creados automáticamente por `ci.yml` con `GITHUB_TOKEN` **no** disparan `release.yml`, evitando duplicados.

---

## 5. Seguridad del proyecto

- **`StartFreeformReceiver`:** protegido por permiso de nivel `signature`, verificación de `intent.action` y validación regex de `packageName`/`activityName`, sin registro duplicado.
- **`RecentActivity` y `FloatingActivity`:** `android:exported="false"`.
- **Propiedades Gradle (`-Pskindows*`):** sanitizadas con regex en `app/build.gradle.kts`.
- **`my-upload-key.jks`:** fue eliminado del espacio de trabajo; `.gitignore` sigue excluyendo `*.jks`, `*.keystore`, `.env`, `.env.*` (manteniendo `.env.example`), `*.apk` y `*.aab`.
- **Sin fugas en Releases:** los keystores temporales se borran siempre (`if: always()`) y nunca se adjuntan ni suben.
