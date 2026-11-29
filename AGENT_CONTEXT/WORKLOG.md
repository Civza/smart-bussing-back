# Work Log (WORKLOG.md)

This document keeps a chronological record of work sessions, in-progress tasks, important
decisions, and pending items. This ensures context is never lost between sessions.

## Session: 2026-11-28 (Stripe payment flow, branch `payment-feature`)

**What was done:**
- Added `com.stripe:stripe-java:34.2.0` (pinned API version `2026-11-18.endive`). All config strictly from env: `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_SUCCESS_URL`, `STRIPE_CANCEL_URL`, `STRIPE_CHECKOUT_EXPIRA_HORAS`, `STRIPE_PRECIO_MENSUAL` / `_TRIMESTRAL` / `_ANUAL`. Blank key = payments disabled (503).
- `V3__contrato_stripe.sql`: `contrato` gets `contrato_lugar_id`, `plan`, `estado`, `stripe_session_id` (UNIQUE), `stripe_payment_intent_id`; drops `lugar.lugar_contrato_id` and its two FKs. `schema_backup.sql` updated. **Not applied to Supabase yet.**
- `Contrato` package: `PlanAnuncio`, `EstadoContrato`, `PlanPrecios`, `ContratoService`, `ContratoController` (`POST /api/v1/contrato/{id}/aprobar`, admin). Every transition is a guarded `UPDATE ... WHERE estado = <expected>`.
- `Stripe` package: `StripeCheckoutService` (hosted Checkout, card only, server-side price, idempotency key, clamped `expires_at`, signature verification), `StripeWebhookService` (completed+paid → ACTIVO, expired → CANCELADO, unknown session or metadata mismatch ignored), `StripeWebhookController` (`POST /api/v1/stripe/webhook`).
- Solicitud now requires `plan` and creates a `PENDIENTE_APROBACION` contract (response adds `id_contrato`). `payment_requested` moved from solicitud to approval, with `CHECKOUT_URL`, `PLAN`, `MONTO`, `LINK_EXPIRA`.
- New exceptions: `PaymentsUnavailableException` (503) and `PaymentProviderException` (502, message sanitized). Gitleaks rule for `whsec_`. Test prices in `application-test.properties` (non-secret).
- Tests: 43 unit tests across 6 classes. Integration: `StripeWebhookIntegrationTest` (real HMAC-signed events through MockMvc and the DB), `ContratoControllerIntegrationTest`; `SolicitudAnuncioControllerIntegrationTest` updated. The full suite (220) passes locally against in-memory H2 (Docker unavailable). `mvn -DskipTests verify` is clean.
- Caught during verification: `StripeWebhookService` was missing `@Autowired` on one of its two constructors (the app context would not start), and SpotBugs `CT_CONSTRUCTOR_THROW` (fixed by making `PlanPrecios` and `StripeCheckoutService` final).

- With user approval, applied V3 to SmartBussingREBUILD through JDBC (`.env` credentials). Precondition re-checked first: `contrato` had 0 rows, and `lugar` had 1 row (id 22, empresa 2, created after the 2026-11-27 check) with `lugar_contrato_id = null`, so the dropped column lost no data. Verified after: the new `contrato` columns (`contrato_lugar_id`, `plan`, `estado` NOT NULL), `contrato_stripe_session_id_key`, `fk_contrato_lugar`, `idx_contrato_lugar`; `lugar.lugar_contrato_id` and both old FKs are gone. Not recorded in Supabase's migration history (plain SQL).
- Note: lugar 22 has no contrato (submitted before `plan` existed), so it can't be approved or paid; it needs a new solicitud.

- Bug fix: the Checkout idempotency key was `contrato-checkout/{id}` while `expires_at` changes per attempt, so after one approval reached Stripe and then rolled back, every retry got "same key, different params" for 24 h (contract 3). The key is now `contrato-checkout/{id}/{expiresAtEpoch}`.
- Diagnosed "contract never activates after paying": no webhook request ever reached the local app (Stripe CLI not installed, no Dashboard destination). Configuration, not code.
- `application_approved` email: `StripeWebhookService` publishes `ContratoActivado` only when the guarded UPDATE changed a row (duplicates send nothing); `AnuncioEmailService.onContratoActivado` (AFTER_COMMIT) sends it with `PLAN`, `FECHA_INICIO`, `FECHA_FIN` (dd/MM/yyyy, Ensenada time), key `contrato-activo/{id}`. Added `SolicitudAnuncioRegistrada.de(Lugar)`, reused by `ContratoService`. Templates rewritten in `docs/email-templates/` to use only always-present variables. Tests pass (unit + H2 integration); verify clean.

