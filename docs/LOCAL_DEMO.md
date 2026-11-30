# Demo local: Smart Bussing completo en una computadora

Guía para correr y probar todo en local: **backend**, **DLP (DataFog)**, **web**, **app móvil**, **Stripe CLI**, **logs en vivo** y **alertas de Wazuh**.
La base de datos y el login con Google usan **Supabase staging** (si staging no está disponible, ver la sección 11: base local de emergencia). No se toca nada de Render ni de Vercel.

> **Para presentar en vivo (sin IA):** usa `docs/DEMO_PRESENTACION.md`: terminales, qué escribir, qué debe verse y plan B.
>
> **Con un agente de IA:** la skill `.claude/skills/smart-bussing-local-demo/SKILL.md` prepara todo con esta guía, lo verifica y **ensaya contigo** la hoja de presentación, para que el día de la demo no necesites al agente (en Claude Code se carga sola; en otros agentes, pídele que lea ese archivo).

```
 Teléfono (app) ──┐                       ┌── DataFog DLP  :8000 (Docker)
                  ├──► Backend :8080 ─────┤
 Navegador (web) ─┘     │   ▲             └── Supabase staging (DB + Google)
     :5173              │   └──── Stripe CLI (reenvía webhooks)
                        ├──► Resend (correos, opcional)
                        └──► logs/smart-bussing.json ──► Wazuh manager (Docker, alertas)
```

| Servicio | Carpeta | Rama | Puerto |
|---|---|---|---|
| Backend | `smart-bussing-back` | `feature/KAN-38-comentarios-ruta` (o `staging` cuando se mergee) | 8080 |
| DLP | `smart-bussing-back/dlp-service` | la misma | 8000 |
| Wazuh | `smart-bussing-back` (`docker-compose-wazuh.yml`) | la misma | — |
| Web | `smart-bussing-web/smart-bussing` | `staging` | 5173 |
| App móvil | `SmartBussingMobile` | `fix/KAN-38-report-route` (o `staging` cuando se mergee) | Metro 8081 |
| Stripe CLI | (instalada en Windows) | — | — |

---

## 0. Prerrequisitos (una sola vez)

- **Java 17**, **Docker Desktop** (encendido), **Node 20+**, **Git**.
- **Memoria RAM (importante):** todo junto usa mucha RAM. En la prueba de referencia (32 GB) el sistema se quedó sin memoria y cerró el emulador.
  - Cierra todo lo que no uses durante la demo: otros IDE (IntelliJ, Android Studio después de abrir el emulador), pestañas del navegador, juegos, Discord, etc.
  - **Baja la RAM del emulador:** Android Studio → *Device Manager* → ⋮ → *Edit* → *Show Advanced Settings* → **RAM: 2048–3072 MB** (por defecto puede tomar 4 GB o más; en la práctica llegó a usar ~7 GB). También puedes arrancarlo con `emulator -avd <nombre> -memory 3072`.
  - Docker Desktop → *Settings* → *Resources*: con **4–6 GB** alcanza para DataFog, Stripe CLI y Wazuh.
  - Consumo aproximado: emulador 3–7 GB, Docker (DataFog + Stripe + Wazuh) ~1.5 GB más la VM de Docker, backend ~0.6 GB, Metro + web ~1 GB. Si la PC tiene 16 GB, usa un **teléfono físico** en vez del emulador.
- **Disco:** la imagen de Wazuh pesa ~2.9 GB y la de DataFog ~250 MB.
- **Android:** un teléfono con depuración USB o un emulador de Android Studio. La app necesita un *dev build* (no funciona con Expo Go por Mapbox).
- **Stripe CLI:** `winget install --id Stripe.StripeCli -e` y luego `stripe login`.
- **Postman** (para llamar a la API sin terminal): `winget install --id Postman.Postman -e`. La colección está en `postman/SmartBussing-local.postman_collection.json` (ver paso 8).
- **Misma red Wi-Fi** para la PC y el teléfono. Averigua la IP de la PC con `ipconfig` (por ejemplo `192.168.1.50`).
- **Firewall de Windows:** permite que el teléfono llegue al backend (PowerShell como administrador):
  ```powershell
  New-NetFirewallRule -DisplayName "SmartBussing backend 8080" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow
  ```
