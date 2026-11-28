package buss.smartbussingapi.Anuncio;

import com.fasterxml.jackson.annotation.JsonProperty;

public record SolicitudAnuncioResponse(
        @JsonProperty("id_empresa") int idEmpresa,
        @JsonProperty("lugar_id") int lugarId) { }
