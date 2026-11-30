package com.sanket.midas.repository;

import com.sanket.midas.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository
        extends JpaRepository<OutboxEvent, Long> {

    @Query(value = """
            select * from outbox_event
            where published_at is null
              and (next_attempt_at is null or next_attempt_at <= :now)
            order by created_at, id
            limit 1 for update skip locked
            """, nativeQuery = true)
    Optional<OutboxEvent> lockNextReady(@Param("now") LocalDateTime now);

    long countByPublishedAtIsNull();
    long countByPublishedAtIsNullAndPublishAttemptsGreaterThan(Integer attempts);

    List<OutboxEvent>
    findByPublishedAtIsNullOrderByCreatedAtAsc();
}