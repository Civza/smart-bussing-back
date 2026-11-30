-- Arranque de la base local de emergencia (lo ejecuta la imagen de Postgres la PRIMERA vez que crea el volumen).
-- Orden: stubs de Supabase -> schema -> migraciones V1..V3 -> rutas -> usuarios de prueba.
\set ON_ERROR_STOP on
\echo '== 1/5 stubs de Supabase'
\i /database/local/00_supabase_stubs.sql
\echo '== 2/5 schema (database/schema_backup.sql)'
\i /database/schema_backup.sql
-- pg_dump deja search_path vacío; las migraciones usan nombres sin esquema.
SET search_path = public;
\echo '== 3/5 migraciones'
\i /database/migrations/V1__add_rol_and_supabase_oauth_sync.sql
\i /database/migrations/V2__add_empresa_contact_fields.sql
\i /database/migrations/V2__oauth_users_without_password.sql
\i /database/migrations/V3__contrato_stripe.sql
\echo '== 4/5 rutas'
\i /database/local/seed_rutas.sql
SET search_path = public;
\echo '== 5/5 usuarios de prueba'
\i /database/local/seed_usuarios.sql
\echo '== base local lista'
