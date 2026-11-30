# References and Architecture Patterns (REFERENCES.md)

This document centralises design patterns, naming conventions, and reference implementations
for the AI assistant to use when generating new code (especially with `/new-feature`).

## Backend (Java 17 + Spring Boot 3.4.5)

### Architecture Pattern
We follow an N-layer architecture:
1. **Model** (Spring Data JPA): Single source of truth for the database.
2. **Repository** (Spring Data Repository): Abstraction over PostgreSQL for reusable complex queries.
3. **Service**: Contains business logic. Must NOT know about HTTP (req/res).
4. **Controller**: Handles HTTP I/O, extracts params, delegates to Service.
5. **Route**: Defined via `@RestController` and mapping annotations.

### Error Handling
- Use custom exception classes (e.g. `AppException`, `ResourceNotFoundException`).
- Controllers must rely on a global `@ControllerAdvice` exception handler to format standard error responses, keeping controllers clean of `try/catch` clutter.

### Integration Testing (Containerized)
- We use containerized databases for our integration test suite to ensure tests run against the same engine as production.
- Our test configuration utilizes a `docker-compose-test.yml` file to spin up an isolated PostgreSQL container before test execution.

**When to use:**
- When adding tests for a new Controller or Service, you MUST run them against the containerized PostgreSQL database.

**Required Testing Structure:**
1. Tests must clear repositories using `@BeforeEach` (`repository.deleteAll()`) to guarantee a clean state.
2. Use `@SpringBootTest` and `MockMvc` to test controller endpoints.
3. Test entities and relationships should be constructed via `ObjectMapper` JSON string mapping rather than manual object creation to easily mock complex entity relationships.

**How to run the tests:**
```bash
docker compose -f docker-compose-test.yml up -d
./mvnw clean test "-Dspring.config.name=application-test"
docker compose -f docker-compose-test.yml down
```

### Sending email with Resend templates
**When to use:** any transactional email. Template bodies are designed and published in the Resend dashboard; the backend only sends the alias + variables. Reference: `Email/AnuncioEmailService.java`.

```java
// Publish a domain event inside the @Transactional service...
eventPublisher.publishEvent(new SolicitudAnuncioRegistrada(...));

// ...and send only after commit.
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
public void onSolicitudRegistrada(SolicitudAnuncioRegistrada s) {
    CreateEmailOptions correo = CreateEmailOptions.builder()
            .from(from).to(s.empresaEmail())
            .template(Template.builder().id(EmailTemplate.USER_CONFIRM.alias()).variables(vars).build())
            .build();
    resend.batch().send(List.of(correo), RequestOptions.builder()
            .setIdempotencyKey("solicitud-anuncio/" + s.lugarId()).build());
}
```

**Gotchas:**
- Only **published** templates can be sent; `template.id` accepts the id or the alias.
- Never send `html`/`text` with a template (validation error). `subject`/`from` fall back to the template defaults.
- Every template variable without a fallback must be sent, or the email is rejected: send `""` for nulls. Keys are `[A-Za-z0-9_]`, max 50 chars; `EMAIL`, `FIRST_NAME`, `LAST_NAME`, `UNSUBSCRIBE_URL` are reserved.
- `Resend.builder().build()` throws on a blank key, so build the client only when `RESEND_API_KEY` is set.
- Rate limit is 10 req/s per team: prefer one `batch()` call (max 100 emails) over several sends.
- An email failure must never fail the request: log with MDC `event_type=email_send_failed` and continue.
- Variable names are `UPPER_SNAKE_CASE` and must match the template exactly; Resend rejects a send that is missing a declared variable (seen as `Missing required variable "x"`). Only put variables in a template that are always present in the DB.
- Each template needs a default subject in Resend: the backend sends none (seen as `Missing subject field`).
- Resend rejects reserved domains like `example.com`. For tests use `delivered@resend.dev` (also `bounced@`, `complained@`); with `onboarding@resend.dev` as sender only the account owner's address is deliverable.
- For an event raised by an idempotent webhook transition, publish it only when the guarded UPDATE changed a row, so duplicate deliveries never resend the email.
- Template HTML is kept in `docs/email-templates/` (one file per alias, alias and subject in the first comment).

### Stripe payments (Checkout + webhook)
**When to use:** any payment. Reference: `Stripe/StripeCheckoutService.java`, `Stripe/StripeWebhookService.java`.
- Use `StripeClient` (the static `Stripe.apiKey` is being deprecated). Build it only when `STRIPE_SECRET_KEY` is set; otherwise throw `PaymentsUnavailableException` (503).
- Prices are server-side only (env, centavos MXN). Never accept an amount from the client.
- Pass an idempotency key on every create call, and include every parameter that can change between attempts (we use `contrato-checkout/{id}/{expiresAtEpoch}`). Reusing a key with different params is rejected for 24 h ("Keys for idempotent requests can only be used with the same parameters").
- Fulfill **only** from the signed webhook, never from the success redirect.

