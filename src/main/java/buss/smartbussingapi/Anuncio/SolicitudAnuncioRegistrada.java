package buss.smartbussingapi.Anuncio;

import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Lugar.Lugar;

// Flat values instead of JPA entities: the listener runs after commit, outside the persistence context.
public record SolicitudAnuncioRegistrada(
        int lugarId,
        String empresaNombre,
        String empresaEmail,
        String contactoNombre,
        String empresaTelefono,
        String lugarNombre,
        String lugarTipo,
        String lugarDireccion) {

    // Must be called while the Lugar and its Empresa are still loaded (inside the transaction).
    public static SolicitudAnuncioRegistrada de(Lugar lugar) {
        Empresa empresa = lugar.getEmpresa();
        return new SolicitudAnuncioRegistrada(lugar.getLugarId(), empresa.getName(), empresa.getEmail(),
                empresa.getContactoNombre(), empresa.getTelefono(), lugar.getName(), lugar.getTipo(),
                lugar.getDireccion());
    }
}
