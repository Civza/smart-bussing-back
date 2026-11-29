package buss.smartbussingapi.Contrato;

// "Vigente" is not a state: an ad is live while ACTIVO and fecha_fin > now (computed on read).
public enum EstadoContrato {
    PENDIENTE_APROBACION,
    PENDIENTE_PAGO,
    ACTIVO,
    CANCELADO
}
