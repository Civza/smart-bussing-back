-- Base para la suite de tests del backend (perfil "test": localhost:5433/smartbuss_test, como en CI).
-- Igual que init.sql pero SIN seeds: los tests crean sus propios datos.
\set ON_ERROR_STOP on
\i /database/local/00_supabase_stubs.sql
\i /database/schema_backup.sql
SET search_path = public;
\i /database/migrations/V1__add_rol_and_supabase_oauth_sync.sql
\i /database/migrations/V2__add_empresa_contact_fields.sql
\i /database/migrations/V2__oauth_users_without_password.sql
\i /database/migrations/V3__contrato_stripe.sql
\echo '== base de tests lista'
