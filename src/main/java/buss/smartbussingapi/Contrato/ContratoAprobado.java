package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;

import java.time.Instant;

// Published when an admin approves a contract; the payment_requested email is sent after commit.
// "datos" carries the same company/place values every advertising template receives.
public record ContratoAprobado(
        int idContrato,
        SolicitudAnuncioRegistrada datos,
        PlanAnuncio plan,
        long montoCentavos,
        String checkoutUrl,
        Instant linkExpira) { }
