package buss.smartbussingapi.Reporte;

import buss.smartbussingapi.DTOs.ReporteRutaDTO;
import buss.smartbussingapi.Ruta.Ruta;
import buss.smartbussingapi.Ruta.RutaRepository;
import buss.smartbussingapi.Usuario.Usuario;
import buss.smartbussingapi.Usuario.UsuarioRepository;
import buss.smartbussingapi.commons.exceptions.NotFoundException;
import buss.smartbussingapi.commons.exceptions.ResourceBlockedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ReporteRutaService {

    private final ReporteRutaRepository reporteRutaRepository;
    private final RutaRepository rutaRepository;
    private final UsuarioRepository usuarioRepository;
    private final DlpValidationService dlpValidationService;

    @Autowired
    public ReporteRutaService(
            ReporteRutaRepository reporteRutaRepository,
            RutaRepository rutaRepository,
            UsuarioRepository usuarioRepository,
            DlpValidationService dlpValidationService
    ) {
        this.reporteRutaRepository = reporteRutaRepository;
        this.rutaRepository = rutaRepository;
        this.usuarioRepository = usuarioRepository;
        this.dlpValidationService = dlpValidationService;
    }

    public List<ReporteRuta> getReportesRuta() {
        return reporteRutaRepository.findAll();
    }

    public List<ReporteRuta> getReportesRutaByRouteName(String routeName) {
        List<ReporteRuta> reportes = reporteRutaRepository.getReporteRutasByRouteName(routeName);
        if (reportes.isEmpty()) {
            throw new NotFoundException("No reports found for route: " + routeName);
        }
        return reportes;
    }

    // KAN-38: unlike getReportesRutaByRouteName, a route without comments is a normal empty list;
    // only a route that doesn't exist is a 404.
    public List<ComentarioRutaDTO> getComentariosByRuta(int idRuta) {
        if (!rutaRepository.existsById(idRuta)) {
            throw new NotFoundException("Route with ID " + idRuta + " not found");
        }
        return reporteRutaRepository.findByRutaIdRutaOrderByIdReporteRutaDesc(idRuta).stream()
                .map(ComentarioRutaDTO::de)
                .toList();
    }

    public ReporteRuta getReporteRutaById(int idReporteRuta) {
        return reporteRutaRepository.findById(idReporteRuta)
                .orElseThrow(() -> new NotFoundException("Report with ID " + idReporteRuta + " not found"));
    }

    public ReporteRuta createNewReporteRuta(ReporteRutaDTO reporteRutaDTO, Integer idRuta, String email) {
        Ruta ruta = rutaRepository.findById(idRuta)
                .orElseThrow(() -> new NotFoundException("Route with ID " + idRuta + " not found"));

        if (!ruta.isActive()) {
            throw new ResourceBlockedException("No se pueden registrar reportes para la ruta con ID " + idRuta + " porque se encuentra temporalmente bloqueada");
        }

        // Inspección y prevención de lenguaje obsceno / fuga de datos con DataFog DLP
        dlpValidationService.validateComment(reporteRutaDTO.getDescripcion(), idRuta, email);

        Usuario user = usuarioRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException("User with email " + email + " not found"));

        ReporteRuta newReporteRuta = new ReporteRuta();
        newReporteRuta.setDescripcion(reporteRutaDTO.getDescripcion());
        newReporteRuta.setUrlPhotos(reporteRutaDTO.getUrlPhoto());
        newReporteRuta.setRuta(ruta);
        newReporteRuta.setUsuario(user);
        newReporteRuta.setLikeRoute(0);

        return reporteRutaRepository.save(newReporteRuta);
    }
}
