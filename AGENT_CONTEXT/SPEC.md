# Project Specifications (SPEC.md)

This document is the single source of truth for requirements, architecture, and system
design decisions for **Smart Bussing API**.

## Overview
**Smart Bussing API** — Backend high-performance service for public urban transit in Ensenada, B.C., featuring multimodal trip planning (bus lines + pedestrian legs), route topologies, stop management, and citizen incident reporting.

## System Architecture
- **Structure**: Separate repositories (`SmartBussingMobile` and `smart-bussing-back`).
- **Frontend**: React Native 0.81 + Expo SDK 54 (`SmartBussingMobile`).
- **Backend**: Java 17 / Spring Boot 3.4.5 (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`).
- **Database**: PostgreSQL hosted on cloud (Railway / Render) with HikariCP connection pooling.
- **Routing Engine**: JGraphT (`org.jgrapht:jgrapht-core`) for graph-based multimodal pathfinding + Mapbox Directions API for pedestrian segments.

## Solution Layers
1. **Routing & Transit Engine**:
   - `GraphBuilderService`: Transforms bus routes and stops into a graph of `RouteVertex` nodes and edges.
   - `AlgoService`: Calculates optimal shortest paths across the transit network using JGraphT.
   - `PathSegmenterService`: Segments transit itineraries into `WALKING`, `BUS`, and `TRANSFER` legs.
   - `MapboxService`: Integrates with Mapbox Directions API for walking instructions.
2. **Core Domain Entities**: Routes (`Ruta`), Coordinates (`Coordenadas`), Stops (`Parada`), Operators (`Empresa`), Contracts (`Contrato`).
3. **User & Auth Layer**: Citizen user accounts (`Usuario`) and authentication. Spring Security resource server
   (`security/SecurityConfig`) accepts two JWT issuers: Supabase (Google OAuth, ES256 via JWKS, web dashboard) and this
   backend (HS256, 1 h, issued by `POST /user/login`, mobile). Identity = `email` claim; role = `usuario.rol` read from
   the DB on every request. Anonymous/invalid token = 401, insufficient role = 403. Passwords are BCrypt.
4. **Citizen Reporting & Community**: Route feedback, issue reports (`ReporteRuta`), and likes.

## Requirements and Implementation Status (Milestones)

### Phase 1: Planning and Design
- [x] Scope definition and domain model design.
- [x] Database schema for routes, coordinates, and stops.
- [x] CORS and application configuration.

### Phase 2: Base Development & Routing Engine
- [x] JGraphT graph builder and optimal path solver (`AlgoService`).
- [x] Integration with Mapbox Directions for pedestrian walking segments.
- [x] Multimodal route drafting endpoint (`GET /api/v1/viaje/draft/get-travel`).
- [x] CRUD controllers for routes, stops, and coordinates.
- [x] Comprehensive test suites added (`RutaServiceTest`, `UsuarioControllerTest`, `GraphBuilderServiceTest`).

### Phase 3: Auth Security & Real-Time Enhancements
- [x] Refactor `/api/v1/user/login` to consume JSON body instead of URL query parameters (KAN-18).
- [x] JWT authentication (Supabase + own tokens), endpoint access matrix, BCrypt passwords, `/user/me` (KAN-14 T1-T4, T7, T8, T16-T19).
- [ ] Real-time bus telemetry ingestion (MQTT / WebSockets).
- [ ] Push notification service for transit alerts.
- [x] KAN-38: comments per route, public `GET /reporteRuta/ruta/{id}` + posting from the mobile app with the Bearer token (branches `feature/KAN-38-comentarios-ruta` / mobile `feature/KAN-38-comentarios`, not merged yet).

### Phase 4: Advertising
- [x] Public advertising request endpoint (`POST /api/v1/anuncio/solicitud`) that registers Empresa contact data + logo and the advertised Lugar with photo links. Replaces `/registrarLugar`.
- [x] Resend notification emails at each lifecycle step (see "Emails" below). Template HTML lives in `docs/email-templates/`. Env: `RESEND_API_KEY` (blank = disabled), `RESEND_FROM`, `RESEND_TEAM_EMAIL`.
- [x] Stripe payment flow: one independent `Contrato` per `Lugar`, fixed plans (`MENSUAL` 1 / `TRIMESTRAL` 3 / `ANUAL` 12 months), one-time card payment via hosted Stripe Checkout created on admin approval, activated only by the signed webhook.
- [x] Apply V3 migration to Supabase (2026-11-28).
- [ ] Publish all 4 templates in Resend with the variables below; verify a sending domain.
- [ ] Stripe webhook destination for the deployed API (Render) with API version `2026-11-18.endive`.
- [ ] Admin endpoints: list pending requests, reject a request.
- [ ] Endpoint listing active ads (`estado = ACTIVO AND fecha_fin > now()`).
- [ ] Renewal of an existing Lugar's contract.

### Contract lifecycle (Phase 4)
`PENDIENTE_APROBACION` (solicitud) → admin approves → `PENDIENTE_PAGO` (Checkout link emailed) → `checkout.session.completed` + `paid` → `ACTIVO` (`fecha_fin = fecha_inicio + plan months`); `checkout.session.expired` → `CANCELADO`.
- The payment link's expiry is managed by Stripe (`STRIPE_CHECKOUT_EXPIRA_HORAS`, 0.5–24 h). The ad period is ours: an ad is live while `estado = ACTIVO AND fecha_fin > now()`, computed on read.
- Env (strictly environment variables): `STRIPE_SECRET_KEY` (blank = payments disabled, 503), `STRIPE_WEBHOOK_SECRET`, `STRIPE_SUCCESS_URL`, `STRIPE_CANCEL_URL`, `STRIPE_CHECKOUT_EXPIRA_HORAS`, `STRIPE_PRECIO_MENSUAL` / `_TRIMESTRAL` / `_ANUAL` (centavos MXN, >= 1000).

### Emails (Phase 4)
All sent through Resend after the DB commit; a send failure is logged (`email_send_failed`) and never fails the request. Templates only use variables that are always present in the DB.

| Resend alias | Sent when | To | Variables |
|---|---|---|---|
| `user_confirm` | Request stored | Company | `EMPRESA_NOMBRE`, `LUGAR_NOMBRE`, `SOLICITUD_ID` |
| `sb_team` | Request stored | `RESEND_TEAM_EMAIL` | `SOLICITUD_ID`, `EMPRESA_NOMBRE`, `EMPRESA_EMAIL`, `LUGAR_NOMBRE`, `LUGAR_TIPO` |
| `payment_requested` | Admin approves | Company | `EMPRESA_NOMBRE`, `LUGAR_NOMBRE`, `LUGAR_TIPO`, `PLAN`, `MONTO`, `CHECKOUT_URL`, `LINK_EXPIRA` |
| `application_aprove` | Webhook activates the contract | Company | `EMPRESA_NOMBRE`, `LUGAR_NOMBRE`, `LUGAR_TIPO`, `PLAN`, `FECHA_INICIO`, `FECHA_FIN` |

- `SOLICITUD_ID` is the `lugar_id`, not the `id_contrato` used by the approve endpoint.
- The backend also sends `EMPRESA_EMAIL`, `CONTACTO_NOMBRE`, `EMPRESA_TELEFONO`, `LUGAR_DIRECCION` to every template; the optional ones may be `""`.
- Aliases are defined in `Email/EmailTemplate.java` and must match the published Resend templates exactly.

## API Endpoints Summary (`/api/v1`)
| Method | Endpoint | Description |
|---|---|---|
| GET | `/viaje/draft/get-travel` | Generates optimal multimodal route between origin & destination |
| GET | `/ruta` | Lists all active bus routes |
| GET | `/ruta/{id}` | Retrieves route details and geometry |
| POST | `/ruta` | Imports route from GeoJSON FeatureCollection (ADMIN) |
| GET | `/parada` | Lists official bus stops |
| POST | `/user/login` | JSON `{email,password}` → `{token, tokenType, expiresIn, usuario}` |
| POST | `/user` | Registers a new user (always role USER) |
| GET | `/user/me` | Caller's profile and role (any valid token) |
| PATCH | `/user/me/name`, `/user/me/password` | Caller edits own name / password (password needs current one) |
| GET | `/user`, `/user/{id}`, `/user/email` | User administration (ADMIN) |
| GET | `/interesado` | Landing leads (ADMIN); `POST /interesado` stays public |
| GET | `/reporteRuta` | Retrieves citizen reports and comments per route (author name only) |
| GET | `/reporteRuta/ruta/{id_ruta}` | Public: comments of one route, newest first, as `{id_reporte_ruta, descripcion, likeRoute, autor}`; `[]` if none, 404 if the route doesn't exist |
| POST | `/reporteRuta/{id_ruta}` | Creates a new incident report (any valid token; author = token) |
| POST | `/parada` | Creates a new bus stop GeoJSON |
| POST | `/anuncio/solicitud` | Public: submits an advertising request (Empresa contact + logo, Lugar + photo URLs, `plan`); creates a `PENDIENTE_APROBACION` contract |
| POST | `/contrato/{id}/aprobar` | Admin (`Authorization: Bearer <JWT>`, role checked in `SecurityConfig`): creates the Stripe Checkout link, emails `payment_requested`, returns `checkout_url` |
| POST | `/stripe/webhook` | Stripe only (signed with `Stripe-Signature`): activates (and emails `application_aprove`) or cancels contracts |

### Data model note
- `empresa` gained nullable `logo_url`, `contacto_nombre`, `telefono`, `sitio_web` (migration `V2__add_empresa_contact_fields.sql`).
- `contrato` gained `contrato_lugar_id` (FK → `lugar`, NOT NULL), `plan`, `estado`, `stripe_session_id` (UNIQUE), `stripe_payment_intent_id`; `monto` is centavos MXN. `lugar.lugar_contrato_id` was dropped (migration `V3__contrato_stripe.sql`).

## Testing
- Unit and integration tests with JUnit 5, Mockito, and Spring Boot Test (`mvn test`).
