package buss.smartbussingapi.Reporte;

import com.fasterxml.jackson.annotation.JsonProperty;

// KAN-38: what the app needs to list a route's comments. Returning the entity would embed the whole
// route (coordinates and stops) in every comment; this carries only the comment and its author's name.
public record ComentarioRutaDTO(
        @JsonProperty("id_reporte_ruta") int idReporteRuta,
        String descripcion,
        int likeRoute,
        String autor) {

    static ComentarioRutaDTO de(ReporteRuta reporte) {
        String autor = reporte.getUsuario() == null ? null : reporte.getUsuario().getNombre();
        return new ComentarioRutaDTO(reporte.getIdReporteRuta(), reporte.getDescripcion(), reporte.getLikeRoute(), autor);
    }
}
