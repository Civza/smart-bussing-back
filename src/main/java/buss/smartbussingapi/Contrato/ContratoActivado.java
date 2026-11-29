package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;

import java.time.Instant;

// Published by the webhook only when a contract actually moves to ACTIVO (not on duplicate events);
// the application_approved email is sent after commit.
public record ContratoActivado(
        int idContrato,
        SolicitudAnuncioRegistrada datos,
        PlanAnuncio plan,
        Instant fechaInicio,
        Instant fechaFin) { }
