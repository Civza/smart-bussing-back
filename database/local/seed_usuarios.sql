-- Usuarios de prueba para la base local de emergencia. Contraseñas BCrypt ($2a$, compatibles con Spring Security).
-- Credenciales SOLO locales; nunca usarlas en staging ni producción.
CREATE EXTENSION IF NOT EXISTS pgcrypto;
INSERT INTO public.usuario (id_usuario, email, nombre, password, rol) VALUES
  (nextval('public.usuario_sequence'), 'admin@local.test',   'Admin Local',   crypt('Admin1234!',   gen_salt('bf', 10)), 'ADMIN'),
  (nextval('public.usuario_sequence'), 'usuario@local.test', 'Usuario Local', crypt('Usuario1234!', gen_salt('bf', 10)), 'USER')
ON CONFLICT (email) DO NOTHING;