```java
// Webhook: raw String body + header, verified with the endpoint's whsec_.
Event event = client.constructEvent(payload, stripeSignatureHeader, webhookSecret); // SignatureVerificationException -> 400
Session s = (Session) event.getDataObjectDeserializer().getObject().orElseThrow(); // empty = API version mismatch

// Idempotent transition: duplicate or concurrent deliveries change 0 rows.
@Modifying @Query("UPDATE Contrato c SET c.estado = ...ACTIVO ... WHERE c.stripeSessionId = :s AND c.estado = ...PENDIENTE_PAGO")
int activar(...);
```

**Gotchas:**
- The Dashboard webhook endpoint's API version must equal the SDK's `Stripe.API_VERSION` (`2026-11-18.endive` for 34.2.0), or the data object deserializes to empty.
- Status codes drive retries: 2xx = done, 400 = bad signature, 5xx = Stripe retries for up to 3 days.
- `expires_at` must be 30 min to 24 h after creation. Card-only is `addAllowedPaymentMethodType(CARD)` in this API version.
- The Stripe CLI (`stripe listen`) prints its own `whsec_`, different from the Dashboard endpoint's.
- A class whose constructor validates config and throws must be `final` (SpotBugs `CT_CONSTRUCTOR_THROW`).

**Access rules:** every new endpoint must be added to `security/SecurityConfig.java`, which denies anything not listed. The webhook is `permitAll` because Stripe sends no JWT; its authentication is the `Stripe-Signature` HMAC. Admin endpoints read the caller from the verified token (`@AuthenticationPrincipal(expression = "claims['email']")`), never from a header. A matcher like `/reporteRuta/*` covers **one** path segment only: a nested path such as `/reporteRuta/ruta/{id}` needs its own entry (`/reporteRuta/ruta/*`), or it falls into `denyAll` and returns 401.

**Receiving webhooks (local vs deployed):** Stripe only calls public HTTPS URLs, so each environment has its own route and its own `whsec_`.
- Local: install the CLI (`winget install --id Stripe.StripeCli -e`), `stripe login`, then keep running
  `stripe listen --events checkout.session.completed,checkout.session.expired --forward-to localhost:8080/api/v1/stripe/webhook`.
  Use the `whsec_` it prints as `STRIPE_WEBHOOK_SECRET` and restart the app. Its `Ready!` line must show API version `2026-11-18.endive`.
- Deployed (Render): Dashboard → Webhooks → destination (Your account, Snapshot, `2026-11-18.endive`, the two events) with `https://<service>.onrender.com/api/v1/stripe/webhook`; put that destination's `whsec_` in Render's env. Test and live mode need separate destinations and keys.
- Re-deliver a missed event without paying again: `stripe events resend evt_...`.
- Symptoms: no request at all in the app log = nothing is forwarding; `[400]` = wrong `whsec_`; `[500]` = API version mismatch; `[503]` = Stripe env vars missing.

## Frontend (React + Vite)

### Types (TypeScript)
- Define shared types or exact API interfaces before building components.
- Never use `any`. Prefer `unknown` or generics when necessary.

### Hooks
- Complex logic or API consumption must be encapsulated in Custom Hooks.
- Keep UI components as "dumb" as possible.

### API Requests
- ALL network requests must use TanStack Query via centralised Custom Hooks.
- It is strictly forbidden to call fetch/axios directly inside visual components.

**Required Structure:**
1. Define HTTP logic and Query Keys in `src/api/` (e.g. `routeApi.ts`).
2. Encapsulate the query/mutation in `src/hooks/` (e.g. `useRoutes.ts`).
3. Consume only the Custom Hook inside the visual component.

**Reference Snippet (Spring Boot Controller):**
```java
// 1. Controller definition
@RestController
@RequestMapping("/api/routes")
@RequiredArgsConstructor
public class RouteController {

    private final RouteService routeService;

    @GetMapping("/{id}")
    public ResponseEntity<RouteDto> getRouteById(@PathVariable Long id) {
        return ResponseEntity.ok(routeService.getRouteById(id));
    }
}
```

**Important details:**
- Use Skeleton components (not spinners) for loading states by default.
- Always handle `isError` with friendly fallback UI.
- Use `enabled` param when the query depends on prior data.

---
*Add new reference snippets as the architecture evolves.*