- **Mapbox:** usa el *Default public token* (`pk.…`) de account.mapbox.com → *Tokens*, en `MAPBOX_DOWNLOAD_TOKEN` (app) y `MAPBOX_API_KEY` (backend). El token anterior está **revocado**: con él el mapa y el buscador de la app salen negros (en `adb logcat`: `401 Not Authorized - Invalid Token`).
- **Supabase staging** (`vldfjrqwnlzrgxwnarou`):
  - Ya tiene las migraciones V1–V3 y las 8 rutas reales copiadas de producción (KAN-41). Comprueba con `curl http://localhost:8080/api/v1/ruta` (8 rutas) una vez arrancado el backend.
  - En *Authentication → URL Configuration*, agrega `http://localhost:5173/**` a *Redirect URLs* (login con Google desde el web local). Si falta, Supabase ignora la redirección y te manda al *Site URL* (`smart-bussing.vercel.app`).
  - Para el formulario de anuncios del web: crea el bucket `lugar` ejecutando `smart-bussing-web/smart-bussing/supabase/storage-lugar-bucket.sql` en el *SQL Editor*. Sin él, el formulario no puede subir el logo (puedes usar la colección de Postman en su lugar, paso 8).

---

## 1. DLP (DataFog), primero

```powershell
cd C:\Users\emili\smart-bussing-back
docker compose -f docker-compose-dlp.yml up -d --build
curl http://localhost:8000/health
```
Debe responder `{"status": "UP", ...}`. Si el contenedor no está, el backend usa su filtro local de respaldo (menos preciso).

---

## 2. Backend

El backend **no lee el `.env` solo**: las variables deben estar en la terminal donde lo arrancas. Crea un archivo `local-env.ps1` (no lo subas a Git) con tus valores y cárgalo:

```powershell
# local-env.ps1  — valores de staging; NO commitear
$env:PROD_DB_URL      = "jdbc:postgresql://aws-1-us-east-1.pooler.supabase.com:5432/postgres?sslmode=require"   # Session pooler de staging
$env:PROD_DB_USERNAME = "postgres.vldfjrqwnlzrgxwnarou"   # CON el sufijo .<ref>, si no: "no tenant identifier"
$env:PROD_DB_PASSWORD = "<password de la DB>"             # la de la base (Project Settings → Database), no la anon key
$env:MAPBOX_API_KEY   = "<token de Mapbox>"
$env:APP_JWT_SECRET   = "<32+ bytes aleatorios>"          # openssl rand -base64 48
$env:SUPABASE_URL     = "https://vldfjrqwnlzrgxwnarou.supabase.co"
$env:CORS_ALLOWED_ORIGINS = "http://localhost:5173"
$env:DLP_SERVICE_URL  = "http://localhost:8000/api/dlp/scan"

# Stripe (modo test)
$env:STRIPE_SECRET_KEY     = "rk_test_..."                 # o sk_test_...
$env:STRIPE_WEBHOOK_SECRET = "whsec_..."                   # el que imprime `stripe listen` (paso 3)
$env:STRIPE_SUCCESS_URL    = "http://localhost:5173/pago/exito?session_id={CHECKOUT_SESSION_ID}"
$env:STRIPE_CANCEL_URL     = "http://localhost:5173/pago/cancelado"
$env:STRIPE_PRECIO_MENSUAL    = "49900"
$env:STRIPE_PRECIO_TRIMESTRAL = "129900"
$env:STRIPE_PRECIO_ANUAL      = "449900"

# Resend (opcional; sin llave no se envían correos)
$env:RESEND_API_KEY    = "re_..."
$env:RESEND_TEAM_EMAIL = "delivered@resend.dev"
```

