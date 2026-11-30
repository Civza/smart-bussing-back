# Demo local: los 5 servicios de Smart Bussing en una computadora

Guía para correr y probar todo en local: **backend**, **DLP (DataFog)**, **web**, **app móvil** y **Stripe CLI**.
La base de datos y el login con Google usan **Supabase staging** (no se instala Postgres local). No se toca nada de Render ni de Vercel.

```
 Teléfono (app) ──┐                       ┌── DataFog DLP  :8000 (Docker)
                  ├──► Backend :8080 ─────┤
 Navegador (web) ─┘     │   ▲             └── Supabase staging (DB + Google)
     :5173              │   └──── Stripe CLI (reenvía webhooks)
                        └──► Resend (correos, opcional)
```

| Servicio | Carpeta | Rama | Puerto |
|---|---|---|---|
| Backend | `smart-bussing-back` | `feature/KAN-38-comentarios-ruta` (o `staging` cuando se mergee) | 8080 |
| DLP | `smart-bussing-back/dlp-service` | la misma | 8000 |
| Web | `smart-bussing-web/smart-bussing` | `staging` | 5173 |
| App móvil | `smartBussing/SmartBussingMobile-KAN38` | `feature/KAN-38-comentarios` | Metro 8081 |
| Stripe CLI | (instalada en Windows) | — | — |

---

## 0. Prerrequisitos (una sola vez)

- **Java 17**, **Docker Desktop** (encendido), **Node 20+**, **Git**.
- **Android:** un teléfono con depuración USB o un emulador de Android Studio. La app necesita un *dev build* (no funciona con Expo Go por Mapbox).
- **Stripe CLI:** `winget install --id Stripe.StripeCli -e` y luego `stripe login`.
- **Misma red Wi-Fi** para la PC y el teléfono. Averigua la IP de la PC con `ipconfig` (por ejemplo `192.168.1.50`).
- **Firewall de Windows:** permite que el teléfono llegue al backend (PowerShell como administrador):
  ```powershell
  New-NetFirewallRule -DisplayName "SmartBussing backend 8080" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow
  ```
- **Supabase staging** (`vldfjrqwnlzrgxwnarou`):
  - En *Authentication → URL Configuration*, agrega `http://localhost:5173/**` a *Redirect URLs* (login con Google desde el web local).
  - Para el formulario de anuncios del web: crea el bucket `lugar` ejecutando `smart-bussing-web/smart-bussing/supabase/storage-lugar-bucket.sql` en el *SQL Editor*. Sin él, el formulario no puede subir el logo (puedes usar Postman en su lugar, paso 7).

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
$env:PROD_DB_URL      = "jdbc:postgresql://<pooler-host>:5432/postgres?sslmode=require"   # Session pooler de Supabase staging
$env:PROD_DB_USERNAME = "postgres.vldfjrqwnlzrgxwnarou"
$env:PROD_DB_PASSWORD = "<password de la DB>"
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
cd C:\Users\emili\smartBussing\SmartBussingMobile-KAN38
copy ..\SmartBussingMobile\.env .env      # trae MAPBOX_DOWNLOAD_TOKEN (necesario para compilar)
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

## 6. Usuarios y tokens

- **App (usuario normal):** regístrate desde la app o usa un usuario existente; el login devuelve un token de 1 h que la app guarda en memoria.
- **ADMIN (para aprobar contratos):** obtén un token de cualquiera de estas formas:
  - `POST http://localhost:8080/api/v1/user/login` con `{"email": "...", "password": "..."}` de un usuario con `rol = ADMIN` → `response.token`.
  - O inicia sesión con Google en el web y copia el `access_token` de Supabase (DevTools → Application → Local Storage → `sb-...-auth-token`).
  - Úsalo como `Authorization: Bearer <token>`.

---

## 7. Guion de la demo

### A. Comentarios por ruta + DataFog (app)
1. Inicia sesión en la app.
2. En el mapa abre una ruta → **Comentar**. Se ven solo los comentarios de esa ruta (o "Aún no hay comentarios en esta ruta").
3. Publica `Pasó a tiempo, buen servicio` → aparece en la lista (201).
4. Publica `llámame al 6461234567` → aparece el mensaje de DataFog y **el texto se conserva** (400 `DLP_PII_LEAK`).
5. Publica un comentario con una grosería → rechazado (400 `OBSCENE_CONTENT`).
6. Comprueba en `logs/smart-bussing.json` los eventos `security_alert`.

### B. Anuncio pagado (web + API + Stripe)
1. En `http://localhost:5173`, llena el formulario de anuncio (con logo) y elige un plan. *(Sin bucket `lugar`: manda la solicitud con Postman a `POST /api/v1/anuncio/solicitud`, ver README.)*
2. La respuesta (o la tabla `contrato`) da el `id_contrato`.
3. Aprueba como ADMIN:
   ```powershell
   curl.exe -X POST http://localhost:8080/api/v1/contrato/<id_contrato>/aprobar -H "Authorization: Bearer <token ADMIN>"
   ```
4. Abre el `checkout_url` de la respuesta y paga con `4242 4242 4242 4242` (fecha futura, cualquier CVC).
5. En la ventana de `stripe listen` aparece `checkout.session.completed` → `[200]`; el contrato pasa a **ACTIVO** y el navegador vuelve a `/pago/exito`.

---

## 8. Solución de problemas

| Síntoma | Causa probable | Solución |
|---|---|---|
| El backend no arranca: `Could not resolve placeholder` | Falta una variable | Carga `local-env.ps1` en esa misma terminal |
| El backend no arranca: error de esquema (`validate`) | La DB no tiene las migraciones | Supabase staging ya tiene V1–V3; revisa que apuntes a staging |
| La app dice "No se pudieron cargar los comentarios" | El teléfono no llega al backend | IP correcta, misma Wi-Fi, firewall 8080, reinicia Metro con `--clear` |
| Comentarios con insultos o teléfonos sí se publican | DataFog apagado | `docker compose -f docker-compose-dlp.yml up -d` y `curl :8000/health` |
| Publicar en la app manda al login | Token vencido (1 h) | Inicia sesión otra vez |
| El web da error de CORS | El origen no está permitido | `CORS_ALLOWED_ORIGINS=http://localhost:5173` y reinicia el backend |
| El login con Google regresa a otra URL | Falta la redirect URL | Agrega `http://localhost:5173/**` en Supabase |
| Aprobar responde 401 / 403 | Sin token / el usuario no es ADMIN | Paso 6 |
| Aprobar responde 503 | Faltan variables de Stripe | `STRIPE_SECRET_KEY`, `STRIPE_SUCCESS_URL`, `STRIPE_CANCEL_URL` |
| Pagas pero el contrato sigue en `PENDIENTE_PAGO` | `stripe listen` cerrado | Ábrelo y reenvía: `stripe events resend evt_...` |
| `stripe listen` muestra `[400]` | `whsec_` distinto | Copia el de la CLI y reinicia el backend |
| `stripe listen` muestra `[500]` | Versión de API distinta | Debe ser `2026-11-18.endive` |
