-- =============================================================================
-- SMART BUSSING: Datos de contacto y logo de Empresa para solicitudes de anuncio
-- Archivo: database/migrations/V2__add_empresa_contact_fields.sql
-- =============================================================================

-- Columnas opcionales: las empresas ya registradas no tienen estos datos.
ALTER TABLE public.empresa
    ADD COLUMN IF NOT EXISTS logo_url        VARCHAR(255),
    ADD COLUMN IF NOT EXISTS contacto_nombre VARCHAR(255),
    ADD COLUMN IF NOT EXISTS telefono        VARCHAR(255),
    ADD COLUMN IF NOT EXISTS sitio_web       VARCHAR(255);