> **Conexión a la DB:** usa el *Session pooler* (puerto **5432**) de arriba. El host directo `db.vldfjrqwnlzrgxwnarou.supabase.co` solo tiene IPv6 y en muchas redes no conecta; el *Transaction pooler* (6543) no va bien con Hibernate. No uses el `.env` de producción para esta demo.
>
> **Arranca el backend desde la carpeta `smart-bussing-back`:** el log JSON se escribe en `logs/smart-bussing.json` relativo a la carpeta desde donde se arranca, y Wazuh (paso 7) lee justo esa carpeta.

```powershell
cd C:\Users\emili\smart-bussing-back
git switch feature/KAN-38-comentarios-ruta
. .\local-env.ps1
.\mvnw spring-boot:run
```
Comprueba (en otra terminal):
```powershell
curl http://localhost:8080/api/v1/ruta              # 200 con las rutas
curl http://localhost:8080/api/v1/reporteRuta/ruta/1  # 200 (lista, puede ser [])
```

---

## 3. Stripe CLI (webhook de pagos)

En otra terminal, con el backend corriendo:
```powershell
stripe listen --events checkout.session.completed,checkout.session.expired --forward-to localhost:8080/api/v1/stripe/webhook
```
- Revisa que la línea `Ready!` diga **API Version `2026-11-18.endive`**.
- Copia el `whsec_...` a `STRIPE_WEBHOOK_SECRET` en `local-env.ps1` y **reinicia el backend** (solo la primera vez; el secreto no cambia entre ejecuciones).
- Deja esta ventana abierta durante toda la demo.
- Si la CLI corre dentro de Docker Desktop, usa `--forward-to host.docker.internal:8080/api/v1/stripe/webhook`.

---

## 4. Web

```powershell
cd C:\Users\emili\smart-bussing-web\smart-bussing
git switch staging
git pull
npm install
```
Crea `.env.local`:
```
VITE_SUPABASE_URL=https://vldfjrqwnlzrgxwnarou.supabase.co
VITE_SUPABASE_ANON_KEY=<anon key de Supabase staging>
VITE_API_URL=http://localhost:8080
```
> `VITE_API_URL` va **sin** `/api/v1` (el web lo agrega solo).

```powershell
npm run dev
```
Abre `http://localhost:5173`.

---

## 5. App móvil

```powershell
cd C:\Users\<tu-usuario>\SmartBussingMobile
git switch fix/KAN-38-report-route        # o staging cuando se mergee
# .env con MAPBOX_DOWNLOAD_TOKEN=pk.… (el Default public token de Mapbox, ver paso 0)
npm install
```
Apunta la app a tu backend local (va **con** `/api/v1`):
```powershell
$env:EXPO_PUBLIC_API_URL = "http://192.168.1.50:8080/api/v1"   # IP de tu PC (teléfono físico)
# Emulador de Android Studio: $env:EXPO_PUBLIC_API_URL = "http://10.0.2.2:8080/api/v1"
```
- **Primera vez** (instala el dev build en el teléfono/emulador): `npx expo run:android`
- **Siguientes veces** (si ya está instalado): `npx expo start --dev-client`

> Si cambias `EXPO_PUBLIC_API_URL`, reinicia Metro con `npx expo start --dev-client --clear`.
> Comprueba desde el navegador **del teléfono** que `http://<IP>:8080/api/v1/ruta` responde; si no, revisa el firewall y que estén en la misma Wi-Fi.

---

## 6. Logs en vivo

El backend escribe un JSON por línea en `smart-bussing-back\logs\smart-bussing.json` (rota cada día, guarda 7). Cada evento trae `event_type` (`security_alert`, `auth_failure`, `access_success`, `rate_limit_exceeded`, `stripe_error`, `email_send_failed`, …), `threat_type` (`OBSCENE_CONTENT`, `DLP_PII_LEAK`, `SQL_INJECTION`, …), `client_ip` y `message`.

En una terminal **aparte** (PowerShell, sin instalar nada), desde `smart-bussing-back`:
```powershell
Get-Content logs\smart-bussing.json -Wait -Tail 0 |
  ForEach-Object { $_ | ConvertFrom-Json } |
  Format-Table '@timestamp', event_type, threat_type, client_ip, message -AutoSize
```
Solo alertas de seguridad: agrega `| Where-Object event_type -eq 'security_alert'` antes de `Format-Table`.

