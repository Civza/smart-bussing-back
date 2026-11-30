---
name: smart-bussing-local-demo
description: Prepara, verifica y ENSAYA la demo local de Smart Bussing (backend, DataFog, web, app móvil, Stripe CLI, logs en vivo y alertas de Wazuh en la terminal) siguiendo docs/LOCAL_DEMO.md, para que la persona la presente después SIN IA usando docs/DEMO_PRESENTACION.md. Úsala cuando pidan "levantar todo en local", "la demo local", "probar todo", "correr el proyecto en mi laptop", o probar comentarios/DataFog, Stripe, logs o Wazuh en local.
---

# Demo local de Smart Bussing: preparar y ensayar para presentar sin IA

**Objetivo:** dejar todo instalado, configurado, probado y **ensayado**, para que el día de la presentación **la persona lo levante y lo presente sola, sin ningún agente de IA**. Tú preparas y verificas; la persona presenta.

Documentos:
- **`docs/LOCAL_DEMO.md`**: la guía de instalación y configuración (fuente de verdad). Léela completa y síguela **en orden**.
- **`docs/DEMO_PRESENTACION.md`**: la hoja que la persona usa en vivo (terminales, qué escribir, qué debe verse, plan B). Todo lo que la persona necesite el día de la demo **tiene que estar ahí**, no en tu memoria ni en este chat.

## Fases
1. **Preparar** (secciones 0–8 de la guía): instalar, configurar archivos (`local-env.ps1`, `.env.local`, `.env` de la app) y levantar cada servicio.
2. **Verificar**: la tabla "Pasos y verificación" de abajo, paso por paso.
3. **Ensayo guiado**: la persona ejecuta **ella misma** cada paso de `docs/DEMO_PRESENTACION.md`, en sus propias terminales. Tú solo observas, explicas y corriges. No ejecutes la demo por ella.
4. **Entrega**: la persona apaga todo y lo vuelve a levantar **sola** siguiendo la hoja, de principio a fin. Si se atora, el problema está en la hoja: corrígela y repitan. Termina cuando lo logre sin ayuda.

## Reglas (no negociables)

1. **Secretos:** nunca imprimas, copies al chat ni hagas commit de `.env`, `local-env.ps1`, contraseñas de DB, llaves de Stripe (`sk_`/`rk_`/`whsec_`), tokens de Mapbox ni tokens JWT. Si necesitas un valor, **pídeselo al usuario** y dile en qué archivo ponerlo. Para comprobar que existe, revisa solo si está vacío o no, sin mostrarlo.
2. **Base de datos:** staging (`vldfjrqwnlzrgxwnarou`) es compartida. **No** corras SQL que escriba ni migraciones ahí. Los datos de la demo (comentarios, contratos) se crean solo a través de la app o la API. Si falta algo en staging (rutas, bucket, Redirect URL), avísale al usuario: lo aplica él o se abre ticket en Jira (proyecto KAN).
3. **Nunca** uses el `.env` de producción ni las credenciales de prod para la demo.
4. **Stripe solo en modo test:** rechaza cualquier llave que no empiece con `sk_test_` o `rk_test_`.
5. **No borres** volúmenes ni contenedores que no hayas creado tú en esta sesión. `down -v` solo sobre `smart-bussing-localdb` y solo si el usuario lo acepta.
6. Sin `git push` ni merges sin que el usuario lo pida.
7. **Nada puede depender de ti el día de la demo.** Los servicios deben correr en terminales que la persona abrió (no en procesos en segundo plano de tu sesión, que mueren al cerrarla). Si usaste un comando o un ajuste que no está en la guía ni en la hoja, **agrégalo** a `docs/LOCAL_DEMO.md` o `docs/DEMO_PRESENTACION.md` y avísale a la persona.
8. Si un paso falla, **detente**: busca el síntoma en la sección 10 ("Solución de problemas"), aplica la solución y vuelve a verificar. No sigas al siguiente paso con uno roto.

## 0. Antes de empezar (pre-vuelo)

Detecta el sistema operativo y usa los comandos de la guía que correspondan: la guía está en **PowerShell (Windows)**; en Linux/macOS usa los equivalentes.

Revisa y reporta en una tabla:
- **RAM libre:** Windows `Get-CimInstance Win32_OperatingSystem | Select FreePhysicalMemory`, Linux `free -h`.
  - Con menos de ~8 GB libres: recomienda **teléfono físico** en vez de emulador. Wazuh (manager, ~1 GB) sí va: es parte de la demo. **Nunca** levantes el dashboard web de Wazuh (indexer + dashboard): no cabe en una laptop y no hace falta.
  - Recuérdale al usuario **cerrar apps que no use** (otros IDE, pestañas del navegador, Discord) y **bajar la RAM del emulador a 2–3 GB** (sección 0 de la guía). En la prueba de referencia el sistema cerró el emulador por falta de memoria.
- **Disco libre:** al menos ~4 GB (más ~3 GB si va a usar Wazuh).
- **Herramientas:** Java 17, Docker Desktop **encendido** (`docker info`), Node 20+, Git, Stripe CLI, Postman (opcional) y Android Studio o un teléfono.
- **Ramas:** backend `feature/KAN-38-comentarios-ruta` (o `staging` si ya se mergeó); app `fix/KAN-38-report-route` (o `staging`); web `staging`. Antes de cambiar de rama, `git status` para no perder cambios.
- **Decide la base de datos** con el usuario:
  - **Staging (normal):** necesita la contraseña de la DB de staging. Si está pausado en Supabase, el usuario debe reactivarlo (Dashboard → *Restore*).
  - **Emergencia (sección 11):** si no hay contraseña, staging está caído o no hay red. Postgres local con 8 rutas y usuarios `admin@local.test` / `usuario@local.test`.