**In progress / blockers:**
- CI not run yet for this change; the live schema now matches V3.
- Resend side (user): publish `application_approved` with `EMPRESA_NOMBRE`, `LUGAR_NOMBRE`, `LUGAR_TIPO`, `PLAN`, `FECHA_INICIO`, `FECHA_FIN`.
- Stripe side (user): create a webhook endpoint for `checkout.session.completed` and `checkout.session.expired` with API version `2026-11-18.endive`; set the env vars; set branding.
- Resend side (user): add `CHECKOUT_URL`, `PLAN`, `MONTO`, `LINK_EXPIRA` to the `payment_requested` template.

**Next steps by priority:**
1. Push `payment-feature` and check CI.
2. End-to-end in Stripe test mode: `stripe listen --forward-to localhost:8080/api/v1/stripe/webhook`, solicitud → approve → pay with `4242 4242 4242 4242` → `ACTIVO`.
3. Renewal of an existing Lugar's contract; endpoint listing active ads (`ACTIVO AND fecha_fin > now()`).

## Session: 2026-11-27 (Advertising request endpoint, branch `payment-feature`)

**What was done:**
- PR #20 and PR #19 are merged; `main` = `origin/main` (`869925f`).
- New public endpoint `POST /api/v1/anuncio/solicitud` (package `Anuncio`: DTO, response, service, controller). Validates with `InvalidDataException` (400). Finds Empresa by email and updates contact fields, or creates it. Creates the Lugar (`tipo` from request, default `Indefinido`; photos in `url_files`). Runs in one transaction.
- `Empresa` gained `logoUrl`, `contactoNombre`, `telefono`, `sitioWeb`. Added `database/migrations/V2__add_empresa_contact_fields.sql` and updated `schema_backup.sql`.
- Removed `/registrarLugar` (`RegistroLugarController`, `RegistroLugarDTO`, `RegistroLugarMapper` and its integration test), with user approval.
- Tests: `SolicitudAnuncioServiceTest` (7 pass locally), `SolicitudAnuncioControllerIntegrationTest` (2 tests, not run locally: Docker unavailable).

- With user approval, applied V2 to SmartBussingREBUILD (`rbbjolrpjyfgnwrhhqmx`) through JDBC with the `.env` credentials (no Supabase MCP in session). Verified: `empresa` now has `logo_url`, `contacto_nombre`, `telefono`, `sitio_web`; the 1 existing row is untouched. Not recorded in Supabase's migration history (applied as plain SQL).

- Designed the Stripe flow (not implemented): one independent `Contrato` per `Lugar` with `estado` (`PENDIENTE_PAGO`/`ACTIVO`/`CANCELADO`). Fixed plans live in code, paid with one-time Stripe Checkout and activated only by a signed webhook. Expiry is computed (`fecha_fin > now()`). Verified read-only: `contrato` and `lugar` are both empty in Supabase.
- Resend emails: added `com.resend:resend-java:4.32.0`. `SolicitudAnuncioService` publishes `SolicitudAnuncioRegistrada` after both saves. `Email/AnuncioEmailService` (`@TransactionalEventListener(AFTER_COMMIT)`) sends `user_confirm` + `payment_requested` to the company and `sb_team` to `RESEND_TEAM_EMAIL`, in one batch call with an idempotency key `solicitud-anuncio/{lugarId}`. Failures are logged (`event_type=email_send_failed`) and never fail the 201.
  - Variables: `SOLICITUD_ID`, `EMPRESA_NOMBRE`, `EMPRESA_EMAIL`, `CONTACTO_NOMBRE`, `EMPRESA_TELEFONO`, `LUGAR_NOMBRE`, `LUGAR_TIPO`, `LUGAR_DIRECCION` (nulls → "").
  - The SDK throws on a blank API key, so the client is only built when `RESEND_API_KEY` is set; blank = disabled (tests/CI).
  - Smoke-tested the SDK against a local fake server on the app classpath (Spring downgrades its Jackson to 2.18.3 and Kotlin stdlib to 1.9.25): works, body matches Resend's documented shape, no `subject` sent.
  - Added a gitleaks rule `resend-api-key`.
  - Fixed SpotBugs `EI_EXPOSE_REP` in `SolicitudAnuncioDTO.LugarData` (immutable copy of `url_fotos`); it would have failed `mvn verify` in CI.
