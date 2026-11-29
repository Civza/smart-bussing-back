package buss.smartbussingapi.Anuncio;

import buss.smartbussingapi.Contrato.Contrato;
import buss.smartbussingapi.Contrato.ContratoService;
import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Empresa.EmpresaRepository;
import buss.smartbussingapi.Lugar.Lugar;
import buss.smartbussingapi.Lugar.LugarRepository;
import buss.smartbussingapi.commons.exceptions.InvalidDataException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SolicitudAnuncioService {

    private static final String TIPO_POR_DEFECTO = "Indefinido";

    private final EmpresaRepository empresaRepository;
    private final LugarRepository lugarRepository;
    private final ContratoService contratoService;
    private final ApplicationEventPublisher eventPublisher;

    public SolicitudAnuncioService(EmpresaRepository empresaRepository, LugarRepository lugarRepository,
                                   ContratoService contratoService, ApplicationEventPublisher eventPublisher) {
        this.empresaRepository = empresaRepository;
        this.lugarRepository = lugarRepository;
        this.contratoService = contratoService;
        this.eventPublisher = eventPublisher;
    }

    // Transactional so a failing Lugar or Contrato insert does not leave orphan rows behind.
    @Transactional
    public SolicitudAnuncioResponse registrarSolicitud(SolicitudAnuncioDTO solicitud) {
        validar(solicitud);
        Empresa empresa = guardarEmpresa(solicitud.empresa());
        Lugar lugar = guardarLugar(solicitud.lugar(), empresa);
        Contrato contrato = contratoService.crearPendiente(lugar, solicitud.plan());
        // Delivered by AnuncioEmailService only after this transaction commits.
        eventPublisher.publishEvent(new SolicitudAnuncioRegistrada(
                lugar.getLugarId(), empresa.getName(), empresa.getEmail(), empresa.getContactoNombre(),
                empresa.getTelefono(), lugar.getName(), lugar.getTipo(), lugar.getDireccion()));
        return new SolicitudAnuncioResponse(empresa.getIdEmpresa(), lugar.getLugarId(), contrato.getIdContrato());
    }

    private void validar(SolicitudAnuncioDTO solicitud) {
        if (solicitud == null || solicitud.empresa() == null || solicitud.lugar() == null) {
            throw new InvalidDataException("La solicitud debe incluir los datos de la empresa y del lugar");
        }
        if (solicitud.plan() == null) {
            throw new InvalidDataException("El plan es obligatorio (MENSUAL, TRIMESTRAL o ANUAL)");
        }
        requerido(solicitud.empresa().email(), "El correo de la empresa es obligatorio");
        requerido(solicitud.empresa().nombre(), "El nombre de la empresa es obligatorio");
        requerido(solicitud.lugar().nombre(), "El nombre del lugar es obligatorio");
        requerido(solicitud.lugar().telefono(), "El telefono del lugar es obligatorio");
        requerido(solicitud.lugar().descripcion(), "La descripcion del lugar es obligatoria");
    }

    private static void requerido(String valor, String mensaje) {
        if (valor == null || valor.isBlank()) {
            throw new InvalidDataException(mensaje);
        }
    }

    // Email identifies the company: a returning advertiser updates its contact data instead of duplicating it.
    private Empresa guardarEmpresa(SolicitudAnuncioDTO.EmpresaData datos) {
        Empresa empresa = empresaRepository.findByEmail(datos.email()).orElseGet(() -> {
            Empresa nueva = new Empresa();
            nueva.setEmail(datos.email());
            nueva.setPais("Mexico");
            nueva.setMetodoPago("Efectivo");
            return nueva;
        });

        empresa.setName(datos.nombre());
        if (datos.contactoNombre() != null) {
            empresa.setContactoNombre(datos.contactoNombre());
        }
        if (datos.telefono() != null) {
            empresa.setTelefono(datos.telefono());
        }
        if (datos.sitioWeb() != null) {
            empresa.setSitioWeb(datos.sitioWeb());
        }
        if (datos.logoUrl() != null) {
            empresa.setLogoUrl(datos.logoUrl());
        }
        return empresaRepository.save(empresa);
    }

    private Lugar guardarLugar(SolicitudAnuncioDTO.LugarData datos, Empresa empresa) {
        Lugar lugar = new Lugar();
        lugar.setName(datos.nombre());
        lugar.setTipo(datos.tipo() == null || datos.tipo().isBlank() ? TIPO_POR_DEFECTO : datos.tipo());
        lugar.setTelefono(datos.telefono());
        lugar.setDescripcion(datos.descripcion());
        lugar.setDireccion(datos.direccion());
        lugar.setUrlFiles(datos.urlFotos());
        lugar.setEmpresa(empresa);
        return lugarRepository.save(lugar);
    }
}
