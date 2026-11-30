package buss.smartbussingapi.DTOs;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ReporteRutaDTO {
    @NotBlank(message = "La descripcion es obligatoria")
    @Size(max = 255, message = "La descripcion no puede exceder 255 caracteres")
    private String descripcion;
    private String[] urlPhoto;
}
