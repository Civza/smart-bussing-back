# Hoja de presentación (sin IA)

Esta hoja es para **presentar en vivo**. Todo ya debe estar instalado y probado con `docs/LOCAL_DEMO.md` (o con la skill `smart-bussing-local-demo`). Aquí solo está **qué abrir, qué escribir y qué debe verse**. No hace falta ningún agente de IA.

---

## 1. 30 minutos antes: levantar todo

Cierra todo lo que no vayas a usar (otros IDE, pestañas, Discord). La demo usa mucha RAM.

Abre **5 terminales** (PowerShell) y déjalas así durante toda la presentación:

| Terminal | Carpeta | Comando | Debe verse |
|---|---|---|---|
| **T1 Backend** | `smart-bussing-back` | `. .\local-env.ps1; .\mvnw spring-boot:run` | `Started SmartbussingApiApplication` |
| **T2 Stripe** | cualquiera | `stripe listen --events checkout.session.completed,checkout.session.expired --forward-to localhost:8080/api/v1/stripe/webhook` | `Ready! ... [2026-11-18.endive]` |
| **T3 Logs** | `smart-bussing-back` | Comando de logs en vivo (abajo) | Queda esperando |
| **T4 Wazuh** | `smart-bussing-back` | Comando de alertas de Wazuh (abajo) | Queda esperando |
| **T5 App** | `SmartBussingMobile` | `npx expo start --dev-client` (con `EXPO_PUBLIC_API_URL` de la guía, paso 5) | QR / "Waiting on http://localhost:8081" |

Antes de abrir T1, prende en Docker Desktop: DataFog (`docker compose -f docker-compose-dlp.yml up -d`) y Wazuh (`docker compose -f docker-compose-wazuh.yml up -d`, espera ~1 min). Prende también la web (`npm run dev` en `smart-bussing-web\smart-bussing`).

**T3 Logs:**
```powershell
Get-Content logs\smart-bussing.json -Wait -Tail 0 | ForEach-Object { $_ | ConvertFrom-Json } | Format-Table '@timestamp', event_type, threat_type, message -AutoSize
```
**T4 Wazuh:**
```powershell
docker exec smart-bussing-wazuh tail -n 0 -f /var/ossec/logs/alerts/alerts.json | ForEach-Object { $a = $_ | ConvertFrom-Json; "{0}  regla {1}  nivel {2}  {3}" -f $a.timestamp, $a.rule.id, $a.rule.level, $a.rule.description } | Where-Object { $_ -match 'regla 1001' }
```

**Ventanas que deben estar abiertas:**
- Emulador (o teléfono) con la app en el mapa.
- Navegador con 3 pestañas: `http://localhost:5173` (web), el Dashboard de Stripe en modo test (*Payments*) y Supabase staging → *Table Editor* → `contrato`.
- Postman con la colección importada.

**Chequeo final (2 minutos):**
1. `curl.exe http://localhost:8080/api/v1/ruta` → lista de rutas (8).
2. `curl.exe http://localhost:8000/health` → `"status":"UP"`.
3. En Postman: **1. Usuario → Login** (esto renueva `userToken`, que **dura 1 hora**).
4. Token de ADMIN fresco: login con Google en la web → DevTools → Local Storage → `sb-...-auth-token` → copia `access_token` a la variable `adminToken`. También **dura 1 hora**: hazlo justo antes de presentar.
5. En la app: inicia sesión con tu usuario de prueba.

---

## 2. Durante la presentación

### Demo 1: comentarios + DataFog (app)
| Haces | Se ve en la app | T3 Logs | T4 Wazuh |
|---|---|---|---|
| Ruta → **Comentar** → `Llegó puntual, buen servicio` | Aparece en la lista | `access_success` | (nada) |
| `El chofer es un idiota` | Mensaje de DataFog; **el texto se queda** | `security_alert` `OBSCENE_CONTENT` | `regla 100110 nivel 10` |
| `Llamen al 646 123 4567` | Mensaje de DataFog | `security_alert` `DLP_PII_LEAK` | `regla 100110 nivel 10` |
| Un tercer comentario rechazado (en menos de 2 min) | Mensaje de DataFog | `security_alert` | `regla 100111 nivel 12` (abuso) |

### Demo 2: ataques bloqueados (navegador o Postman, carpeta 4)
Pega en el navegador:
- `http://localhost:8080/api/v1/ruta?q=' OR 1=1--` → **403**, T4: `regla 100106 nivel 12` (SQL injection)
- `http://localhost:8080/api/v1/ruta?f=../../etc/passwd` → **403**, T4: `regla 100107 nivel 12`
- XSS: en Postman, **4. Ataques → XSS** → 403, T4: `regla 100108 nivel 10`

> Las inyecciones se detectan **en la URL**. Escritas en un formulario de la app o la web **no** generan alerta (pendiente en KAN-43). Para la demo, usa siempre la URL o Postman.

### Demo 3: anuncio pagado con Stripe (Postman, carpeta 3)
1. **Solicitud de anuncio** → 201 (guarda `idContrato`).
2. **Aprobar como ADMIN** → 200. *View → Show Postman Console* muestra el `checkout_url`.
3. Abre el `checkout_url` en el navegador y paga con `4242 4242 4242 4242`, fecha futura y cualquier CVC.
4. Muestra:
   - **T2:** `checkout.session.completed` → `[200]`.
   - **T3:** `Contrato N ACTIVO hasta ...`.
   - **Supabase** (`contrato`, recarga): estado `ACTIVO`.
   - **Stripe** (*Payments*): el pago.

### Demo 4: webhook falsificado (Postman, carpeta 3)
**Webhook con firma falsa** ×3 → 400 cada uno. T4: `regla 100112 nivel 10` y luego `regla 100113 nivel 12`.

---

## 3. Si algo falla en vivo (plan B)

| Pasa esto | Haz esto |
|---|---|
| La app o Postman responde 401 | El token venció (1 h): Postman → Login otra vez; en la app, cierra sesión y vuelve a entrar |
| Aprobar responde 401/403 | `adminToken` vencido: cópialo otra vez desde la web (sección 1, chequeo 4) |
| El emulador se cerró | Cierra apps y ábrelo otra vez desde Android Studio (o usa el teléfono). En T5 presiona `a` |
| Mapa negro | Token de Mapbox (ver la guía, paso 0). No se arregla en vivo: sigue con Postman |
| T4 no muestra nada | Wazuh tarda ~1 min en arrancar; revisa `docker ps`. Mientras tanto, enseña T3: son los mismos eventos |
| T2 muestra `[400]` | El `whsec_` no coincide: copia el de T2 a `local-env.ps1` y reinicia T1 |
| El backend no conecta a la DB | Staging pausado: usa la base de emergencia (guía, sección 11). Toma ~5 min; mejor decidirlo antes de presentar |
| Login responde `Security Block` | Límite de intentos: espera 1 minuto |

---

## 4. Al terminar
Ctrl+C en T1–T5, y luego:
```powershell
docker compose -f docker-compose-wazuh.yml down
docker compose -f docker-compose-dlp.yml down
```
Cierra el emulador.
