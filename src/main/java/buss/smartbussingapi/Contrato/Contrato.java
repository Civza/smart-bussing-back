package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.Lugar.Lugar;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@Accessors(fluent = false)
@Entity
@Table
public class Contrato {

    @Id
    @SequenceGenerator(name = "contrato_sequence", sequenceName = "contrato_sequence" , allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE,generator = "contrato_sequence")
    @Column(name = "id_contrato")
    @JsonProperty("id_contrato")
    private int idContrato;

    // UTC; set only when Stripe confirms payment. Null while the contract is pending.
    @Column(name = "fecha_inicio")
    @JsonProperty("fecha_inicio")
    private LocalDateTime fechaInicio;

    @Column(name = "fecha_fin")
    @JsonProperty("fecha_fin")
    private LocalDateTime fechaFin;

    // Centavos MXN, copied from the plan price at creation so later price changes don't rewrite history.
    private int monto;

    @Enumerated(EnumType.STRING)
    private PlanAnuncio plan;

    @Enumerated(EnumType.STRING)
    private EstadoContrato estado;

    @Column(name = "stripe_session_id")
    @JsonProperty("stripe_session_id")
    private String stripeSessionId;

    @Column(name = "stripe_payment_intent_id")
    @JsonProperty("stripe_payment_intent_id")
    private String stripePaymentIntentId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "contrato_lugar_id")
    @JsonIgnore
    private Lugar lugar;
}