- Tests: `AnuncioEmailServiceTest` (6) + `SolicitudAnuncioServiceTest` (8) pass; `mvn -DskipTests verify` clean.

**In progress / blockers:**
- Integration tests not run yet (Docker unavailable locally); CI will run them on push.
- Resend side (user): create and publish templates `user_confirm`, `sb_team`, `payment_requested` with the 8 variables and a default subject each; verify a sending domain; set `RESEND_API_KEY`, `RESEND_FROM`, `RESEND_TEAM_EMAIL`.

**Next steps by priority:**
1. Commit and push `payment-feature`, then check CI.
2. Send one real request with a test key and confirm the 3 emails in the Resend dashboard.
3. Implement the Stripe plan (V3 contrato migration, plans enum, Checkout, webhook) and add `CHECKOUT_URL` to `payment_requested`.
4. Point the web dashboard (`smart-bussing`) at `/anuncio/solicitud` if it used `/registrarLugar`; update the README line about `/registrarLugar`.

## Session: 2026-11-15 (Branch cleanup, DataFog merge, PR #20 CI diagnosis)

**What was done:**
- `transbordo-viaje`: reverted the audit sandbox commit `7c7f985` with `bcc9fd5` (removes `database/audit_seed.sql` and `docs/AUDIT_SANDBOX_SETUP.md`). Local only, not pushed.
- Confirmed `ciberseguridad` is fully contained in `DataFog` (0 unique commits).
- Created local `ciberseguridad` from `origin/ciberseguridad` and merged `DataFog` into it with `--no-ff`: `3954cbd`.
- Fast-forwarded local `main` to `origin/main`, then merged `ciberseguridad` with `--no-ff`: `4c8e4a5`. Local `main` is 30 commits ahead of `origin/main`. Not pushed.
- Read-only checks on Supabase project `SmartBussingREBUILD`: `usuario.rol` and `usuario_email_key` are missing; `on_auth_user_created` trigger exists but runs an older `handle_new_user()` that inserts into a non-existent `auth_id` column. 2 users, no duplicate emails, `usuario_sequence` exists.
- Diagnosed PR #20 (`DataFog` → `ciberseguridad`) CI failure: 171 tests, 37 errors, all in Spring-context integration tests, all caused by `Schema-validation: missing column [rol] in table [usuario]`. CI rebuilds `database/schema_backup.sql` by dumping the live DB (`secrets.DB_URL`), which lacks `rol`.
- Confirmed (read-only) that the CI dump matches SmartBussingREBUILD: same 16 public tables; the other project is paused.
- Found that PR #20 was opened against `main` (run 43532620827 at 00:12:42Z) and retargeted to `ciberseguridad` at 00:13:58Z. `tests.yml` only triggers on PRs into `main`, so new pushes to `DataFog` will not run CI on PR #20.
- With user approval, applied `V1__add_rol_and_supabase_oauth_sync.sql` to SmartBussingREBUILD as tracked migration `v1_add_rol_and_supabase_oauth_sync`. Verified: `rol` column and `usuario_email_key` exist; `handle_new_user()` replaced; `on_auth_user_created` trigger enabled. Existing users (2) set to `USER`.
- Admin: `juan.sandoval@cetys.edu.mx` existed in `auth.users` but had no `usuario` row (lost to the old broken trigger). Inserted the row from `auth.users` with `rol = 'ADMIN'`, `password = 'OAUTH_GOOGLE'` (`id_usuario` 70).
- Re-ran CI run 43532620827 (attempt 2): schema error gone. 171 tests, 4 failures, 0 errors, all `expected 200/201 but was 403` in `RutaControllerIntegrationTest.shouldCreateRutaAndReturn201`, `ParadaControllerIntegrationTest.shouldAddParadaAndReturn201`, `RegistroLugarControllerIntegrationTest.shouldRegistrarLugarAndReturn200`, `UsuarioControllerIntegrationTest.shouldGetAllUsuarios`.
- User confirmed the 4 endpoints are meant to be admin-only and explicitly approved changing the tests. On `DataFog`, rewrote the 4 tests to expect `403 Forbidden` (`info = "Forbidden"`, `error` present) when called without an admin identity:
  - `RutaControllerIntegrationTest.shouldReturn403WhenCreatingRutaWithoutAdmin`
  - `ParadaControllerIntegrationTest.shouldReturn403WhenAddingParadaWithoutAdmin`
  - `RegistroLugarControllerIntegrationTest.shouldReturn403WhenRegistrarLugarWithoutAdmin`
  - `UsuarioControllerIntegrationTest.shouldReturn403WhenGettingAllUsuariosWithoutAdmin`
