package com.pm.patient_service.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PatientEvents {
    public enum Type { CREATED, UPDATED, DELETED }

    private final JdbcTemplate jdbc;

    public PatientEvents(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void enqueue(UUID patientId, Type type) {
        jdbc.update("""
                INSERT INTO patient_event_outbox (event_id, patient_id, event_type, occurred_at)
                VALUES (?, ?, ?, ?)
                """, UUID.randomUUID(), patientId, type.name(), OffsetDateTime.now(ZoneOffset.UTC));
    }

    record Event(UUID eventId, UUID patientId, Type type, OffsetDateTime occurredAt) {
        static Event read(ResultSet rs) throws SQLException {
            return new Event(rs.getObject("event_id", UUID.class), rs.getObject("patient_id", UUID.class),
                    Type.valueOf(rs.getString("event_type")), rs.getObject("occurred_at", OffsetDateTime.class));
        }
    }
}

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.events.publish", havingValue = "true", matchIfMissing = true)
class EventScheduling {}

@Component
@ConditionalOnProperty(name = "app.events.publish", havingValue = "true", matchIfMissing = true)
class PatientEventPublisher {
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;

    PatientEventPublisher(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka, ObjectMapper json,
                          @Value("${app.events.topic}") String topic) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${app.events.poll-ms:500}")
    @Transactional
    public void publish() {
        // Serialize dispatchers so lifecycle events for a patient cannot overtake an in-flight send.
        jdbc.execute("SELECT pg_advisory_xact_lock(401057)");
        jdbc.query("SELECT * FROM patient_event_outbox ORDER BY sequence_id LIMIT 25",
                (rs, row) -> PatientEvents.Event.read(rs)).forEach(this::send);
    }

    private void send(PatientEvents.Event event) {
        try {
            kafka.send(topic, event.patientId().toString(), json.writeValueAsString(event))
                    .get(6, TimeUnit.SECONDS);
            jdbc.update("DELETE FROM patient_event_outbox WHERE event_id = ?", event.eventId());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Patient event publishing interrupted", ex);
        } catch (ExecutionException | TimeoutException | JsonProcessingException ex) {
            throw new IllegalStateException("Patient event publishing failed for " + event.eventId(), ex);
        }
    }
}
