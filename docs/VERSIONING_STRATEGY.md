# Estrategia de Versionado Automático y Reproducible — Skindows

## 1. Principios de diseño

1. **Sin números aleatorios ni edición manual de `versionCode`:** `app/build.gradle.kts` nunca incrementa ni genera valores al azar.
2. **Fuente única de verdad:** `version.properties` define la base semántica del proyecto:
   - `VERSION_MAJOR`, `VERSION_MINOR`, `VERSION_PATCH` (versión SemVer base actual: `1.0.0`).
   - `VERSION_CODE_BASE` (base entera actual: `100`).
3. **`versionCode` determinista, monótono y sin duplicados:**
   ```
   versionCode = VERSION_CODE_BASE + git_commit_count
   ```
   donde `git_commit_count = git rev-list --count HEAD` (con `fetch-depth: 0` en CI/Release).
4. **Cero incrementos dobles en reintentos o ejecuciones simultáneas:**
   - Al **reintentar** un job fallido (`run_attempt = 2, 3...`) sobre el mismo commit, `git_commit_count` no cambia: el `versionCode`, el `versionName` y la fecha del commit (`commit_date_utc`) son **idénticos**.
   - Si `ci.yml` y `release.yml` se ejecutan **simultáneamente** sobre el mismo commit, ambos obtienen exactamente el mismo `versionCode` sin escribir commits adicionales ni generar bucles.
   - Al publicar una **nueva actualización** en `main`, `git_commit_count` aumenta al menos en `+1`, garantizando un `versionCode` estrictamente mayor.
5. **Protección contra clones superficiales y regresiones:**
   - En CI y Release (`--require-git-history`), `scripts/resolve_version.py` falla de inmediato si falta `.git` o si el repositorio es *shallow* (`fetch-depth != 0`).
   - En Release, `--previous-release-version-code` verifica que el `versionCode` sea estrictamente mayor que el último Release publicado.
6. **Sin sobrescritura de versiones ni artefactos anteriores:**
   - Cada artefacto de GitHub Actions usa un nombre único e inmutable:
     `skindows-v<version_name_slug>-vc<version_code>-<short_sha>-run<build_number>-a<run_attempt>`
   - En `release.yml`, `gh release create` se ejecuta **sin** `--clobber` y falla si el tag/Release ya existe.

## 2. Formato de `versionName` (SemVer 2.0.0)

| Contexto | Modo | Ejemplo de `versionName` | `versionCode` |
| --- | --- | --- | --- |
| Compilación local sin Git | `local` | `1.0.0` | `100` |
| Compilación local con Git | `local` | `1.0.0+a1b2c3d` | `100 + N` |
| Push a `main` / `workflow_dispatch` | `ci` | `1.0.0-build.42+a1b2c3d` | `142` |
| Pull Request #17 | `pr` | `1.0.0-pr.17.43+b2c3d4e` | `143` |
| Tag autorizado `v1.0.0` | `release` | `1.0.0` | `100 + N` |
| Pre-release autorizado `v1.1.0-rc.1` | `release` | `1.1.0-rc.1` | `100 + N` |

> En modo `release`, el script rechaza tags sin prefijo `v`, con formato SemVer inválido o inferiores a `VERSION_MAJOR.VERSION_MINOR.VERSION_PATCH` en `version.properties`.

## 3. Metadatos incrustados y trazabilidad

Cada APK compilado incluye:
- En **`BuildConfig`**: `VERSION_CODE`, `VERSION_NAME`, `GIT_SHA`, `BUILD_DATE_UTC` (fecha UTC del commit para reproducibilidad) y `BUILD_NUMBER`.
- En el **nombre de archivo**:
  - `Skindows-v<version>-vc<code>-debug-nondebuggable.apk` (+ `.sha256`)
  - `Skindows-v<version>-vc<code>-release.apk` (+ `.sha256`)
- En **`build-metadata.json`** adjunto al artefacto y al Release: versión, `versionCode`, `semver_base`, `git_sha`, `git_short_sha`, `git_ref`, `commit_count`, `commit_date_utc`, `workflow_build_timestamp_utc`, `build_number`, `run_attempt`, variantes compiladas, nombres exactos y sumas SHA-256.

## 4. Cómo subir de versión `MINOR` o `MAJOR`

1. Edita únicamente `version.properties` (por ejemplo, cambia `VERSION_MINOR=1`, `VERSION_PATCH=0`).
2. **No** bajes ni reinicies `VERSION_CODE_BASE`; `versionCode` seguirá creciendo de forma continua y monótona.
3. Haz commit y push a `main`: CI compilará y subirá los artefactos actualizados automáticamente.
4. Para un lanzamiento oficial, crea el tag correspondiente (`v1.1.0`) solo cuando lo autorices.

## 5. Verificación automatizada

El script `scripts/resolve_version.py` usa solo la librería estándar de Python 3 (sin Android SDK) y cuenta con pruebas unitarias en `scripts/test_resolve_version.py`:

```bash
python3 -m unittest discover -s scripts -p 'test_*.py' -v
```

Las pruebas cubren incrementos secuenciales sin duplicados, reintentos sin doble incremento, coincidencia `ci`/`release` sobre el mismo commit, validación de tags SemVer, rechazo de clones superficiales, rechazo de `versionCode` no monótono, modo `pr` y fallback local sin `.git`.