- Added `ciberseguridad` to the `pull_request` trigger in `.github/workflows/tests.yml` so PR #20 runs CI.
- Verified locally with `./mvnw test-compile` (compiles). Integration tests not run locally (need the CI Postgres service).
- No production code changed.

- Committed on `DataFog`: `0e73360` (tests), `74399d3` (workflow trigger), `624fc05` (worklog). Pushed to `origin/DataFog`.
- PR #20 CI run 43749969498 on `624fc05`: 171 tests, 0 failures, 0 errors, BUILD SUCCESS.

**Next steps by priority:**
1. Merge PR #20 into `ciberseguridad`, then PR #19 into `main`.
2. Add tests for the admin happy path (request with an ADMIN identity returns 200/201).
3. Replace `X-User-Email` trust with server-side Supabase JWT verification.

## Session: 2026-11-04 (Role-Based Access Control, Supabase OAuth Sync & Database Hardening)

**What we implemented this session:**
- **Database & Supabase OAuth Sync Trigger**:
  - Restored and updated `database/schema_backup.sql` with the `rol VARCHAR(20) DEFAULT 'USER' NOT NULL` column and `usuario_email_key` unique constraint.
  - Authored `database/migrations/V1__add_rol_and_supabase_oauth_sync.sql` providing an idempotent migration script and the `public.handle_new_user()` trigger for automated Google OAuth sync from `auth.users` to `public.usuario`.
- **Spring Boot RBAC & Authorization Layer**:
  - Created `buss.smartbussingapi.Usuario.Rol` enum (`USER`, `ADMIN`).
  - Added `rol` attribute in `Usuario.java` and `UsuarioDTO.java`, updating `UsuarioService` and `GlobalControllerAdvice`.
  - Created `buss.smartbussingapi.Usuario.RoleAuthorizationService` with real-time MDC security auditing (`unauthorized_admin_access`, HTTP 403) for Wazuh SIEM detection.
  - Protected administrative endpoints (`POST /api/v1/ruta`, `POST /api/v1/parada`, `POST /api/v1/registrarLugar`, and `GET /api/v1/user`).
- **Web Dashboard Authorization & Supervisor Guard**:
  - Updated `AuthContext.jsx` in `smart-bussing` web to query backend role for the authenticated Google account.
  - Enhanced `ProtectedRoute.jsx` with an explicit "Acceso Denegado" view for non-admin accounts.
  - Injected `X-User-Email` header in `NewRoutePage.jsx` when submitting new GeoJSON route payloads.
- **Test Suite Verification**:
  - Created `RoleAuthorizationServiceTest.java` (5 unit tests).
  - Updated `UsuarioControllerTest.java` and `UsuarioServiceTest.java` (134 total unit tests passing with 0 failures).

**What is in progress:**
- Executing the SQL migration in Supabase and assigning the initial admin email.

**Blockers:**
- None.

**Next steps in priority order:**
1. Paste and run `database/migrations/V1__add_rol_and_supabase_oauth_sync.sql` in the Supabase SQL Editor.
2. Promote the primary supervisor to administrator via `UPDATE public.usuario SET rol = 'ADMIN' WHERE email = 'tu_correo@cetys.mx';`.
3. Log in via Google OAuth on the Web Dashboard and verify route creation.

## Session: 2026-11-04 (DataFog Core DLP, Content Moderation & Wazuh SIEM Integration)

