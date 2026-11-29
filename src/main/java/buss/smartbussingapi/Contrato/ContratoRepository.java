package buss.smartbussingapi.Contrato;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

// State transitions are single conditional UPDATEs: Stripe may deliver the same event twice and
// concurrently, so "WHERE estado = <expected>" makes every transition happen at most once.
// They return the number of rows changed; 0 means the transition already happened (or never applied).
@Repository
public interface ContratoRepository extends JpaRepository<Contrato, Integer> {

    Optional<Contrato> findByStripeSessionId(String stripeSessionId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Contrato c SET c.estado = buss.smartbussingapi.Contrato.EstadoContrato.PENDIENTE_PAGO, "
            + "c.stripeSessionId = :sessionId "
            + "WHERE c.idContrato = :id AND c.estado = buss.smartbussingapi.Contrato.EstadoContrato.PENDIENTE_APROBACION")
    int marcarPendientePago(@Param("id") int id, @Param("sessionId") String sessionId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Contrato c SET c.estado = buss.smartbussingapi.Contrato.EstadoContrato.ACTIVO, "
            + "c.fechaInicio = :inicio, c.fechaFin = :fin, c.stripePaymentIntentId = :paymentIntent "
            + "WHERE c.stripeSessionId = :sessionId AND c.estado = buss.smartbussingapi.Contrato.EstadoContrato.PENDIENTE_PAGO")
    int activar(@Param("sessionId") String sessionId, @Param("inicio") LocalDateTime inicio,
                @Param("fin") LocalDateTime fin, @Param("paymentIntent") String paymentIntent);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Contrato c SET c.estado = buss.smartbussingapi.Contrato.EstadoContrato.CANCELADO "
            + "WHERE c.stripeSessionId = :sessionId AND c.estado = buss.smartbussingapi.Contrato.EstadoContrato.PENDIENTE_PAGO")
    int cancelarPorExpiracion(@Param("sessionId") String sessionId);
}
