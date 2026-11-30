package buss.smartbussingapi.Reporte;

import buss.smartbussingapi.Ruta.Ruta;
import buss.smartbussingapi.Ruta.RutaRepository;
import buss.smartbussingapi.Usuario.Usuario;
import buss.smartbussingapi.Usuario.UsuarioRepository;
import buss.smartbussingapi.security.JwtTokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class ReporteRutaControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReporteRutaRepository reporteRutaRepository;

    @Autowired
    private RutaRepository rutaRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtTokenService jwtTokenService;

    @BeforeEach
    public void limpiarBD() {
        reporteRutaRepository.deleteAll();
        rutaRepository.deleteAll();
        usuarioRepository.deleteAll();
    }

    @Test
    void shouldCreateNewReporteRutaAndReturn201() throws Exception {
        // Setup Ruta and Usuario
        String jsonRuta = """
                {
                    "nombre_ruta": "Ruta 1",
                    "nombre_corto_ruta": "R1"
                }
                """;
        Ruta ruta = objectMapper.readValue(jsonRuta, Ruta.class);
        ruta = rutaRepository.save(ruta);

        String jsonUsuario = """
                {
                    "email": "test@test.com",
                    "nombre": "User Test"
                }
                """;
        Usuario usuario = objectMapper.readValue(jsonUsuario, Usuario.class);
        usuario = usuarioRepository.save(usuario);

        String jsonBody = """
                {
                    "descripcion": "Reporte de prueba",
                    "likeRoute": 5,
                    "urlPhotos": []
                }
                """;

        mockMvc.perform(post("/api/v1/reporteRuta/" + ruta.getIdRuta())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenService.issueToken(usuario))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.response.descripcion").value("Reporte de prueba"));
    }

    @Test
    void shouldGetAllReportesRuta() throws Exception {
        String jsonReporte = """
                {
                    "descripcion": "Reporte de prueba",
                    "likeRoute": 5
                }
                """;
        ReporteRuta reporteRuta = objectMapper.readValue(jsonReporte, ReporteRuta.class);
        reporteRutaRepository.save(reporteRuta);

        mockMvc.perform(get("/api/v1/reporteRuta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info").value("All route reports retrieved"))
                .andExpect(jsonPath("$.response[0].descripcion").value("Reporte de prueba"));
    }

    @Test
    void shouldGetReporteRutaById() throws Exception {
        String jsonReporte = """
                {
                    "descripcion": "Reporte de prueba",
                    "likeRoute": 5
                }
                """;
        ReporteRuta reporteRuta = objectMapper.readValue(jsonReporte, ReporteRuta.class);
        reporteRuta = reporteRutaRepository.save(reporteRuta);

        mockMvc.perform(get("/api/v1/reporteRuta/" + reporteRuta.getIdReporteRuta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info").value("Route report retrieved"))
                .andExpect(jsonPath("$.response.descripcion").value("Reporte de prueba"));
    }

    @Test
    void shouldGetReporteRutaByRouteName() throws Exception {
        // Setup Ruta
        String jsonRuta = """
                {
                    "nombre_ruta": "RutaTest"
                }
                """;
        Ruta ruta = objectMapper.readValue(jsonRuta, Ruta.class);
        ruta = rutaRepository.save(ruta);

        String jsonReporte = """
                {
                    "descripcion": "Reporte de prueba",
                    "likeRoute": 5
                }
                """;
        ReporteRuta reporteRuta = objectMapper.readValue(jsonReporte, ReporteRuta.class);
        reporteRuta.setRuta(ruta);
        reporteRutaRepository.save(reporteRuta);

        mockMvc.perform(get("/api/v1/reporteRuta/byRuta").param("routeName", "RutaTest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info").value("Route reports retrieved"))
                .andExpect(jsonPath("$.response[0].descripcion").value("Reporte de prueba"));
    }

    @Test
    void shouldReturn404WhenReporteNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/reporteRuta/999"))
                .andExpect(status().is4xxClientError());
    }

    // KAN-38: public list of one route's comments, newest first, light payload.
    @Test
    void shouldGetComentariosByRutaIdAnonymouslyNewestFirst() throws Exception {
        Ruta ruta = rutaRepository.save(objectMapper.readValue("""
                { "nombre_ruta": "Ruta Comentarios" }
                """, Ruta.class));
        Usuario usuario = usuarioRepository.save(objectMapper.readValue("""
                { "email": "autor@test.com", "nombre": "Autor Test" }
                """, Usuario.class));
        guardarComentario(ruta, usuario, "Primero");
        guardarComentario(ruta, usuario, "Segundo");

        String body = mockMvc.perform(get("/api/v1/reporteRuta/ruta/" + ruta.getIdRuta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response.length()").value(2))
                .andExpect(jsonPath("$.response[0].descripcion").value("Segundo"))
                .andExpect(jsonPath("$.response[1].descripcion").value("Primero"))
                .andExpect(jsonPath("$.response[0].autor").value("Autor Test"))
                .andExpect(jsonPath("$.response[0].id_reporte_ruta").exists())
                .andReturn().getResponse().getContentAsString();

        // No PII and no route geometry repeated in every comment.
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("autor@test.com"));
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("password"));
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("coordenadas"));
    }

    @Test
    void shouldReturnEmptyListWhenRouteHasNoComentarios() throws Exception {
        Ruta ruta = rutaRepository.save(objectMapper.readValue("""
                { "nombre_ruta": "Ruta Sin Comentarios" }
                """, Ruta.class));

        mockMvc.perform(get("/api/v1/reporteRuta/ruta/" + ruta.getIdRuta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").isArray())
                .andExpect(jsonPath("$.response.length()").value(0));
    }

    @Test
    void shouldReturn404ForComentariosOfMissingRoute() throws Exception {
        mockMvc.perform(get("/api/v1/reporteRuta/ruta/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturn400WhenCreateReporteWithBlankDescripcion() throws Exception {
        Ruta ruta = rutaRepository.save(objectMapper.readValue("""
                { "nombre_ruta": "Ruta Validacion" }
                """, Ruta.class));
        Usuario usuario = usuarioRepository.save(objectMapper.readValue("""
                { "email": "val@test.com", "nombre": "Val User" }
                """, Usuario.class));

        mockMvc.perform(post("/api/v1/reporteRuta/" + ruta.getIdRuta())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenService.issueToken(usuario))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "descripcion": "   " }
                                """))
                .andExpect(status().isBadRequest());
        org.junit.jupiter.api.Assertions.assertEquals(0, reporteRutaRepository.count());
    }

    @Test
    void shouldReturn400WhenCreateReporteExceeds255Chars() throws Exception {
        Ruta ruta = rutaRepository.save(objectMapper.readValue("""
                { "nombre_ruta": "Ruta Largo" }
                """, Ruta.class));
        Usuario usuario = usuarioRepository.save(objectMapper.readValue("""
                { "email": "long@test.com", "nombre": "Long User" }
                """, Usuario.class));

        String overLimit = "a".repeat(256);
        mockMvc.perform(post("/api/v1/reporteRuta/" + ruta.getIdRuta())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenService.issueToken(usuario))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"descripcion\":\"" + overLimit + "\"}"))
                .andExpect(status().isBadRequest());
        org.junit.jupiter.api.Assertions.assertEquals(0, reporteRutaRepository.count());
    }

    private void guardarComentario(Ruta ruta, Usuario usuario, String descripcion) {
        ReporteRuta reporte = new ReporteRuta();
        reporte.setDescripcion(descripcion);
        reporte.setRuta(ruta);
        reporte.setUsuario(usuario);
        reporteRutaRepository.save(reporte);
    }
}