**What we implemented this session:**
- **Gitleaks Secret Scanning**: Configured `.gitleaks.toml` to detect Mapbox secret tokens (`sk.*`) and PostgreSQL credentials, while allowlisting `.dummy` mock tokens in test resources.
- **DataFog Core Sidecar Microservice**: Created `dlp-service/` (FastAPI, Dockerfile, `banned_words.txt`, `export_anonymizer.py`, and `docker-compose-dlp.yml`) for offline PII detection and profanity filtering.
- **Spring Boot DLP Validation Service**: Implemented `DlpValidationService.java` with Spring `@Autowired` injection, timeouts via `SimpleClientHttpRequestFactory`, and local fallback check if the sidecar service is offline.
- **Route Report Interception**: Integrated DLP validation inside `ReporteRutaService.java` when creating route reports (`POST /api/v1/reporteRuta/{id_ruta}`), throwing `DlpViolationException` before database persistence.
- **Information Leakage & Error Sanitization (CWE-209)**: Hardened `application.properties` with `server.error.include-message=never` and updated `GlobalControllerAdvice.java` to sanitize HTTP 500 error messages and cleanly handle malformed JSON.
- **Security Audit & Wazuh Logging**: Refined `SecurityAuditFilter.java` to prevent overwriting `security_alert` on HTTP 400 responses, ensuring structured JSON logs (`event_type: "security_alert"`, `threat_type: "OBSCENE_CONTENT"`) flow into `logs/smart-bussing.json`.
- **Wazuh SIEM Rules**: Documented Policy 4, rules `100110` (DLP Alert Level 10) and `100111` (Flood/Abuse Level 12), and `wazuh-logtest` test cases in `README.md`.
- **Architecture Flow Diagrams Skill**: Created `AGENT_CONTEXT/skill-flow-diagrams/SKILL.md` standardizing Mermaid sequence diagrams for system lifecycle and request tracing.
- **Comprehensive Test Suite**: Added `DlpValidationServiceTest.java` and updated `ReporteRutaServiceTest.java` (129 unit tests passing with 0 failures).

**What is in progress:**
- Ready for deployment and verification on staging/production environments.

**Blockers:**
- None.

**Next steps in priority order:**
1. Start the DataFog sidecar service (`docker compose -f docker-compose-dlp.yml up -d` or `uvicorn main:app --port 8000`).
2. Add custom regional slang / banned words to `dlp-service/banned_words.txt` if needed.
3. Verify rule `100110` firing in Wazuh Dashboard with the `wazuh-logtest` payload from `README.md`.

## Session: 2026-05-04 (Integration Testing & Agent Setup)

**What we implemented this session:**
- Generated `AGENT_CONTEXT` core files (`CLAUDE.md`, `SPEC.md`, `WORKLOG.md`, `REFERENCES.md`).
- Established the `generate-integration-tests` skill to standardize testing.
- Created comprehensive integration tests for all controllers (`Usuario`, `Viaje`, `Parada`, `Lugar`, `Interesado`, `RegistroLugar`, `ReporteRuta`, `Ruta`).
- Refined the test suite to execute against a containerized PostgreSQL instance (`docker-compose-test.yml`).
- Fixed a major JSON infinite recursion bug in `Coordenadas` that prevented proper endpoint serialization.

**What is in progress:**
- Transitioning to feature development now that test harnesses are in place.

**Blockers:**
- None.

**Next steps in priority order:**
1. Start implementing the first planned `/new-feature` with the testing workflow verified.
2. Consider adding CI/CD pipelines to run the Docker tests automatically.

## Session: 2026-05-04 (Initial Setup)

**What we implemented this session:**
- Created the four agent context files: `CLAUDE.md`, `SPEC.md`, `WORKLOG.md`, `REFERENCES.md`.
- Defined the project architecture and initial tech stack.
- Established custom agent commands.

**What is in progress:**
- Initializing the core database schema and JPA entities.

**Blockers:**
- None.

**Next steps in priority order:**
1. Verify local dev servers start without errors (frontend + backend).
2. Set up the database schema with initial models.
3. Implement the first feature with `/new-feature`.

---
*(Add new sessions above this line to maintain reverse-chronological order.)*
