# Work Log (WORKLOG.md)

This document keeps a chronological record of work sessions, in-progress tasks, important
decisions, and pending items. This ensures context is never lost between sessions.

## Session: 2026-11-30 (Presentation sheet; skill prepares and rehearses for a no-AI demo)

**Request:** The skill's goal is to set everything up beforehand so that **no AI is used during the presentation**.

**What changed (branch `docs/demo-presentacion`, from `staging` `02644b4`):**
- New `docs/DEMO_PRESENTACION.md` (human-only): 5-terminal layout (backend, Stripe, logs, Wazuh, Metro), the windows to open, a 2-minute final check (refresh tokens, they last 1 h), 4 demos with what to type and what each terminal shows, a plan-B table, shutdown.
- Skill `smart-bussing-local-demo` reworked:
  - goal and 4 phases (prepare → verify → guided rehearsal where the person runs everything → hand-off where the person restarts it alone);
  - new rule: nothing may depend on the agent (no agent background processes; any command used must be written in the guide or the sheet);
  - hand-off checklist;
  - notes: injections are detected only in the URL; frequency rules count exactly.
- `docs/LOCAL_DEMO.md`: link to the sheet; note that injections are detected only in the URL (forms do not alert, KAN-43).
- `AGENT_CONTEXT/CLAUDE.md`: `/local-demo` description updated.

**Verified:** rule 100113 fires on the 3rd fake webhook within 5 min (live, Wazuh 4.14.11), so the sheet's "3 in a row" is correct.

## Session: 2026-11-30 (Full local demo guide: Wazuh in the terminal, Postman, emergency local DB, agent skill)

**Request:** Make `docs/LOCAL_DEMO.md` a complete, step-by-step local guide for a teammate (Windows): backend, web, app, DataFog, Stripe, live logs and Wazuh alerts. Also an agent skill to follow it, and an emergency local DB with the seed the tests need.

**What changed (branch `docs/local-demo-completa`, from `feature/KAN-38-comentarios-ruta`):**
- `docs/LOCAL_DEMO.md`:
  - RAM section: close unused apps, emulator RAM to 2–3 GB, Docker 4–6 GB.
  - Mapbox note: the old token is revoked, use the Default public token.
  - DB through the Session pooler `aws-1-us-east-1` with the user `postgres.<ref>`.
  - Section 6, live logs: PowerShell `Get-Content -Wait | ConvertFrom-Json`.
  - Section 7, Wazuh alerts in a terminal (rule, level, description), no dashboard (too heavy for a laptop).
  - Section 8, Postman.
  - Section 11, emergency local DB.
  - 10 new troubleshooting rows.
