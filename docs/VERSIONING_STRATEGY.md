# Estrategia de Versionado Automático y Reproducible — Skindows

## 1. Principios de diseño

1. **Sin números aleatorios ni edición manual de `versionCode`:** `app/build.gradle.kts` nunca incrementa ni genera valores al azar.
2. **Fuente única de verdad:** `version.properties` define la base semántica del proyecto:
   - `VERSION_MAJOR`, `VERSION_MINOR`, `VERSION_PATCH` (base actual: `1.0.0`).
   - `VERSION_CODE_BASE` (base entera actual: `100`).
3. **`versionCode` determinista, monótono y sin duplicados:**
   ```
   versionCode = VERSION_CODE_BASE + git_commit_count
   ```
   donde `git_commit_count = git rev-list --count HEAD` (con `fetch-depth: 0` en CI y Releases).
4. **Etiqueta y `versionName` automáticos únicos por cada actualización en `main` (`auto-release`):**
   ```
   versionName = {VERSION_MAJOR}.{VERSION_MINOR}.{VERSION_PATCH + git_commit_count}
   tag         = v{versionName}
   ```
   Ejemplo: con `1.0.0` base y 42 commits en `main` → `tag = v1.0.42`, `versionName = 1.0.42`, `versionCode = 142`.
5. **Cero incrementos dobles y cero publicaciones duplicadas en reintentos o simultáneos:**
   - Al **reintentar** un workflow (`run_attempt = 2, 3...`) sobre el mismo commit, `git_commit_count`, `versionCode`, `versionName`, `tag` y `commit_date_utc` son **idénticos**.
   - El job `publish-release` usa `concurrency: group: auto-release-publish-main` con `cancel-in-progress: false`.
   - Antes de crear el tag o el Release, comprueba si el tag ya existe en `origin`:
     - Si apunta al **exacto mismo commit** y el Release ya existe → omite sin duplicar.
     - Si apunta al mismo commit pero falta el Release → recupera y publica el Release faltante.
     - Si apunta a un **commit distinto** → falla con error (jamás sobrescribe tags ni APKs).
   - Las etiquetas creadas con `GITHUB_TOKEN` no disparan recursivamente otros workflows `on: push: tags`.
6. **Protección contra clones superficiales y regresiones:**
   - `scripts/resolve_version.py` exige `--require-git-history` en CI/Release y falla si falta `.git` o si el clone es *shallow*.
   - `--previous-release-version-code` verifica que el nuevo `versionCode` sea estrictamente mayor que el del último tag ancestro.
   - `gh release create` se ejecuta **sin** `--clobber` (nunca sobrescribe Releases ni APKs anteriores).

## 2. Modos soportados en `scripts/resolve_version.py`

| Contexto | Modo | Ejemplo `versionName` | Etiqueta GitHub | `versionCode` |
| --- | --- | --- | --- | --- |
| Local sin Git | `local` | `1.0.0` | *(ninguna)* | `100` |
| Local con Git | `local` | `1.0.0+a1b2c3d` | *(ninguna)* | `100 + N` |
| Pull Request #17 | `pr` | `1.0.0-pr.17.43+b2c3d4e` | *(no publica)* | `143` |
| Push a `main` (publicación automática) | `auto-release` | `1.0.42` | `v1.0.42` | `142` |
| Tag manual autorizado `v1.2.0` | `release` | `1.2.0` | `v1.2.0` | `100 + N` |

## 3. Metadatos incrustados y trazabilidad

Cada APK compilado incluye:
- En **`BuildConfig`**: `VERSION_CODE`, `VERSION_NAME`, `GIT_SHA`, `BUILD_DATE_UTC` (fecha UTC del commit) y `BUILD_NUMBER`.
- En **nombre de archivo**:
  - `Skindows-v<version>-vc<code>-debug-nondebuggable.apk` (+ `.sha256`)
  - `Skindows-v<version>-vc<code>-release.apk` (+ `.sha256`, si los Secrets de Release están configurados)
- En **`build-metadata.json`**: versión, `versionCode`, `tag`, `git_sha`, `commit_date_utc`, `workflow_build_timestamp_utc`, `build_number`, `run_attempt`, variantes y sumas SHA-256.
- En **la descripción del Release (`scripts/generate_release_notes.py`)**: versión, commit, cambios agrupados (novedades/mejoras, correcciones, otros cambios), resultados **reales** de pruebas Python y JUnit/Robolectric XML, SHA-256 y referencia a `Source code (zip)` y `Source code (tar.gz)` generados por GitHub.

## 4. Cómo verificar el versionado y las notas

```bash
python3 -m unittest discover -s scripts -p 'test_*.py' -v
```