En Linux/macOS: `tail -n 0 -f logs/smart-bussing.json | jq -c '{t: ."@timestamp", event_type, threat_type, message}'`.

Otros logs útiles:
- `docker logs -f smart-bussing-dlp` (DataFog) y la ventana de `stripe listen` (webhooks).
- La consola de `mvnw spring-boot:run` y la de Metro.
- `adb logcat | Select-String Mapbox` para errores del mapa en la app.

---

## 7. Wazuh: alertas en la terminal (sin dashboard)

Wazuh lee el mismo `logs/smart-bussing.json` del paso 6 y a cada evento le pone **número de regla, nivel (0–15), descripción y MITRE**. También detecta patrones por frecuencia (por ejemplo, "3 comentarios rechazados en 2 min" → regla 100111). Las alertas se ven **en una terminal**. El **dashboard web no se usa** porque es demasiado pesado para una laptop (ver abajo) y no aporta datos nuevos: muestra las mismas alertas con gráficas.

El repo trae un Wazuh manager listo: `docker-compose-wazuh.yml` + `wazuh/config/` (`ossec.conf` con el `<localfile>` del log, el decoder y las reglas 100100–100116). Monta `logs/` en **solo lectura**. Usa ~1 GB de RAM.

```powershell
cd C:\Users\<tu-usuario>\smart-bussing-back
# el backend ya debe haber arrancado al menos una vez desde esta carpeta (para que exista logs\)
docker compose -f docker-compose-wazuh.yml up -d
```
Espera ~1 minuto a que arranque. En una **terminal aparte** (déjala abierta durante toda la demo) mira las alertas en vivo:
```powershell
docker exec smart-bussing-wazuh tail -n 0 -f /var/ossec/logs/alerts/alerts.json |
  ForEach-Object { $a = $_ | ConvertFrom-Json; "{0}  regla {1}  nivel {2}  {3}" -f $a.timestamp, $a.rule.id, $a.rule.level, $a.rule.description }
```
Se ve así (una línea por alerta):
```
2026-11-30T17:11:09.619+0000  regla 100106  nivel 12  Smart Bussing ALERTA CRÍTICA: Intento de SQL Injection bloqueado desde IP ... en /api/v1/ruta
2026-11-30T17:22:12.570+0000  regla 100110  nivel 10  Smart Bussing ALERTA DLP: Contenido obsceno o fuga de datos detectada en comentario por DataFog ... [Ruta 48, ...]
```
Para ver **solo** las de Smart Bussing (Wazuh también genera alertas propias del contenedor), agrega `| Where-Object { $_ -match 'regla 1001' }` al final. En Linux/macOS: `docker exec smart-bussing-wazuh tail -n 0 -f /var/ossec/logs/alerts/alerts.json | jq -r 'select(.rule.id|startswith("1001")) | "\(.timestamp[11:19])  regla \(.rule.id)  nivel \(.rule.level)  \(.rule.description)"'`.

Prueba rápida, sin escribir nada en la base:
```powershell
curl.exe -s -o NUL "http://localhost:8080/api/v1/ruta?q=%27%20OR%201%3D1--"                 # 100106 SQL injection (nivel 12)
curl.exe -s -o NUL "http://localhost:8080/api/v1/ruta?q=%3Cscript%3Ealert(1)%3C/script%3E"    # 100108 XSS (nivel 10)
curl.exe -s -o NUL "http://localhost:8080/api/v1/ruta?f=../../etc/passwd"                      # 100107 Path traversal (nivel 12)
curl.exe -s -o NUL -X POST http://localhost:8080/api/v1/stripe/webhook -H "Stripe-Signature: t=1,v1=bad" -d "{}"   # 100112 (nivel 10)
```
Varios logins fallidos seguidos disparan **100102** (nivel 5) y, al pasar el límite, **100105** (rate limit, nivel 8).

> Las inyecciones se detectan **solo en la URL** (`SecurityAuditFilter`). Escritas en un formulario de la app o la web (comentario, login) **no** generan alerta: van en el cuerpo de la petición (pendiente en KAN-43). Para probarlas usa la URL, el navegador o Postman (carpeta 4).

