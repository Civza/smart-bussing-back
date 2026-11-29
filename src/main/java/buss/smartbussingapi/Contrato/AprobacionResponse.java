package buss.smartbussingapi.Contrato;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

// checkout_url is returned to the admin too, so it can be forwarded by hand if the email fails.
public record AprobacionResponse(
        @JsonProperty("id_contrato") int idContrato,
        @JsonProperty("checkout_url") String checkoutUrl,
        @JsonProperty("link_expira") Instant linkExpira) { }