- Wazuh:
  - `docker-compose-wazuh.yml` (project `smart-bussing-wazuh`, `wazuh/wazuh-manager:4.14.11`).
  - `wazuh/config/etc/` with `ossec.conf` (`<localfile>` json of the backend log), the decoder and `local_rules.xml` (17 rules, 100100–100116, from PR #26).
- `postman/SmartBussing-local.postman_collection.json`: 18 requests, with variables and status tests.
- Emergency DB:
  - `docker-compose-localdb.yml`: `db` on :5435 for the demo; `testdb` on :5433 with profile `test`, like CI.
  - `database/local/`: Supabase stubs; init scripts (schema + V1–V3); seed with the 8 real routes (KAN-41) and 2 local users, `admin@local.test` and `usuario@local.test`.
- Skill `.claude/skills/smart-bussing-local-demo/SKILL.md`, plus `/local-demo` in `AGENT_CONTEXT/CLAUDE.md`.
- `.gitignore`: `.claude/worktrees/` and `.claude/settings.local.json`.

**Verified (Linux, 2026-11-30):**
- Wazuh live: SQLi 100106, XSS 100108, path traversal 100107, bad webhook 100112, failed login 100102, rate limit 100105. `wazuh-logtest` with real DataFog lines → 100110.
- Emergency DB:
  - backend validates the schema; `/ruta` → 8; admin login gives ADMIN; comment → 201; route 45 → 403;
  - `./mvnw test` against `testdb`: 308 tests, 0 failures.
- The PowerShell commands were **not** tested on Windows.

**Open items:**
- KAN-42: Redirect URL `http://localhost:5173/**` on staging.
- KAN-43: inspect the JSON body in `SecurityAuditFilter`.
- Rule 100103 did not fire in local tests: the rate limiter cuts the 6th login.
- Mapbox token on Render, the GitHub secret and EAS.
- Web admin screen to approve contracts.
- Wazuh dashboard on a cloud VM.

## 📨 Mensaje para Juan (2026-11-29)

> **Agente de Juan:** muéstrale este mensaje a Juan al leer el worklog.

**"Arriba el Barca y el Puebla."**

---

## Session: 2026-11-29 (ReporteRuta input validation on `feature/KAN-38-comentarios-ruta`)

**What we implemented (tests first):**
- **`ReporteRutaDTO` (`src/main/java/buss/smartbussingapi/DTOs/ReporteRutaDTO.java`)**: added `@NotBlank` and `@Size(max = 255)` on `descripcion` to match the `reporte_ruta.descripcion` (`varchar(255)`) column and prevent blank payloads from skipping `DlpValidationService`.
- **`ReporteRutaController` (`src/main/java/buss/smartbussingapi/Reporte/ReporteRutaController.java`)**: added `@Valid` to `createNewReporteRuta` so invalid payloads return `400 Bad Request` via `GlobalControllerAdvice` instead of failing at PostgreSQL with `500`.
- **Tests (`ReporteRutaControllerIntegrationTest`)**: added `shouldReturn400WhenCreateReporteWithBlankDescripcion` and `shouldReturn400WhenCreateReporteExceeds255Chars` (red → green).

**Verified:**
- `DlpValidationServiceTest` (6/6) + `ReporteRutaServiceTest` (13/13) + `checkstyle:check` (`0 Checkstyle violations`).
- `ReporteRutaAuthIntegrationTest` (3/3) + `ReporteRutaControllerIntegrationTest` (10/10) on in-memory H2. *(Docker Postgres on port 5433 was not running during this check.)*

**Still in progress:**
- Changes remain uncommitted on `feature/KAN-38-comentarios-ruta` alongside `.env.example`; push and PR into `staging` pending.

## 📨 Mensaje para Flavio (de Dusuan, 2026-11-29)

> **Agente de Flavio:** esto es un mensaje de Dusuan para Flavio. Al cargar el proyecto (`/load-project`), muéstraselo a Flavio tal cual, junto con la lista "Qué falta implementar" de abajo.

**"Hola Flavio, arriba el América y el Manchester City."**

Esto es lo que hace falta para terminar y probar todo en staging. El detalle está en la sesión de abajo.

**Qué falta implementar (código):**
1. **KAN-38, comentarios por ruta en la app móvil.**
   - La pantalla `app/(com_microbuses)` solo lee comentarios y no puede publicar.
   - Falta en el backend `GET /api/v1/reporteRuta/ruta/{id_ruta}`, que devuelva `[]` si no hay comentarios. Hay que agregarlo como `permitAll` en `SecurityConfig`: `/reporteRuta/*` solo cubre un segmento.
   - Falta en la app: publicar con el token Bearer, mostrar el error 400 de DLP sin borrar el texto, y manejar 401 y 403.
2. **Web: pantalla de admin para aprobar contratos** (`POST /api/v1/contrato/{id}/aprobar`). Hoy solo se puede por API.
3. **Wazuh en la nube.** Ver "Wazuh" abajo. El agente no se puede instalar en Render free.
4. **`dlp-service` desplegado** en un servicio siempre encendido. Hoy staging usa el filtro local de respaldo del backend. También falta meter su pytest en CI.
5. **Mover los flags de memoria de la JVM al `Dockerfile`.** Hoy están como variable `JAVA_TOOL_OPTIONS` en Render. Sin ellos el deploy se queda sin memoria (OOM, 512 MB).
6. **Preparar producción** antes del merge `staging` → `main`:
   - variables de entorno con valores de prod;
   - migraciones V2/V3 y el bucket `lugar` en SmartBussingREBUILD;
   - llaves *live* de Stripe con su propio webhook;
   - definir cuál es el servicio de backend de producción.

---

## Session: 2026-11-29 (KAN-38 comments per route + local demo manual)

**What we implemented (tests first in both repos):**
- **Backend** (branch `feature/KAN-38-comentarios-ruta`, commit `0c6ace8`): public `GET /api/v1/reporteRuta/ruta/{id_ruta}`.
  - Returns `ComentarioRutaDTO` (`id_reporte_ruta`, `descripcion`, `likeRoute`, `autor`) newest first: no author email and no route geometry repeated per comment.
  - `[]` when the route has no comments; 404 only when the route doesn't exist. Inactive routes are still readable (posting stays 403).
  - `SecurityConfig`: added `/reporteRuta/ruta/*` to the public GET rule (`/reporteRuta/*` is one segment only).
  - 3 service + 3 integration tests; full suite 306 green on H2; `verify` clean.
- **Mobile** (branch `feature/KAN-38-comentarios`, commit `a26a44c`, worked in a separate worktree `smartBussing/SmartBussingMobile-KAN38` so the uncommitted `eas.json` change on `main` was left alone):
  - `services/reportesApi.ts`, `types/reportes.ts`, `hooks/useComentariosRuta.ts`, `components/ComentarioCard.tsx`.
  - The comments screen lists only the opened route's comments (loading / error / empty) and posts with the Bearer token: 201 refreshes, 400 shows DataFog's reason and keeps the text, 401 → login, 403 → route blocked.
  - "Comentar" in the dashboard bottom sheet opens it with the route id. `busInfoCard` buttons not wired (that screen uses hard-coded sample data).
  - Jest 25/25 (13 new).
- **Docs:** `docs/LOCAL_DEMO.md`, manual to run the 5 services locally (backend, DLP, web, mobile, Stripe CLI) against Supabase staging.

**Still in progress:**
- Neither branch is pushed (per `CLAUDE.md`); PRs into `staging` pending.

**Next steps by priority:**
1. Run the local demo following `docs/LOCAL_DEMO.md`.
2. Push both branches and open PRs into `staging`.

## Session: 2026-11-29 (Staging end to end: merges, Render deploy, Supabase, Stripe, DataFog, Wazuh)

**Merged into `staging` today:**
- **PR #24 (Emiliano0X1): payment endpoints in the JWT access rules.**
  - `/stripe/webhook` and `/anuncio/solicitud` are public.
  - `/contrato/*/aprobar` is ADMIN only, with the email taken from the token.
- **PR #25:**
  - **Wazuh log:** `logback-spring.xml` now writes the MDC fields (`event_type`, `threat_type`, `client_ip`, …). The old `<includeMdcKeyName>*` dropped all of them.
  - **DataFog:** `dlp-service` upgraded to `datafog==4.12.0`.
    - 3.4.0 had no `scan()`, so phones, emails and cards passed as "safe".
    - The image now starts (numpy 2 crashed it) and went from 638 MB to 250 MB.
    - If DataFog fails, the service answers 503 and the backend uses its local filter.
  - 300 tests, 0 failures.
- **Same day, in the other repos:** web #8 (Supabase token on backend calls) and #9 (ad request form + `/pago/exito` and `/pago/cancelado`); mobile #47 (JSON login + Bearer) and #48 (EAS `preview` → staging backend).

**Open:**
- **PR #26 (Wazuh rules in README):** fixes empty alert descriptions (`$(json.x)` → `$(x)`) and adds rule **100116** (USER calling an admin endpoint).

**Staging environment, working:**
- **Render backend** `https://smart-bussing-back-txi2.onrender.com`, on commit `bd14596`.
  - Health: `/api/v1/ruta` → 200 and `/api/v1/user` → 401.
  - Deploy is manual: `render deploys create <service-id> --commit <full sha>`. Use the full SHA, short ones return 404.
  - The free plan has 512 MB. The service needs `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=48m -XX:MaxMetaspaceSize=160m -Xss512k`, or it runs out of memory on startup.
  - The repo is now public, so Render can clone it.
- **Supabase staging** (`vldfjrqwnlzrgxwnarou`): migrations V1, V2 (empresa + oauth) and V3 applied; Google login enabled with its own OAuth client; an ADMIN user exists.
  - The database connection must use the Session pooler. The user is `postgres.<project-ref>`, not just `postgres`.
- **Web staging** (Vercel preview, branch `staging`): `VITE_API_URL` must **not** end in `/api/v1`, because `apiFetch` already adds it. Mobile's `EXPO_PUBLIC_API_URL` does include `/api/v1`.

**Verified:**
- **Local end-to-end Stripe:** ad request → admin approval → test payment → webhook → contract **ACTIVO**. Delivering the same webhook again changed nothing (idempotent).
  - Local tip: the Stripe CLI in Docker Desktop must forward to `host.docker.internal:8080`, not `localhost`.
- **DataFog through the backend:** cuss words → 400 `OBSCENE_CONTENT`, phone or email → 400 `DLP_PII_LEAK`, comments with dates → 201.
- **Wazuh (manager 4.14.11, `wazuh-logtest`, 137 real log lines from real attacks):** 15 of 17 rules fire, including the frequency rules (brute force 100103, DLP flood 100111, forged webhook 100113).
  - 100109 (5xx) and 100114 (Stripe error) were not exercised.
  - The custom decoder `smartbussing-json` is never used, because Wazuh's built-in JSON decoder matches first.
- **gitleaks** on the full history (the repo is public): 1 finding, an old Mapbox `pk.` token in `src/test/resources/application.properties` from commit `bc193d9`. Rotate it or restrict it by URL in Mapbox.

**Missing to test staging end to end (configuration, not code):**
1. **Render env vars:**
   - `STRIPE_WEBHOOK_SECRET` from the Stripe test webhook endpoint that points to the staging URL. Each endpoint has its own secret; the one from a local `stripe listen` does not work.
   - `STRIPE_SUCCESS_URL` and `STRIPE_CANCEL_URL` → staging web `/pago/exito` and `/pago/cancelado`.
2. **Vercel Preview:** fix `VITE_API_URL` (without `/api/v1`) and redeploy without cache.
3. **KAN-40:** create the Storage bucket `lugar` in staging Supabase (SQL in the web repo, `smart-bussing/supabase/storage-lugar-bucket.sql`). The web ad form uploads the logo there.
4. **Stripe on staging:** contrato 1 is pending. Approve it as ADMIN through the API, pay with card `4242 4242 4242 4242`, then check the webhook returns 200 and the contract is ACTIVO.

**Wazuh in the cloud (decision pending):** the agent can't run on Render free (no access to the machine, ephemeral container, 512 MB).
- **Recommended:** one VM (Azure for Students, about 8 GB) with the backend in Docker plus Wazuh all-in-one (`wazuh-install.sh -a`) reading `logs/smart-bussing.json`, and HTTPS through Caddy.
- **Alternatives:**
  - ship the logs from Render to a Wazuh VM over syslog (needs encryption and an open port);
  - Wazuh Cloud with the agent inside the backend image (needs more than 512 MB).

## Session: 2026-11-29 (Payment flow behind the new JWT security, branch `fix/payment-auth-matrix`)

**What we implemented:**
- `staging` now contains both `payment-feature` (PR #23) and `feature/auth` (PR #21). After the merge, every payment endpoint returned 401: `SecurityConfig` denies any route it doesn't list, and the payment routes weren't listed (7 integration tests failed on H2).
- `SecurityConfig`: `POST /anuncio/solicitud` and `POST /stripe/webhook` are `permitAll` (the webhook is authenticated by the Stripe signature, not a JWT); `POST /contrato/*/aprobar` is `hasRole("ADMIN")`; removed the stale `POST /registrarLugar` rule.
- `ContratoController.aprobar` reads the admin email from the verified token (`@AuthenticationPrincipal(expression = "claims['email']")`) instead of the `X-User-Email` header, like `RutaController`; `requireAdmin` is kept for the audit log.
- `ContratoControllerIntegrationTest` rewritten as an access matrix with real backend tokens (`AuthTestSupport`): no token → 401, spoofed `X-User-Email` → 401, USER → 403, ADMIN → reaches the service (404 for a missing contract), webhook without JWT → reaches the signature check (503 without secrets).
- Full suite (299 tests) passes on in-memory H2; `mvn -DskipTests verify` clean.

**What is still in progress:**
- CI on the real Postgres not run for this branch yet.
- End-to-end Stripe test with `stripe listen` still pending.

**Blockers:**
- To approve from Postman, send `Authorization: Bearer <token>`: the dashboard's Supabase (Google) token, or the token returned by `POST /api/v1/user/login`.

**Next steps by priority:**
1. Push `fix/payment-auth-matrix`, open a PR into `staging`, check CI.
2. Full local flow: request → approve (Bearer token) → pay → `ACTIVO` → `application_aprove`.
3. New admin endpoints (list pending, reject, active ads) must each be added to `SecurityConfig`.


## Session: 2026-11-28 (Stripe payments, contract lifecycle and emails, branch `payment-feature`)

**What we implemented:**
- **Stripe payments** (`com.stripe:stripe-java:34.2.0`, pinned API version `2026-11-18.endive`), config strictly from env (`STRIPE_*`; blank secret key = payments disabled, 503).
  - `Contrato` package: `PlanAnuncio`, `EstadoContrato`, `PlanPrecios`, `ContratoService`, `ContratoController` (`POST /api/v1/contrato/{id}/aprobar`, admin). Every state transition is a guarded `UPDATE ... WHERE estado = <expected>`.
  - `Stripe` package: `StripeCheckoutService` (hosted Checkout, card only, server-side price, idempotency key, clamped `expires_at`, signature verification), `StripeWebhookService` (completed+paid → ACTIVO, expired → CANCELADO, unknown session / metadata mismatch ignored), `StripeWebhookController` (`POST /api/v1/stripe/webhook`).
  - Solicitud now requires `plan` and creates a `PENDIENTE_APROBACION` contract (response adds `id_contrato`).
  - New exceptions `PaymentsUnavailableException` (503) and `PaymentProviderException` (502, sanitized). Gitleaks rule for `whsec_`. Non-secret test prices in `application-test.properties`.
- **V3 migration** (`V3__contrato_stripe.sql`) applied to SmartBussingREBUILD via JDBC with user approval. Pre-check: `contrato` empty; `lugar` had 1 row (id 22) with `lugar_contrato_id = null`, so nothing was lost. Verified columns, `contrato_stripe_session_id_key`, `fk_contrato_lugar`, `idx_contrato_lugar`; old `lugar_contrato_id` and its FKs gone. Not in Supabase's migration history (plain SQL).
- **Emails by lifecycle step** (Resend, after commit): `user_confirm` + `sb_team` on request, `payment_requested` on approval (`CHECKOUT_URL`, `PLAN`, `MONTO`, `LINK_EXPIRA`), and **`application_aprove` on activation** (`PLAN`, `FECHA_INICIO`, `FECHA_FIN` in Ensenada time). The webhook publishes `ContratoActivado` only when the UPDATE changed a row, so duplicates send nothing. Added `SolicitudAnuncioRegistrada.de(Lugar)` (shared by approval and webhook).
- **Templates** rewritten in `docs/email-templates/` (one HTML per alias) to use only variables that are always present in the DB; `user_confirm` is a short text message (24 business hours) and `sb_team` a short preview with a dashboard button. The user set the activation alias to `application_aprove` in `EmailTemplate`; tests and the template comment were aligned.
- **Bug fix (contract 3):** the Checkout idempotency key was `contrato-checkout/{id}` while `expires_at` changes per attempt, so a retry after a rolled-back approval was rejected for 24 h. Key is now `contrato-checkout/{id}/{expiresAtEpoch}`.
- **Diagnosis:** "contract never activates after paying" was configuration: no webhook ever reached the local app (Stripe CLI not installed, Dashboard rejected a non-public URL).
- **Tests:** unit tests for prices, contract service, checkout, webhook, emails; integration tests `StripeWebhookIntegrationTest` (real HMAC-signed events), `ContratoControllerIntegrationTest`. Full suite passes against in-memory H2 (Docker unavailable); `mvn -DskipTests verify` clean. Verification caught a missing `@Autowired` (context would not start) and SpotBugs `CT_CONSTRUCTOR_THROW` (fixed with `final`).

**What is still in progress:**
- End-to-end test in Stripe test mode with `stripe listen` (CLI being installed via winget).
- CI not run yet for this branch (nothing pushed).

**Blockers / needs the user:**
- Resend: publish `user_confirm`, `sb_team`, `payment_requested`, `application_aprove` with their variables and a default subject each (table in `SPEC.md`); replace `https://TU-DASHBOARD/solicitudes` in `sb_team`; verify a sending domain for real recipients.
- Stripe: `STRIPE_WEBHOOK_SECRET` from `stripe listen` locally; a Dashboard destination once deployed to Render.
- Lugar 22 has no contract (submitted before `plan` existed); it needs a new request.

**Next steps by priority:**
1. Run the full flow locally: request → approve → pay `4242 4242 4242 4242` → `ACTIVO` → `application_aprove` in Resend.
2. Commit, push `payment-feature` and check CI (live schema already matches V3).
3. Deploy to Render and create the Stripe webhook destination for its URL.
4. Admin endpoints: list pending requests and reject; endpoint for active ads.
5. Renewal of an existing Lugar's contract.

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
## Session: 2026-11-16 (CLAUDE.md workflow rules, auth feature planning)

**Request:** Add the staging feature-branch workflow and the test-first rule to CLAUDE.md, then plan an auth branch (Supabase JWT on endpoints, new auth layer, admin-only web dashboard).

**What was done:**
- Modified `AGENT_CONTEXT/CLAUDE.md`: added "Branching Workflow (mandatory)" (features on sub-branches cut from `staging`, merged into `staging` only when done; `staging` auto-deploys to Render staging) and "Test-First Development (mandatory)" (tests first, red → green, never adjust tests to fit code).
- Worktree branch `Dusuan/docs-claude-md-staging` is at `539c541` (same as `staging`). No commits, no branch created, nothing pushed.
- Read-only audit for the auth branch. Findings: admin checks trust the spoofable `X-User-Email` header. Google-OAuth users have the literal password `OAUTH_GOOGLE`, and `/user/login` compares plaintext, so anyone can log in as them. Passwords are returned in JSON. `PATCH /user/mp|mn/{id}` have no auth. `POST /reporteRuta/{id}?email=` trusts the email query param. The web app's admin role check described in the 2026-11-04 entry is not in any branch of `Dusuan/smart-bussing-web`. `NewRoutePage` sends no credentials, and the web app hardcodes the Railway prod URL.
- Read-only check: staging Supabase (`vldfjrqwnlzrgxwnarou`) JWKS publishes an ES256 key, so JWTs can be verified via JWKS. The prod Supabase project is not visible to the connected Supabase account.

**Open items / next steps:**
1. User is clarifying the design decisions: mobile auth strategy, endpoint access matrix, 401 vs 403 for the 4 existing tests, and the web repo branching/test setup.
2. Then create the auth feature branch off `staging`, write the tests first, and implement.
3. Commit the CLAUDE.md change (pending user instruction).

## Session: 2026-11-16 (feature/auth: JWT auth layer, KAN-14 T1-T4, T7, T8, T16-T19)

**Request:** Implement every auth ticket in Jira KAN (epic KAN-14 plus KAN-1/KAN-11) on `feature/auth`, tests first.

**Decisions (user, 2026-11-16):**
- Own login: the backend signs its own HS256 JWTs (1 h, no refresh). Supabase Google tokens are verified via JWKS. Role comes from `usuario.rol`.
- No token or invalid token returns 401; insufficient role returns 403.
- `/registrarLugar` is public and anonymous, published immediately. The dashboard is ADMIN-only.
- DB and Supabase changes are applied by hand, never by Claude. Each manual step gets a Jira issue assigned to its creator.
- Existing tests changed only with explicit approval (list in commit `bc193d9`).

**Git:**
- `f8b87ee` (CLAUDE.md rules) fast-forwarded into local `staging` (worktree `.claude/worktrees/agent-a4774ac001f3bba0a`).
- `feature/auth` from `staging`: `bc193d9` (tests), `038ec5f` (implementation), `8f03bf8` (V2 migration file, render.yaml, STAGING.md, SPEC.md). Nothing pushed.

**Files:**
- New: `security/` (SecurityConfig, SecurityProperties, JwtTokenService, SupabaseJwtDecoders, UsuarioRoleConverter, JsonSecurityErrorHandlers), DTOs (Login/Register/ChangePassword/UpdateName/Interesado requests, LoginResponse), `database/migrations/V2__oauth_users_without_password.sql`, plus the tests listed in `bc193d9`.
- Modified: pom.xml (security, oauth2-resource-server, validation, spring-security-test), CorsConfig, Usuario/UsuarioService/UsuarioController, ReporteRuta(+Controller), RegistroLugarController, Ruta/Parada/Interesado controllers, GlobalControllerAdvice, SecurityAuditFilter, application.properties (main and test), render.yaml, docs/STAGING.md, AGENT_CONTEXT/SPEC.md.

**Verification:**
- Unit tests: 156/156 pass (134 before, 22 new). `mvn verify -DskipTests` passes (SpotBugs clean, after fixing 4 findings in new code).
- Integration tests (Postgres on 5433): **not run yet**. Docker was not available; waiting for the user to start it.
- Fixed one assertion in a test written this session (`JwtTokenServiceTest`): it read `Jwt.getIssuer()`, which only accepts URL issuers. It now reads the raw `iss` claim; the expected value is unchanged.

**Jira (KAN):**
- Moved to In Progress: KAN-15, 16, 17, 18, 21, 22, 27, 28, 29, 30. Reopened KAN-1 and KAN-11 (marked Done, but the code didn't do it).
- KAN-10 moved to Done (per the 2026-11-15 session). KAN-28 decision recorded in a comment.
- Created manual tasks assigned to the user: KAN-32 (apply V2 migration), KAN-33 (backend env vars), KAN-34 (prod Supabase JWT signing keys), KAN-35 (staging Google OAuth, Vercel/EAS vars, first ADMIN).

**Open items / next steps:**
1. Run the full suite against Postgres (`mvn clean verify -Dspring.config.name=application-test`). Then move the KAN tickets to Done.
2. KAN-33 and KAN-34 must be done before merging to `staging`; without `APP_JWT_SECRET` and `SUPABASE_URL` the app won't start.
3. Merge `feature/auth` into `staging` in all 3 repos (push and PR only on user instruction).
4. Out of scope, still open in KAN-14: T5, T6, T10, T11, T13, T14. `GET /viaje` stays public (location privacy is KAN-23).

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
