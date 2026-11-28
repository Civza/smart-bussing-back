package buss.smartbussingapi.Anuncio;

// Flat values instead of JPA entities: the listener runs after commit, outside the persistence context.
public record SolicitudAnuncioRegistrada(
        int lugarId,
        String empresaNombre,
        String empresaEmail,
        String contactoNombre,
        String empresaTelefono,
        String lugarNombre,
        String lugarTipo,
        String lugarDireccion) { }
