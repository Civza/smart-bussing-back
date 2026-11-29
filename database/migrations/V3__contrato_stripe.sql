-- =============================================================================
-- SMART BUSSING: Contratos de anuncio con pago unico en Stripe Checkout
-- Archivo: database/migrations/V3__contrato_stripe.sql
-- Precondicion verificada: public.contrato y public.lugar estan vacias (2026-11-27).
-- =============================================================================

BEGIN;

-- 1. Un contrato pertenece a un solo lugar; un lugar puede tener varios contratos (historial).
ALTER TABLE public.contrato
    ADD COLUMN IF NOT EXISTS contrato_lugar_id        INTEGER      NOT NULL,
    ADD COLUMN IF NOT EXISTS plan                     VARCHAR(20)  NOT NULL,
    ADD COLUMN IF NOT EXISTS estado                   VARCHAR(30)  NOT NULL,
    ADD COLUMN IF NOT EXISTS stripe_session_id        VARCHAR(255),
    ADD COLUMN IF NOT EXISTS stripe_payment_intent_id VARCHAR(255);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_contrato_lugar') THEN
        ALTER TABLE public.contrato
            ADD CONSTRAINT fk_contrato_lugar FOREIGN KEY (contrato_lugar_id) REFERENCES public.lugar(lugar_id);
    END IF;
    -- El webhook busca el contrato por sesion de Stripe: unico (y por tanto indexado).
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'contrato_stripe_session_id_key') THEN
        ALTER TABLE public.contrato
            ADD CONSTRAINT contrato_stripe_session_id_key UNIQUE (stripe_session_id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_contrato_lugar ON public.contrato (contrato_lugar_id);

-- 2. La relacion antigua lugar -> contrato deja de existir (incluye la FK duplicada).
ALTER TABLE public.lugar DROP CONSTRAINT IF EXISTS fk_lugar_contrato;
ALTER TABLE public.lugar DROP CONSTRAINT IF EXISTS fkrvi600giiy85kqbjo6n2sarjv;
ALTER TABLE public.lugar DROP COLUMN IF EXISTS lugar_contrato_id;

COMMIT;
