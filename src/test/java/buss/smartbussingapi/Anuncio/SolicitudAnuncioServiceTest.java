package buss.smartbussingapi.Anuncio;

import buss.smartbussingapi.Contrato.Contrato;
import buss.smartbussingapi.Contrato.ContratoService;
import buss.smartbussingapi.Contrato.PlanAnuncio;
import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Empresa.EmpresaRepository;
import buss.smartbussingapi.Lugar.Lugar;
import buss.smartbussingapi.Lugar.LugarRepository;
import buss.smartbussingapi.commons.exceptions.InvalidDataException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SolicitudAnuncioServiceTest {

    @Mock
    private EmpresaRepository empresaRepository;

    @Mock
    private LugarRepository lugarRepository;

    @Mock
    private ContratoService contratoService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private SolicitudAnuncioService service;

    private static SolicitudAnuncioDTO solicitud(String email, String nombreLugar, String tipo, String logoUrl) {
        return new SolicitudAnuncioDTO(
                new SolicitudAnuncioDTO.EmpresaData("Tacos SA", email, "Ana Lopez", "6461234567",
                        "https://tacos.mx", logoUrl),
                new SolicitudAnuncioDTO.LugarData(nombreLugar, tipo, "6467654321", "Tacos de pescado",
                        "Av. Ruiz 123", List.of("https://img/1.jpg")),
                PlanAnuncio.TRIMESTRAL);
    }

    private void saveReturnsArgument() {
        when(empresaRepository.save(any(Empresa.class))).thenAnswer(inv -> inv.getArgument(0));
        when(lugarRepository.save(any(Lugar.class))).thenAnswer(inv -> inv.getArgument(0));
        Contrato contrato = new Contrato();
        contrato.setIdContrato(3);
        when(contratoService.crearPendiente(any(Lugar.class), eq(PlanAnuncio.TRIMESTRAL))).thenReturn(contrato);
    }

    @Test
    void registrarSolicitud_NewEmpresa_CreatesEmpresaAndLugar() {
        when(empresaRepository.findByEmail("tacos@mail.com")).thenReturn(Optional.empty());
        saveReturnsArgument();

        service.registrarSolicitud(solicitud("tacos@mail.com", "Tacos Ruiz", "Restaurante", "https://logo.png"));

        ArgumentCaptor<Empresa> empresaCaptor = ArgumentCaptor.forClass(Empresa.class);
        verify(empresaRepository).save(empresaCaptor.capture());
        Empresa empresa = empresaCaptor.getValue();
        assertEquals("tacos@mail.com", empresa.getEmail());
        assertEquals("Ana Lopez", empresa.getContactoNombre());
        assertEquals("https://logo.png", empresa.getLogoUrl());
        assertEquals("Mexico", empresa.getPais());

        ArgumentCaptor<Lugar> lugarCaptor = ArgumentCaptor.forClass(Lugar.class);
        verify(lugarRepository).save(lugarCaptor.capture());
        Lugar lugar = lugarCaptor.getValue();
        assertEquals("Restaurante", lugar.getTipo());
        assertEquals(List.of("https://img/1.jpg"), lugar.getUrlFiles());
        assertSame(empresa, lugar.getEmpresa());
    }

    @Test
    void registrarSolicitud_ExistingEmpresa_UpdatesAndReusesIt() {
        Empresa existente = new Empresa();
        existente.setIdEmpresa(7);
        existente.setEmail("tacos@mail.com");
        existente.setLogoUrl("https://viejo.png");
        when(empresaRepository.findByEmail("tacos@mail.com")).thenReturn(Optional.of(existente));
        saveReturnsArgument();

        SolicitudAnuncioResponse response =
                service.registrarSolicitud(solicitud("tacos@mail.com", "Tacos Ruiz", "Restaurante", "https://nuevo.png"));

        verify(empresaRepository).save(existente);
        assertEquals("https://nuevo.png", existente.getLogoUrl());
        assertEquals(7, response.idEmpresa());
    }

    @Test
    void registrarSolicitud_NullOptionalField_KeepsExistingValue() {
        Empresa existente = new Empresa();
        existente.setEmail("tacos@mail.com");
        existente.setLogoUrl("https://viejo.png");
        when(empresaRepository.findByEmail("tacos@mail.com")).thenReturn(Optional.of(existente));
        saveReturnsArgument();

        service.registrarSolicitud(solicitud("tacos@mail.com", "Tacos Ruiz", "Restaurante", null));

        assertEquals("https://viejo.png", existente.getLogoUrl());
    }

    @Test
    void registrarSolicitud_BlankTipo_DefaultsToIndefinido() {
        when(empresaRepository.findByEmail(any())).thenReturn(Optional.empty());
        saveReturnsArgument();

        service.registrarSolicitud(solicitud("tacos@mail.com", "Tacos Ruiz", " ", null));

        ArgumentCaptor<Lugar> lugarCaptor = ArgumentCaptor.forClass(Lugar.class);
        verify(lugarRepository).save(lugarCaptor.capture());
        assertEquals("Indefinido", lugarCaptor.getValue().getTipo());
    }

    @Test
    void registrarSolicitud_MissingEmail_ThrowsInvalidData() {
        assertThrows(InvalidDataException.class,
                () -> service.registrarSolicitud(solicitud(" ", "Tacos Ruiz", "Restaurante", null)));
        verifyNoInteractions(empresaRepository, lugarRepository, contratoService, eventPublisher);
    }

    @Test
    void registrarSolicitud_MissingLugarNombre_ThrowsInvalidData() {
        assertThrows(InvalidDataException.class,
                () -> service.registrarSolicitud(solicitud("tacos@mail.com", null, "Restaurante", null)));
        verifyNoInteractions(empresaRepository, lugarRepository, contratoService, eventPublisher);
    }

    @Test
    void registrarSolicitud_Valid_PublishesEventWithStoredValues() {
        when(empresaRepository.findByEmail("tacos@mail.com")).thenReturn(Optional.empty());
        saveReturnsArgument();

        service.registrarSolicitud(solicitud("tacos@mail.com", "Tacos Ruiz", "Restaurante", null));

        ArgumentCaptor<SolicitudAnuncioRegistrada> captor = ArgumentCaptor.forClass(SolicitudAnuncioRegistrada.class);
        verify(eventPublisher, times(1)).publishEvent(captor.capture());
        SolicitudAnuncioRegistrada evento = captor.getValue();
        assertEquals("tacos@mail.com", evento.empresaEmail());
        assertEquals("Tacos SA", evento.empresaNombre());
        assertEquals("Ana Lopez", evento.contactoNombre());
        assertEquals("Tacos Ruiz", evento.lugarNombre());
        assertEquals("Restaurante", evento.lugarTipo());
    }

    @Test
    void registrarSolicitud_CreatesPendingContractForStoredLugar() {
        when(empresaRepository.findByEmail(any())).thenReturn(Optional.empty());
        saveReturnsArgument();

        SolicitudAnuncioResponse response =
                service.registrarSolicitud(solicitud("tacos@mail.com", "Tacos Ruiz", "Restaurante", null));

        ArgumentCaptor<Lugar> lugarCaptor = ArgumentCaptor.forClass(Lugar.class);
        verify(contratoService).crearPendiente(lugarCaptor.capture(), eq(PlanAnuncio.TRIMESTRAL));
        assertEquals("Tacos Ruiz", lugarCaptor.getValue().getName());
        assertEquals(3, response.idContrato());
    }

    @Test
    void registrarSolicitud_MissingPlan_ThrowsInvalidData() {
        SolicitudAnuncioDTO base = solicitud("tacos@mail.com", "Tacos Ruiz", "Restaurante", null);
        SolicitudAnuncioDTO sinPlan = new SolicitudAnuncioDTO(base.empresa(), base.lugar(), null);

        assertThrows(InvalidDataException.class, () -> service.registrarSolicitud(sinPlan));
        verifyNoInteractions(empresaRepository, lugarRepository, contratoService, eventPublisher);
    }

    @Test
    void registrarSolicitud_MissingLugarBlock_ThrowsInvalidData() {
        SolicitudAnuncioDTO sinLugar = new SolicitudAnuncioDTO(
                new SolicitudAnuncioDTO.EmpresaData("Tacos SA", "tacos@mail.com", null, null, null, null), null,
                PlanAnuncio.MENSUAL);
        assertThrows(InvalidDataException.class, () -> service.registrarSolicitud(sinLugar));
    }
}
