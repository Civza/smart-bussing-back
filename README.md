# Smart Bussing Ensenada - Backend API & Guía de Seguridad con Wazuh y DataFog DLP

Repositorio oficial del backend REST de **Smart Bussing Ensenada** (Spring Boot 3.4.5, Java 17, PostgreSQL). Este proyecto provee los servicios para el mapeo, enrutamiento óptimo (algoritmo A* y JGraphT), reportes ciudadanos y gestión de usuarios para el transporte público de Ensenada, B.C.

---

## 1. Análisis del Documento de Ciberseguridad (CETYS Universidad)

Basado en el informe de ciberseguridad empresarial del proyecto **Smart Bussing**, se identificaron los siguientes aspectos críticos:

### Activos Clave Protegidos
1. **Base de Datos PostgreSQL (Crítica):** Integridad de perfiles, credenciales, capas GeoJSON de rutas y paradas, e historial de reportes.
2. **API REST Backend (Alta):** Disponibilidad de la lógica de enrutamiento y autenticación; su caída deja inoperable la app móvil y el portal web.
3. **Ubicación GPS en Tiempo Real (Alta):** Datos personales regulados bajo la **LFPDPPP**; requieren protección en tránsito.
4. **Credenciales y Sesiones (Alta):** Control de acceso contra ataques de fuerza bruta y secuestro de sesiones.
5. **API Keys de Terceros (Mapbox SDK / Stripe) (Media-Alta):** Mitigación de abusos que agoten cuotas o generen sobrecostos.
6. **Integridad de Comentarios y Prevención de Fuga de Datos (Alta):** Mitigación de spam, doxxing, fuga de PII y lenguaje ofensivo en reportes comunitarios públicos.

### Políticas de Seguridad Implementadas en este Backend
- **Política 1 (Sanitización y Control de Entrada):** Consultas parametrizadas con JPA y filtros tempranos de inspección contra inyecciones SQL y caracteres sospechosos.
- **Política 2 (Cifrado y Cabeceras de Seguridad):** Inyección de cabeceras de seguridad HTTP (`HSTS`, `X-Content-Type-Options`, `X-Frame-Options`, `X-XSS-Protection`) para forzar TLS y mitigar ataques Man-in-the-Middle y clickjacking.
- **Política 3 (Resiliencia y Monitoreo SIEM):** Trazabilidad estructurada de eventos de seguridad y control de tasa (Rate Limiting) exportados en JSON hacia **Wazuh SIEM**.
- **Política 4 (DLP & Moderación de Contenido con DataFog Core):** Inspección de reportes de usuarios (`POST /api/v1/reporteRuta/{id_ruta}`) para bloquear y alertar comentarios con lenguaje obsceno o fuga de datos personales (PII), complementado con escaneo de secretos vía **Gitleaks**.
- **Política 5 (Pagos Seguros y Notificaciones):** Cobro de anuncios con **Stripe Checkout** (los datos de tarjeta nunca tocan el backend), activación únicamente mediante webhook firmado, precios definidos solo en el servidor y correos transaccionales con **Resend** que nunca exponen ni bloquean el flujo principal.

---

## 2. Mejoras de Solidificación del Backend Implementadas

### A. Respuestas Semánticas y Recursos Bloqueados (HTTP 403 / 429 en lugar de 200 sin datos)
- **Recursos Inactivos o Bloqueados (`403 Forbidden`):**
  - Si un cliente intenta consultar una ruta inactiva/bloqueada (`/api/v1/ruta/{id}`) o sus coordenadas (`/api/v1/ruta/coordenadas/{id}`), o crear reportes sobre ella, el sistema retorna **403 Forbidden** con `ResourceBlockedException` y un mensaje claro, en vez de un 200 vacío o datos inconsistentes.
- **Protección contra Fuerza Bruta en Autenticación (`403 Forbidden` tras 5 intentos fallidos):**
  - Tras 5 intentos consecutivos con credenciales erróneas en `/api/v1/user/login`, la cuenta se bloquea temporalmente por 15 minutos respondiendo con **403 Forbidden** y generando una alerta de seguridad para Wazuh.
