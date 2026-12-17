package com.payments.api.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Toma un lote de eventos pendientes y los bloquea. SKIP LOCKED permite correr varias instancias
     * del servicio sin que dos relays publiquen el mismo evento a la vez.
     */
    @Query(value = """
            SELECT * FROM outbox_events
            WHERE published_at IS NULL AND attempts < :maxAttempts
            ORDER BY created_at
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockPendingBatch(@Param("batchSize") int batchSize, @Param("maxAttempts") int maxAttempts);

    long countByPublishedAtIsNull();
}