Notas:
- Si cambias algo en `wazuh/config/`, recrea el contenedor: `docker compose -f docker-compose-wazuh.yml up -d --force-recreate` (`restart` **no** vuelve a copiar la configuración).
- Apágalo al terminar: `docker compose -f docker-compose-wazuh.yml down`. Si la PC anda corta de RAM, primero baja la del emulador o usa un teléfono (paso 0).
- **¿Por qué no hay dashboard web?** El dashboard no es un contenedor más: necesita además el **Wazuh indexer** (OpenSearch, en Java, que guarda e indexa las alertas) y el **Wazuh dashboard** (OpenSearch Dashboards). Wazuh pide **mínimo 4 vCPU y 8 GB de RAM** solo para eso (el indexer reserva 1–4 GB de heap), unos 3–4 GB más de imágenes y certificados TLS entre los tres. Sumado al emulador, Docker, backend, web y Metro, una laptop normal se queda sin memoria: en la prueba de referencia (32 GB) el sistema cerró el emulador con solo el manager. El dashboard va en una VM en la nube (pendiente).
- En Linux con Docker Desktop, la carpeta del repo debe estar dentro de `/home` (Docker Desktop solo comparte esa ruta por defecto). En Windows, `C:\Users\...` ya está compartida.

---

## 8. Usuarios, tokens y Postman

### Colección de Postman
Postman → *Import* → `postman/SmartBussing-local.postman_collection.json`. En la colección → *Variables*, llena:

| Variable | Valor |
|---|---|
| `baseUrl` | `http://localhost:8080/api/v1` (ya viene) |
| `userEmail`, `userPassword` | Tu usuario de prueba (contraseña de 8 a 72 caracteres) |
| `adminToken` | Token de un ADMIN (ver abajo) |
| `idRuta`, `idRutaBloqueada` | `48` y `45` (ya vienen; la 45 está inactiva en staging) |

Carpetas, en orden:
- **0. Salud**: rutas y comentarios. No escribe nada.
- **1. Usuario**: registrar (solo la primera vez) y *Login*, que guarda `userToken` solo.
- **2. Comentarios + DataFog**: limpio (201), grosería y teléfono (400), ruta bloqueada (403), sin token (401). Escribe en la base.
- **3. Stripe**: *Solicitud* guarda `idContrato`, y *Aprobar* guarda `checkoutUrl` y lo imprime en la consola de Postman (*View → Show Postman Console*). Ábrelo en el navegador y paga con `4242 4242 4242 4242`. Escribe en la base.
- **4. Ataques para Wazuh**: SQLi, XSS, path traversal y login fallido. No escriben nada.

Cada petición trae un test con el código HTTP esperado. Con *Run collection* corres una carpeta completa y ves cuáles pasan.

> **No hay pantalla para aprobar contratos.** El web todavía no tiene vista de ADMIN, así que la aprobación solo se hace por API: Postman o `curl`.

### Tokens

- **App (usuario normal):** regístrate desde la app o usa un usuario existente; el login devuelve un token de 1 h que la app guarda en memoria.
- **ADMIN (para aprobar contratos):** obtén un token de cualquiera de estas formas:
  - `POST http://localhost:8080/api/v1/user/login` con `{"email": "...", "password": "..."}` de un usuario con `rol = ADMIN` → `response.token`.
  - O inicia sesión con Google en el web y copia el `access_token` de Supabase (DevTools → Application → Local Storage → `sb-...-auth-token`).
  - Úsalo como `Authorization: Bearer <token>`.

---

## 9. Guion de la demo

### A. Comentarios por ruta + DataFog (app)
1. Inicia sesión en la app.
2. En el mapa abre una ruta → **Comentar**. Se ven solo los comentarios de esa ruta (o "Aún no hay comentarios en esta ruta").
3. Publica `Pasó a tiempo, buen servicio` → aparece en la lista (201).
4. Publica `llámame al 6461234567` → aparece el mensaje de DataFog y **el texto se conserva** (400 `DLP_PII_LEAK`).
5. Publica un comentario con una grosería → rechazado (400 `OBSCENE_CONTENT`).
6. En la vista de logs en vivo (paso 6) aparecen los `security_alert`, y en Wazuh (paso 7) las reglas **100110** (DLP, nivel 10) y, si publicas 3 rechazados en 2 min, **100111** (abuso, nivel 12).

