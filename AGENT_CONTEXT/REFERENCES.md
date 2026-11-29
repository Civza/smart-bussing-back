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

### Stripe payments (Checkout + webhook)
**When to use:** any payment. Reference: `Stripe/StripeCheckoutService.java`, `Stripe/StripeWebhookService.java`.
- Use `StripeClient` (the static `Stripe.apiKey` is being deprecated). Build it only when `STRIPE_SECRET_KEY` is set; otherwise throw `PaymentsUnavailableException` (503).
- Prices are server-side only (env, centavos MXN). Never accept an amount from the client.
- Pass an idempotency key derived from our own id (`contrato-checkout/{id}`) on every create call.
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