## Pasos y verificación

Después de **cada** paso, corre la verificación y muestra el resultado antes de seguir.

| Paso de la guía | Verificación | Resultado esperado |
|---|---|---|
| 1. DataFog | `curl http://localhost:8000/health` | `{"status":"UP", ... "datafog_available": true}` |
| 11.1 (solo emergencia) Base local | `docker logs smart-bussing-localdb` | `== base local lista` |
| 2. Backend | `curl http://localhost:8080/api/v1/ruta` | 200 con **8 rutas** (en staging o en la base local) |
| 2. Backend | `curl http://localhost:8080/api/v1/reporteRuta/ruta/48` | 200 con una lista (puede ser `[]`) |
| 3. Stripe CLI | Ventana de `stripe listen` | `Ready! ... API Version [2026-11-18.endive]` |
| 3. Stripe CLI | Webhook con firma falsa (sección 7, prueba rápida) | **400** (si es 503, falta `STRIPE_WEBHOOK_SECRET`) |
| 4. Web | Abrir `http://localhost:5173` | Carga. El login con Google vuelve a `localhost:5173/dashboard` (no a vercel.app) |
| 5. App | Abrir la app → *Dev (Dashboard)* | Mapa de Ensenada visible (no negro) y lista "Rutas Disponibles" con *Comentar* |
| 6. Logs en vivo | Terminal aparte con `Get-Content ... -Wait` | Aparecen eventos al usar la app |
| 7. Wazuh (arranque) | `docker compose -f docker-compose-wazuh.yml up -d` y, en otra terminal, el comando de alertas en vivo de la sección 7 | La terminal queda esperando; cada prueba de abajo imprime su `regla 1001xx` |
| 7. Wazuh (verificación) | `docker exec smart-bussing-wazuh grep -c "<rule id" /var/ossec/etc/rules/local_rules.xml` y la terminal de alertas abierta | `17`; al correr la prueba rápida salen líneas `regla 1001xx  nivel N  ...` |

## Guion de pruebas (sección 9 de la guía + Postman, sección 8)

Corre la colección `postman/SmartBussing-local.postman_collection.json` carpeta por carpeta (con *Run collection*), o los pasos manuales, y llena esta tabla:

| Prueba | Esperado | Dónde se ve |
|---|---|---|
| Comentario limpio | 201 y aparece en la lista de la ruta | App / Postman |
| Grosería | 400, el texto se conserva en la app | App, log `security_alert` `OBSCENE_CONTENT`, Wazuh 100110 |
| Teléfono (`646 123 4567`) | 400 | Log `DLP_PII_LEAK`, Wazuh 100110 |
| Ruta 45 (inactiva) | 403 | Log `resource_forbidden`, Wazuh 100104 |
| Sin sesión | La app manda al login / 401 | App / Postman |
| SQLi, XSS, path traversal (carpeta 4) | 403 | Log `security_alert`, Wazuh 100106 / 100108 / 100107 |
| Solicitud de anuncio | 201 con `id_contrato` | Postman (carpeta 3) |
| Aprobar como ADMIN | 200 con `checkout_url` | Postman (consola) |
| Pago con `4242 4242 4242 4242` | `stripe listen` muestra `[200]`; el contrato pasa a **ACTIVO** | Ventana de Stripe CLI, log `Contrato N ACTIVO hasta ...` |
| Webhook falso ×3 | 400 | Wazuh 100112 y 100113 |

> Las inyecciones (SQLi, XSS, path traversal) **solo se detectan en la URL** (`SecurityAuditFilter`). Escritas en un formulario de la app o la web **no** generan alerta (pendiente en KAN-43). En la demo se usan por URL o con Postman.
>
> Las reglas por frecuencia de Wazuh cuentan exactamente lo que dicen: por ejemplo, 100113 salta en el **3er** webhook falso en 5 min.

## Antes de dar por terminado (checklist de entrega)

- [ ] La persona levantó **todo** desde cero siguiendo `docs/DEMO_PRESENTACION.md` sin pedirte nada.
- [ ] Sabe renovar los tokens (`userToken` con Login en Postman; `adminToken` desde la web). **Duran 1 hora**: se renuevan justo antes de presentar.
- [ ] Sabe usar el plan B de la hoja (token vencido, emulador cerrado, Wazuh tardando, `whsec_` distinto, staging pausado).
- [ ] Staging activo en Supabase (no pausado) o, si no, la base de emergencia ya probada.
- [ ] `local-env.ps1`, `.env.local` y el `.env` de la app están completos en **su** máquina y fuera de Git.
- [ ] Ensayaron las 4 demos de la hoja con resultado correcto.

## Al terminar

1. Entrega la tabla de resultados (qué pasó y qué no, con el error exacto si algo falló).
2. Apaga lo pesado si el usuario ya no lo usa: emulador, `docker compose -f docker-compose-wazuh.yml down`, y la base local si se usó (sin `-v`, salvo que el usuario quiera borrar los datos).
3. Si el proyecto tiene worklog (`AGENT_CONTEXT/WORKLOG.md`), agrega una entrada con la fecha, qué se probó, los resultados y lo pendiente.
4. Si encontraste un problema nuevo, propón agregarlo a la sección 10 de `docs/LOCAL_DEMO.md`.