### B. Anuncio pagado (web + API + Stripe)
1. En `http://localhost:5173`, llena el formulario de anuncio (con logo) y elige un plan. *(Sin bucket `lugar` el logo no sube: usa la carpeta **3. Stripe** de la colección de Postman, paso 8.)*
2. La respuesta (o la tabla `contrato`) da el `id_contrato`.
3. Aprueba como ADMIN:
   ```powershell
   curl.exe -X POST http://localhost:8080/api/v1/contrato/<id_contrato>/aprobar -H "Authorization: Bearer <token ADMIN>"
   ```
4. Abre el `checkout_url` de la respuesta y paga con `4242 4242 4242 4242` (fecha futura, cualquier CVC).
5. En la ventana de `stripe listen` aparece `checkout.session.completed` → `[200]`; el contrato pasa a **ACTIVO** y el navegador vuelve a `/pago/exito`. En los logs en vivo aparece `Contrato N ACTIVO hasta ...`.
6. (Opcional) Webhook falso: `curl.exe -X POST http://localhost:8080/api/v1/stripe/webhook -H "Stripe-Signature: t=1,v1=bad" -d "{}"` → 400 y en Wazuh la regla **100112** (nivel 10).

---

## 10. Solución de problemas

| Síntoma | Causa probable | Solución |
|---|---|---|
| El backend no arranca: `Could not resolve placeholder` | Falta una variable | Carga `local-env.ps1` en esa misma terminal |
| DB: `no tenant identifier provided` | Usuario sin el sufijo del proyecto | `PROD_DB_USERNAME = postgres.vldfjrqwnlzrgxwnarou` |
| DB: `could not translate host name db.<ref>.supabase.co` | Host directo solo IPv6 | Usa el Session pooler `aws-1-us-east-1.pooler.supabase.com:5432` |
| DB: `password authentication failed` | Contraseña equivocada (o vieja en la URL) | La de *Project Settings → Database*; no la pongas dentro de la URL |
| Mapa y buscador negros en la app | Token de Mapbox revocado/inválido (`401 Invalid Token` en `adb logcat`) | *Default public token* (`pk.`) en `MAPBOX_DOWNLOAD_TOKEN`; reinicia Metro con `--clear` |
| El emulador se cierra solo / la PC se congela | Sin RAM (el sistema mata el emulador) | Cierra apps, baja la RAM del emulador a 2–3 GB (paso 0) o usa un teléfono físico |
| La app no muestra rutas o comentar da 404 | La DB no tiene rutas | `GET /api/v1/ruta` debe dar 8 rutas en staging |
| Login responde `Security Block` / 429 | Rate limit por IP tras varios intentos seguidos | Espera ~1 minuto y vuelve a intentar |
| Supabase staging pausado o sin credenciales | El proyecto se pausa por inactividad (plan gratis) o no tienes la contraseña | Paso 11 (base local de emergencia) |
| Wazuh no muestra alertas `1001xx` | No existe `logs\` o el backend se arrancó desde otra carpeta | Arranca el backend desde `smart-bussing-back` y luego `docker compose -f docker-compose-wazuh.yml up -d --force-recreate` |
| El backend no arranca: error de esquema (`validate`) | La DB no tiene las migraciones | Supabase staging ya tiene V1–V3; revisa que apuntes a staging |
| La app dice "No se pudieron cargar los comentarios" | El teléfono no llega al backend | IP correcta, misma Wi-Fi, firewall 8080, reinicia Metro con `--clear` |
| Comentarios con insultos o teléfonos sí se publican | DataFog apagado | `docker compose -f docker-compose-dlp.yml up -d` y `curl :8000/health` |
| Publicar en la app manda al login | Token vencido (1 h) | Inicia sesión otra vez |
| El web da error de CORS | El origen no está permitido | `CORS_ALLOWED_ORIGINS=http://localhost:5173` y reinicia el backend |
| El login con Google regresa a otra URL | Falta la redirect URL | Agrega `http://localhost:5173/**` en Supabase |
| Aprobar responde 401 / 403 | Sin token / el usuario no es ADMIN | Paso 8 |
| Aprobar responde 503 | Faltan variables de Stripe | `STRIPE_SECRET_KEY`, `STRIPE_SUCCESS_URL`, `STRIPE_CANCEL_URL` |
| Pagas pero el contrato sigue en `PENDIENTE_PAGO` | `stripe listen` cerrado | Ábrelo y reenvía: `stripe events resend evt_...` |
| `stripe listen` muestra `[400]` | `whsec_` distinto | Copia el de la CLI y reinicia el backend |
| `stripe listen` muestra `[500]` | Versión de API distinta | Debe ser `2026-11-18.endive` |

