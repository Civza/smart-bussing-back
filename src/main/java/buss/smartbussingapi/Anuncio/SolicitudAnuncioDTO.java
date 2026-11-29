package buss.smartbussingapi.Anuncio;

import buss.smartbussingapi.Contrato.PlanAnuncio;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record SolicitudAnuncioDTO(EmpresaData empresa, LugarData lugar, PlanAnuncio plan) {

    public record EmpresaData(
            String nombre,
            String email,
            @JsonProperty("contacto_nombre") String contactoNombre,
            String telefono,
            @JsonProperty("sitio_web") String sitioWeb,
            @JsonProperty("logo_url") String logoUrl) { }

    public record LugarData(
            String nombre,
            String tipo,
            String telefono,
            String descripcion,
            String direccion,
            @JsonProperty("url_fotos") List<String> urlFotos) {

        // Immutable copy so callers can't mutate the request after validation (SpotBugs EI_EXPOSE_REP).
        public LugarData {
            urlFotos = urlFotos == null ? null : List.copyOf(urlFotos);
        }
    }
}
