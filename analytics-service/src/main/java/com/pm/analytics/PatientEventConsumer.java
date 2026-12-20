package com.pm.analytics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.FixedBackOff;

@Component
class PatientEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(PatientEventConsumer.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    PatientEventConsumer(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @KafkaListener(topics = "${app.events.topic}")
    void consume(String payload) {
        Event event;
        try {
            event = json.readValue(payload, Event.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid patient event", ex);
        }
        int inserted = jdbc.update("""
                INSERT INTO processed_patient_event (event_id, patient_id, event_type, occurred_at)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, event.eventId(), event.patientId(), event.type().name(), event.occurredAt());
        log.atDebug().addKeyValue("eventId", event.eventId()).addKeyValue("inserted", inserted)
                .log("patient_event_consumed");
    }

    @Bean
    DefaultErrorHandler eventErrors(KafkaTemplate<String, String> kafka) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, error) -> new TopicPartition(record.topic() + ".DLT", -1));
        recoverer.setFailIfSendResultIsError(true);
        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 3));
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }

    enum Type { CREATED, UPDATED, DELETED }

    record Event(UUID eventId, UUID patientId, Type type, OffsetDateTime occurredAt) {
        Event {
            Objects.requireNonNull(eventId);
            Objects.requireNonNull(patientId);
            Objects.requireNonNull(type);
            Objects.requireNonNull(occurredAt);
        }
    }
}