- **Corrección de Endpoints que retornaban 200 sin cuerpo:**
  - El registro de lugares ahora se hace con `POST /api/v1/anuncio/solicitud` (reemplaza a `/api/v1/registrarLugar`), que valida la información y retorna un `ApiResponse` estructurado con estado **201 Created**.

### B. Control de Tasa de Peticiones (`RateLimiterService` - HTTP 429)
Implementación en memoria de ventana deslizante por dirección IP para evitar DoS, fuerza bruta y agotamiento de cuota de APIs externas (Mapbox):
- **Límite General de la API:** 100 peticiones / minuto por IP.
- **Límite Estricto en Login (`/api/v1/user/login`):** 5 peticiones / minuto por IP.
- **Límite en Rutas y Tránsito (`/api/v1/viaje`):** 30 peticiones / minuto por IP.
- Respuesta al exceder el límite: **HTTP 429 Too Many Requests** con cabecera `Retry-After: 60`.

### C. Detección Temprana de Amenazas (`SecurityAuditFilter`)
El filtro intercepta las solicitudes antes de llegar a los controladores e inspecciona la URI y los parámetros:
- **Detección de SQL Injection:** Patrones típicos (`UNION SELECT`, `' OR '1'='1`, `DROP TABLE`, `--`).
- **Detección de Path Traversal:** Secuencias `../`, `%2e%2e%2f`, etc.
- **Detección de XSS Básico:** `<script>`, `javascript:`, tags maliciosos.
- Al detectar cualquier ataque, aborta la petición inmediatamente con **403 Forbidden** y escribe un registro estructurado con `threat_type` y nivel `ERROR`.

### D. DLP & Moderación de Contenido Ciudadano (`DlpValidationService` & `dlp-service`)
En la creación de reportes ciudadanos (`POST /api/v1/reporteRuta/{id_ruta}`):
- Se analiza el contenido del comentario (`descripcion`) mediante el microservicio complementario de **DataFog Core** y moderación de contenido.
- Si contiene lenguaje ofensivo o fuga de datos personales no autorizados (PII), se bloquea la solicitud retornando **HTTP 400 Bad Request** con `DlpViolationException`.
- Se genera un registro estructurado en MDC con `threat_type: "OBSCENE_CONTENT"` o `"DLP_PII_LEAK"` hacia `logs/smart-bussing.json` para alertar en Wazuh.
- Posee mecanismo de respaldo local automático si el microservicio DataFog estuviese temporalmente fuera de línea.

### E. Cabeceras de Seguridad Inyectadas
En cada respuesta se inyectan automáticamente:
```http
X-Content-Type-Options: nosniff
X-Frame-Options: DENY
X-XSS-Protection: 1; mode=block
Strict-Transport-Security: max-age=31536000; includeSubDomains
Referrer-Policy: strict-origin-when-cross-origin
```

### F. Pagos con Stripe y Correos con Resend (Política 5)
Flujo de publicidad pagada: solicitud pública → aprobación de un administrador → pago en Stripe → anuncio activo.

| Paso | Endpoint | Acceso |
|---|---|---|
| Solicitud de anuncio | `POST /api/v1/anuncio/solicitud` | Público |
| Aprobación (genera el link de pago) | `POST /api/v1/contrato/{id}/aprobar` | **Solo ADMIN** (`Authorization: Bearer <JWT>`) |
| Confirmación de pago | `POST /api/v1/stripe/webhook` | Solo Stripe (firma `Stripe-Signature`) |

**Controles de seguridad de pagos (Stripe):**
- **Sin datos de tarjeta en el backend:** el cobro ocurre en la página hospedada de Stripe Checkout.
- **Webhook firmado:** cada evento se verifica con HMAC-SHA256 usando `STRIPE_WEBHOOK_SECRET` (tolerancia de 5 min). Una firma inválida responde **HTTP 400** y no modifica nada. El redireccionamiento de "pago exitoso" **nunca** activa un contrato.
- **Precios solo en el servidor:** el cliente elige el plan (`MENSUAL`, `TRIMESTRAL`, `ANUAL`); el monto se toma de variables de entorno, nunca de la petición.
- **Idempotencia:** los eventos duplicados o concurrentes de Stripe no tienen efecto (cada transición es un `UPDATE ... WHERE estado = <esperado>`), y la creación del Checkout usa claves de idempotencia.
- **Errores sanitizados (CWE-209):** si Stripe falla, el cliente recibe **HTTP 502** con un mensaje genérico; el detalle queda solo en el log (`event_type: "stripe_error"`). Sin configuración de Stripe, los endpoints responden **HTTP 503**.
- **Llaves restringidas:** se recomienda una llave `rk_` con permiso solo para Checkout Sessions.

