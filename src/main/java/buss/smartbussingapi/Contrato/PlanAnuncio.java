package buss.smartbussingapi.Contrato;

// Durations are fixed in code; prices come from env (PlanPrecios).
public enum PlanAnuncio {
    MENSUAL(1),
    TRIMESTRAL(3),
    ANUAL(12);

    private final int meses;

    PlanAnuncio(int meses) {
        this.meses = meses;
    }

    public int meses() {
        return meses;
    }
}
