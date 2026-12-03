package cl.buk.notifications.domain.delivery;

import cl.buk.notifications.domain.channel.Channel;

import java.time.Instant;
import java.util.UUID;

/**
 * Fila de la bitácora lista para mostrar. No carga el payload: la auditoría
 * pregunta a quién se notificó, por qué canal y con qué resultado.
 */
public record DeliveryView(
        UUID id,
        UUID companyId,
        String notificationCode,
        UUID recipientId,
        String recipientEmail,
        Channel channel,
        DeliveryStatus status,
        String suppressionReason,
        Instant requestedAt,
        Instant sentAt,
        String lastError) {
}