**Controles de correo (Resend):**
- Los correos se envían solo **después** de guardar en base de datos; un fallo de envío se registra como `event_type: "email_send_failed"` y **nunca** hace fallar la petición.
- Las plantillas viven en Resend; el backend solo envía el alias y variables que siempre existen en la base de datos (sin datos de tarjeta ni secretos).

**Secretos:** todas las llaves (`STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `RESEND_API_KEY`) se leen exclusivamente de variables de entorno. **Gitleaks** detecta llaves de Stripe (`sk_`, `rk_`), secretos de webhook (`whsec_`) y llaves de Resend (`re_`) antes de que lleguen al repositorio.

---

## 3. Logs Estructurados para Wazuh

La aplicación genera registros en formato **JSON estructurado** en:
```
logs/smart-bussing.json
```
A través de `logback-spring.xml` y `LogstashEncoder`, cada evento incluye variables contextuales (MDC):

| Campo JSON | Descripción | Ejemplo |
|---|---|---|
| `client_ip` | IP origen del cliente (soporta proxies `X-Forwarded-For`) | `192.168.1.100` |
| `http_method` | Método HTTP | `POST`, `GET` |
| `request_uri` | URI solicitada | `/api/v1/reporteRuta/2` |
| `query_params` | Parámetros de consulta | `email=admin@test.com` |
| `http_status` | Código HTTP resultante | `200`, `400`, `401`, `403`, `429`, `500` |
| `event_type` | Tipo de evento | `security_alert`, `auth_failure`, `resource_forbidden`, `rate_limit_exceeded`, `bad_request`, `stripe_error`, `email_send_failed` |
| `threat_type` | Tipo de amenaza detectada | `SQL_INJECTION`, `PATH_TRAVERSAL`, `OBSCENE_CONTENT`, `DLP_PII_LEAK` |
| `route_id` | Identificador de la ruta asociada al reporte | `2` |
| `user_email` | Correo del usuario emisor del evento | `usuario@cetys.mx` |
| `contrato_id` | Contrato asociado a un error de Stripe | `7` |
| `lugar_id` | Lugar asociado a un fallo de envío de correo | `15` |
| `message` | Mensaje descriptivo del evento | `Alerta de seguridad: Intento de ataque/violacion detectado...` |

---

## 4. Instrucciones de Configuración para Wazuh (Copy & Paste)

### Paso 1: Configurar la Ingesta de Logs en el Agente Wazuh (`ossec.conf`)
En el archivo de configuración del agente Wazuh:
```xml
<!-- Ingesta de logs JSON del backend de Smart Bussing -->
<localfile>
  <log_format>json</log_format>
  <location>/ruta/a/smart-bussing-back/logs/smart-bussing.json</location>
</localfile>
```

---

### Paso 2: Decodificadores en Wazuh (`/var/ossec/etc/decoders/local_decoder.xml`)
```xml
<!-- Decodificador para Smart Bussing API Logs -->
<decoder name="smartbussing-json">
  <prematch>buss\.smartbussingapi</prematch>
</decoder>
```

---

### Paso 3: Reglas de Detección en Wazuh (`/var/ossec/etc/rules/local_rules.xml`)

> Con `log_format json`, Wazuh 4.x decodifica cada clave del JSON como campo de primer nivel: en las descripciones se usa `$(client_ip)`, no `$(json.client_ip)` (con ese prefijo la alerta sale vacía). Verificado con `wazuh-logtest` 4.14.11 y logs reales del backend.

Copia y pega las siguientes reglas dentro de `<group name="smartbussing,web,">` en `/var/ossec/etc/rules/local_rules.xml`:

```xml
<group name="smartbussing,web,">

  <!-- 100100: Regla Base para la API de Smart Bussing -->
  <rule id="100100" level="0">
    <field name="logger_name">^buss\.smartbussingapi</field>
    <description>Evento generado por Smart Bussing API</description>
  </rule>

  <!-- 100101: Acceso Web Exitoso (HTTP 200 / 201) -->
  <rule id="100101" level="3">
    <if_sid>100100</if_sid>
    <field name="event_type">^access_success$</field>
    <description>Smart Bussing: Petición procesada exitosamente [$(http_method) $(request_uri)]</description>
  </rule>

  <!-- 100102: Fallo de Autenticación (HTTP 401) -->
  <rule id="100102" level="5">
    <if_sid>100100</if_sid>
    <field name="http_status">^401$</field>
    <field name="event_type">^auth_failure$</field>
    <description>Smart Bussing: Fallo de autenticación / Credenciales inválidas desde IP $(client_ip)</description>
    <group>authentication_failed,pci_dss_10.2.4,pci_dss_10.2.5,</group>
  </rule>

  <!-- 100103: Ataque de Fuerza Bruta en Login (5 fallos en 2 minutos) -->
  <rule id="100103" level="10" frequency="5" timeframe="120">
    <if_matched_sid>100102</if_matched_sid>
    <same_field>client_ip</same_field>
    <description>Smart Bussing ALERTA: Múltiples fallos de autenticación desde IP $(client_ip) (Posible ataque de Fuerza Bruta)</description>
    <mitre>
      <id>T1110</id>
    </mitre>
    <group>authentication_failures,</group>
  </rule>

  <!-- 100104: Recurso Bloqueado / Acceso Denegado (HTTP 403) -->
  <rule id="100104" level="7">
    <if_sid>100100</if_sid>
    <field name="http_status">^403$</field>
    <field name="event_type">^resource_forbidden$</field>
    <description>Smart Bussing: Acceso denegado a recurso inactivo o bloqueado [$(request_uri)] desde IP $(client_ip)</description>
    <group>access_denied,</group>
  </rule>

  <!-- 100116: Usuario sin rol ADMIN intentando un endpoint de administración -->
  <rule id="100116" level="8">
    <if_sid>100100</if_sid>
    <field name="event_type">^security_alert$</field>
    <field name="threat_type">^unauthorized_admin_access$</field>
    <description>Smart Bussing ALERTA: Usuario $(user_email) sin rol ADMIN intentó $(http_method) $(request_uri) desde IP $(client_ip)</description>
    <mitre>
      <id>T1078</id>
    </mitre>
    <group>access_denied,privilege_escalation,</group>
  </rule>

  <!-- 100105: Tasa de Peticiones Excedida / Rate Limit (HTTP 429) -->
  <rule id="100105" level="8">
    <if_sid>100100</if_sid>
    <field name="http_status">^429$</field>
    <field name="event_type">^rate_limit_exceeded$</field>
    <description>Smart Bussing ALERTA: Rate limit excedido desde IP $(client_ip) en URI $(request_uri)</description>
    <mitre>
      <id>T1499</id>
    </mitre>
    <group>dos_attack,</group>
  </rule>

  <!-- 100106: Intento de Inyección SQL Detectado (Crítico) -->
  <rule id="100106" level="12">
    <if_sid>100100</if_sid>
    <field name="threat_type">^SQL_INJECTION$</field>
    <description>Smart Bussing ALERTA CRÍTICA: Intento de SQL Injection bloqueado desde IP $(client_ip) en $(request_uri)</description>
    <mitre>
      <id>T1190</id>
    </mitre>
    <group>sqli,attack,</group>
  </rule>

  <!-- 100107: Intento de Path Traversal Detectado (Crítico) -->
  <rule id="100107" level="12">
    <if_sid>100100</if_sid>
    <field name="threat_type">^PATH_TRAVERSAL$</field>
    <description>Smart Bussing ALERTA CRÍTICA: Intento de Path Traversal bloqueado desde IP $(client_ip) en $(request_uri)</description>
    <mitre>
      <id>T1083</id>
    </mitre>
    <group>path_traversal,attack,</group>
  </rule>

  <!-- 100108: Intento de Cross-Site Scripting (XSS) Detectado -->
  <rule id="100108" level="10">
    <if_sid>100100</if_sid>
    <field name="threat_type">^XSS_ATTACK$</field>
    <description>Smart Bussing ALERTA: Intento de ataque XSS bloqueado desde IP $(client_ip) en $(request_uri)</description>
    <mitre>
      <id>T1059.007</id>
    </mitre>
    <group>xss,attack,</group>
  </rule>

  <!-- 100109: Error Interno del Servidor (HTTP 500) -->
  <rule id="100109" level="5">
    <if_sid>100100</if_sid>
    <field name="http_status">^50[0-9]$</field>
    <description>Smart Bussing: Error interno del servidor (HTTP $(http_status)) en $(request_uri)</description>
  </rule>

  <!-- 100110: Violación de DLP / Contenido Obsceno en Comentarios (DataFog Core) -->
  <rule id="100110" level="10">
    <if_sid>100100</if_sid>
    <field name="threat_type">^OBSCENE_CONTENT|DLP_PII_LEAK$</field>
    <description>Smart Bussing ALERTA DLP: Contenido obsceno o fuga de datos detectada en comentario por DataFog desde IP $(client_ip) [Ruta $(route_id), Usuario: $(user_email)]</description>
    <mitre>
      <id>T1059</id>
    </mitre>
    <group>dlp,content_moderation,datafog,</group>
  </rule>

  <!-- 100111: Reincidencia o Flood de Comentarios Ofensivos (3 intentos en 120s) -->
  <rule id="100111" level="12" frequency="3" timeframe="120">
    <if_matched_sid>100110</if_matched_sid>
    <same_field>client_ip</same_field>
    <description>Smart Bussing ALERTA CRÍTICA: Múltiples intentos repetidos de envío de comentarios ofensivos desde IP $(client_ip)</description>
    <group>dlp,abuse,flood,</group>
  </rule>

  <!-- 100112: Webhook de Stripe con firma inválida (posible evento de pago falsificado) -->
  <rule id="100112" level="10">
    <if_sid>100100</if_sid>
    <field name="request_uri">^/api/v1/stripe/webhook$</field>
    <field name="http_status">^400$</field>
    <description>Smart Bussing ALERTA PAGOS: Webhook de Stripe con firma inválida desde IP $(client_ip) (posible evento de pago falsificado)</description>
    <mitre>
      <id>T1565</id>
    </mitre>
    <group>payments,stripe,attack,</group>
  </rule>

  <!-- 100113: Múltiples webhooks falsificados (3 en 5 minutos) -->
  <rule id="100113" level="12" frequency="3" timeframe="300">
    <if_matched_sid>100112</if_matched_sid>
    <same_field>client_ip</same_field>
    <description>Smart Bussing ALERTA CRÍTICA: Múltiples webhooks de Stripe con firma inválida desde IP $(client_ip)</description>
    <group>payments,stripe,attack,flood,</group>
  </rule>

  <!-- 100114: Error del proveedor de pagos (Stripe) -->
  <rule id="100114" level="7">
    <if_sid>100100</if_sid>
    <field name="event_type">^stripe_error$</field>
    <description>Smart Bussing: Stripe rechazó la creación del pago del contrato $(contrato_id)</description>
    <group>payments,stripe,</group>
  </rule>

  <!-- 100115: Fallo de envío de correo transaccional (Resend) -->
  <rule id="100115" level="4">
    <if_sid>100100</if_sid>
    <field name="event_type">^email_send_failed$</field>
    <description>Smart Bussing: Fallo al enviar correo transaccional (lugar $(lugar_id))</description>
    <group>email,resend,</group>
  </rule>

</group>
```

---

## 5. Verificación de las Reglas con `wazuh-logtest`

En tu servidor Wazuh, ejecuta:
```bash
/var/ossec/bin/wazuh-logtest
```
Y pega los siguientes ejemplos generados por el backend para comprobar el match de cada regla:

#### Prueba 1: Detección de Inyección SQL (Regla 100106 - Nivel 12)
```json
{"@timestamp":"2026-10-25T14:30:00.000Z","level":"ERROR","logger_name":"buss.smartbussingapi.SecurityAuditFilter","client_ip":"192.168.1.50","http_method":"GET","request_uri":"/api/v1/user","query_params":"email=' OR '1'='1","event_type":"security_alert","threat_type":"SQL_INJECTION","http_status":"403","message":"Alerta de seguridad: Intento de ataque detectado [SQL_INJECTION] desde IP 192.168.1.50"}
```

#### Prueba 2: Recurso Bloqueado / Acceso Denegado (Regla 100104 - Nivel 7)
```json
{"@timestamp":"2026-10-25T14:30:00.000Z","level":"WARN","logger_name":"buss.smartbussingapi.SecurityAuditFilter","client_ip":"192.168.1.60","http_method":"GET","request_uri":"/api/v1/ruta/12","event_type":"resource_forbidden","http_status":"403","message":"Acceso denegado: Recurso bloqueado o permisos insuficientes"}
```

#### Prueba 3: Rate Limiting Excedido (Regla 100105 - Nivel 8)
```json
{"@timestamp":"2026-10-25T14:30:00.000Z","level":"WARN","logger_name":"buss.smartbussingapi.SecurityAuditFilter","client_ip":"192.168.1.70","http_method":"POST","request_uri":"/api/v1/user/login","event_type":"rate_limit_exceeded","threat_type":"RATE_LIMIT_EXCEEDED","http_status":"429","message":"Alerta de seguridad: Tasa de solicitudes excedida (Rate Limit)"}
```

#### Prueba 4: Fallo de Autenticación (Regla 100102 - Nivel 5)
```json
{"@timestamp":"2026-10-25T14:30:00.000Z","level":"WARN","logger_name":"buss.smartbussingapi.SecurityAuditFilter","client_ip":"192.168.1.80","http_method":"POST","request_uri":"/api/v1/user/login","event_type":"auth_failure","http_status":"401","message":"Fallo de autenticacion: Credenciales invalidas o no proporcionadas"}
```

#### Prueba 5: Violación DLP / Contenido Obsceno detectado por DataFog (Regla 100110 - Nivel 10)
```json
{"@timestamp":"2026-11-03T18:30:00.000Z","level":"ERROR","logger_name":"buss.smartbussingapi.Reporte.DlpValidationService","client_ip":"192.168.1.95","http_method":"POST","request_uri":"/api/v1/reporteRuta/2","event_type":"security_alert","threat_type":"OBSCENE_CONTENT","route_id":"2","user_email":"usuario@cetys.mx","http_status":"400","message":"Alerta de seguridad: Intento de ataque/violacion detectado [OBSCENE_CONTENT] en reporte de ruta 2"}
```

#### Prueba 6: Webhook de Stripe con firma inválida (Regla 100112 - Nivel 10)
```json
{"@timestamp":"2026-11-29T10:00:00.000Z","level":"WARN","logger_name":"buss.smartbussingapi.SecurityAuditFilter","client_ip":"203.0.113.10","http_method":"POST","request_uri":"/api/v1/stripe/webhook","event_type":"bad_request","http_status":"400","message":"Peticion con datos invalidos o malformados (HTTP 400)"}
```

#### Prueba 7: Error del proveedor de pagos (Regla 100114 - Nivel 7)
```json
{"@timestamp":"2026-11-29T10:05:00.000Z","level":"ERROR","logger_name":"buss.smartbussingapi.Stripe.StripeCheckoutService","event_type":"stripe_error","contrato_id":"7","message":"Stripe rechazo la creacion del checkout del contrato 7"}
```

#### Prueba 8: Fallo de envío de correo (Regla 100115 - Nivel 4)
```json
{"@timestamp":"2026-11-29T10:10:00.000Z","level":"ERROR","logger_name":"buss.smartbussingapi.Email.AnuncioEmailService","event_type":"email_send_failed","lugar_id":"15","message":"Fallo al enviar correos de la solicitud de anuncio 15"}
```

---

## 6. Ejecución y Compilación del Proyecto

### Iniciar el Microservicio Sidecar DLP (DataFog)
```bash
# Opción A: Con Python local
cd dlp-service
pip install -r requirements.txt
uvicorn main:app --port 8000

# Opción B: Con Docker Compose
docker compose -f docker-compose-dlp.yml up -d
```

### Pruebas Unitarias del Backend (Spring Boot)
```bash
# Ejecutar todas las pruebas unitarias (incluyendo DlpValidationServiceTest)
./mvnw test -Dtest="!*IntegrationTest,!SmartbussingApiApplicationTests"
```

### Variables de Entorno de Pagos y Correos
Ver `.env.example`. Sin `STRIPE_SECRET_KEY` los pagos quedan deshabilitados (HTTP 503); sin `RESEND_API_KEY` no se envían correos.
```bash
STRIPE_SECRET_KEY=rk_test_...          # llave restringida de Stripe (modo test)
STRIPE_WEBHOOK_SECRET=whsec_...        # secreto del webhook (o el que imprime `stripe listen`)
STRIPE_SUCCESS_URL=https://.../pago-exitoso?session_id={CHECKOUT_SESSION_ID}
STRIPE_CANCEL_URL=https://.../pago-cancelado
STRIPE_PRECIO_MENSUAL=49900            # centavos MXN, mínimo 1000
STRIPE_PRECIO_TRIMESTRAL=129900
STRIPE_PRECIO_ANUAL=449900
RESEND_API_KEY=re_...
RESEND_FROM="Smart Bussing <no-reply@tu-dominio.mx>"
RESEND_TEAM_EMAIL=equipo@tu-dominio.mx
```

### Ejecución en Desarrollo del Backend
```bash
./mvnw spring-boot:run
```
Los logs se escribirán simultáneamente en consola y en `logs/smart-bussing.json`.

---

## 7. Guía de Stripe: Configuración en Local y en la Nube

El backend solo **activa un contrato** cuando Stripe le envía el evento `checkout.session.completed` por webhook. Stripe únicamente puede llamar URLs **públicas con HTTPS**, por eso hay dos formas de recibir los eventos, cada una con su propio secreto `whsec_`:

| | Local (tu computadora) | Nube (Render) |
|---|---|---|
| Quién entrega los eventos | La **Stripe CLI** (`stripe listen`) los recibe y los reenvía a `localhost:8080` | **Stripe** directamente a la URL pública |
| `STRIPE_WEBHOOK_SECRET` | El `whsec_` que imprime `stripe listen` | El `whsec_` del destino creado en el Dashboard |
| Disponible | Solo mientras `stripe listen` está abierto | Siempre |

### Paso 1: Cuenta y llaves (una sola vez)
1. Crea o abre tu cuenta en [dashboard.stripe.com](https://dashboard.stripe.com) y activa el **modo de prueba** (Test mode / Sandbox).
2. Ve a **Developers → API keys** y crea una **llave restringida** (`rk_test_...`) con permiso de **escritura en Checkout Sessions** (o usa la secreta `sk_test_...` solo para pruebas).
3. (Opcional) En **Settings → Branding** configura logo y colores; se muestran en la página de pago.
4. Define los precios de los planes en centavos MXN (mínimo `1000` = $10.00).

### Paso 2: Desarrollo local con la Stripe CLI
```bash
# 1. Instalar la CLI (Windows) y reabrir la terminal para actualizar el PATH
winget install --id Stripe.StripeCli -e
stripe --version

# 2. Iniciar sesión (abre el navegador; la sesión queda en modo test)
stripe login

# 3. Con el backend corriendo en el puerto 8080, abrir el listener y dejarlo abierto
stripe listen --events checkout.session.completed,checkout.session.expired \
  --forward-to localhost:8080/api/v1/stripe/webhook
```
La CLI imprime:
```
> Ready! You are using Stripe API Version [2026-11-18.endive]. Your webhook signing secret is whsec_... (^C to quit)
```
4. Copia ese `whsec_...` en `STRIPE_WEBHOOK_SECRET` (junto con las demás variables del apartado anterior) y **reinicia el backend**.
5. Verifica que la versión de la API sea **`2026-11-18.endive`** (la del SDK `stripe-java` 34.2.0). Si es otra, el backend no podrá leer los eventos y responderá 500.

### Paso 3: Probar el flujo completo
1. `POST /api/v1/anuncio/solicitud` con un `plan` → la respuesta trae `id_contrato`.
2. `POST /api/v1/contrato/{id_contrato}/aprobar` con `Authorization: Bearer <token de un ADMIN>` → la respuesta trae `checkout_url` (también se envía por correo `payment_requested`).
3. Abre `checkout_url` y paga con la tarjeta de prueba **`4242 4242 4242 4242`** (cualquier fecha futura y cualquier CVC).
4. En la ventana de `stripe listen` debe aparecer:
   ```
   --> checkout.session.completed [evt_...]
   <-- [200] POST http://localhost:8080/api/v1/stripe/webhook
   ```
5. En `logs/smart-bussing.json` aparece `Contrato N ACTIVO hasta ...` y se envía el correo de activación.

Para volver a entregar un evento sin pagar de nuevo:
```bash
stripe events list --limit 5
stripe events resend evt_XXXXXXXX
```

### Paso 4: Despliegue en la nube (Render)
1. En **Render → tu servicio → Environment**, agrega todas las variables de entorno (Stripe, Resend, precios, base de datos, Mapbox, JWT). `STRIPE_SUCCESS_URL` y `STRIPE_CANCEL_URL` deben apuntar a páginas reales del frontend.
2. En **Stripe Dashboard → Developers → Webhooks**, crea un destino de eventos con esta configuración:

   | Opción | Valor |
   |---|---|
   | Event destination scope | **Your account** |
   | Payload style | **Snapshot** |
   | API version | **`2026-11-18.endive`** |
   | Events | `checkout.session.completed` y `checkout.session.expired` |
   | Destination type | **Webhook endpoint** |
   | Endpoint URL | `https://<tu-servicio>.onrender.com/api/v1/stripe/webhook` |

3. Abre el destino creado, revela el **Signing secret** (`whsec_...`) y guárdalo en Render como `STRIPE_WEBHOOK_SECRET`. Reinicia el servicio.
4. Haz un pago de prueba y revisa en el destino de Stripe que las entregas respondan **200**.

> **Plan gratuito de Render:** el servicio se duerme por inactividad; el primer webhook puede tardar ~30 s y Stripe lo reintentará. El backend es idempotente, así que los reintentos no duplican nada.

### Paso 5: Pasar a producción (modo live)
Los modos test y live están separados en Stripe:
1. Activa tu cuenta de Stripe para cobros reales (datos de negocio y cuenta bancaria).
2. Crea una **llave restringida live** (`rk_live_...`).
3. Crea **otro** destino de webhook en modo live con la misma configuración del Paso 4; tendrá su propio `whsec_`.
4. Actualiza en Render `STRIPE_SECRET_KEY` y `STRIPE_WEBHOOK_SECRET` con los valores live y reinicia.

### Solución de problemas
| Síntoma | Causa | Solución |
|---|---|---|
| El pago se completa pero el contrato sigue en `PENDIENTE_PAGO` | Ningún webhook llega al backend | Local: abre `stripe listen`. Nube: revisa la URL del destino en Stripe |
| `stripe listen` muestra `[400]` | El `whsec_` del backend no coincide | Copia el `whsec_` correcto y reinicia el backend |
| `[500]` en las entregas | Versión de la API distinta a `2026-11-18.endive` | Ajusta la versión del destino o de la cuenta |
| `[503]` / aprobar responde 503 | Faltan `STRIPE_SECRET_KEY`, URLs o `STRIPE_WEBHOOK_SECRET` | Revisa las variables de entorno |
| Aprobar responde `502` con "Keys for idempotent requests…" en el log | Reintento con parámetros distintos (ya corregido en el código) | Actualiza el backend y vuelve a aprobar |
| El Dashboard rechaza la URL ("Invalid URL") | La URL no es pública (p. ej. `localhost` o un dominio sin TLD) | Usa `stripe listen` en local o la URL de Render |