---

## 11. Emergencia: backend con base de datos local

Úsalo **solo si Supabase staging no está disponible**: el proyecto se pausó por inactividad, no tienes la contraseña de la DB o no hay red. Levanta un Postgres 17 en Docker con todo lo necesario para la demo y para los tests.

### 11.1 Base para la demo (puerto 5435)
```powershell
cd C:\Users\<tu-usuario>\smart-bussing-back
docker compose -f docker-compose-localdb.yml up -d
docker logs -f smart-bussing-localdb     # espera "== base local lista" y sal con Ctrl+C
```
La primera vez carga, en este orden (`database/local/init.sql`):
1. lo mínimo de Supabase (roles `anon`, `authenticated`, `service_role`, `supabase_admin` y la tabla `auth.users`);
2. `database/schema_backup.sql` y las migraciones V1, V2 (las dos) y V3;
3. **8 rutas reales** con sus coordenadas (`database/local/seed_rutas.sql`, copia de producción, sin datos de personas);
4. **2 usuarios de prueba** (solo locales):

| Usuario | Contraseña | Rol |
|---|---|---|
| `admin@local.test` | `Admin1234!` | ADMIN (para aprobar contratos) |
| `usuario@local.test` | `Usuario1234!` | USER (para comentar) |

En `local-env.ps1` cambia **solo** la DB y vuelve a arrancar el backend (paso 2):
```powershell
$env:PROD_DB_URL      = "jdbc:postgresql://localhost:5435/postgres"
$env:PROD_DB_USERNAME = "postgres"
$env:PROD_DB_PASSWORD = "postgres"
```
Comprueba: `curl.exe http://localhost:8080/api/v1/ruta` debe devolver 8 rutas.

Qué cambia frente a staging:
- **Login con Google no sirve**: Supabase no conoce estos usuarios. Usa los de la tabla. En Postman, `userEmail` = `usuario@local.test`, y para `adminToken` haz login con `admin@local.test` y copia `response.token`.
- Stripe, DataFog, logs y Wazuh funcionan igual.
- Empezar de cero (borra los datos): `docker compose -f docker-compose-localdb.yml down -v` y otra vez `up -d`.
- La carga solo corre al **crear** el volumen. Si cambias algo en `database/`, usa `down -v`.

### 11.2 Base para los tests del backend (puerto 5433)
`./mvnw test` usa el perfil `test` (`src/test/resources/application-test.properties`): Postgres en `localhost:5433`, base `smartbuss_test`, usuario `smartbusser`, como en CI. El mismo compose la trae **sin datos**, porque los tests crean los suyos:
```powershell
docker compose -f docker-compose-localdb.yml --profile test up -d testdb
docker logs smart-bussing-testdb          # debe decir "== base de tests lista"
$env:MAPBOX_API_KEY = "dummy"; .\mvnw test
docker compose -f docker-compose-localdb.yml --profile test down -v   # al terminar
```
Referencia: 308 tests, 0 fallas (2026-11-30). Si la base no está arriba, unos 100 tests de integración fallan con `ApplicationContext failure threshold exceeded`.
