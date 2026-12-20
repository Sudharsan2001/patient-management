package com.pm.patient_service.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pm.patient_service.dto.PatientResponseDTO;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class PatientCache {
    private static final Logger log = LoggerFactory.getLogger(PatientCache.class);
    // Set only if the value observed before the DB read still matches.
    private static final RedisScript<Long> STORE = RedisScript.of("""
            local current = redis.call('GET', KEYS[1])
            if (not current and ARGV[1] == '') or current == ARGV[1] then
                redis.call('PSETEX', KEYS[1], ARGV[3], ARGV[2])
                return 1
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Duration ttl;
    private final boolean enabled;
    private final Counter hits;
    private final Counter misses;
    private final Counter bypasses;

    public PatientCache(StringRedisTemplate redis, ObjectMapper json, MeterRegistry metrics,
                        @Value("${app.cache.ttl:PT2M}") Duration ttl,
                        @Value("${app.cache.enabled:true}") boolean enabled) {
        if (ttl.toMillis() < 1) {
            throw new IllegalArgumentException("Patient cache TTL must be positive");
        }
        this.redis = redis;
        this.json = json;
        this.ttl = ttl;
        this.enabled = enabled;
        this.hits = metrics.counter("patient.cache.requests", "result", "hit");
        this.misses = metrics.counter("patient.cache.requests", "result", "miss");
        this.bypasses = metrics.counter("patient.cache.requests", "result", "bypass");
    }

    public PatientResponseDTO get(UUID id, Supplier<PatientResponseDTO> load) {
        if (!enabled) {
            bypasses.increment();
            return load.get();
        }
        String key = key(id);
        String observed;
        try {
            observed = redis.opsForValue().get(key);
            if (observed != null && !observed.startsWith("!")) {
                PatientResponseDTO result = json.readValue(observed, PatientResponseDTO.class);
                hits.increment();
                return result;
            }
        } catch (DataAccessException | JsonProcessingException ex) {
            bypasses.increment();
            log.atDebug().addKeyValue("error", ex.getClass().getSimpleName()).log("patient_cache_read_failed");
            return load.get();
        }
        misses.increment();
        PatientResponseDTO result = load.get();
        try {
            redis.execute(STORE, List.of(key), observed == null ? "" : observed,
                    json.writeValueAsString(result), Long.toString(ttl.toMillis()));
        } catch (DataAccessException | JsonProcessingException ex) {
            log.atDebug().addKeyValue("error", ex.getClass().getSimpleName()).log("patient_cache_write_failed");
        }
        return result;
    }

    @TransactionalEventListener
    public void invalidate(Changed change) {
        try {
            // A fresh marker fences in-flight readers even when no cached value exists.
            redis.opsForValue().set(key(change.id()), "!" + UUID.randomUUID(), ttl);
        } catch (DataAccessException ex) {
            log.atWarn().addKeyValue("error", ex.getClass().getSimpleName()).log("patient_cache_invalidation_failed");
        }
    }

    public record Changed(UUID id) {}

    private static String key(UUID id) {
        return "patient:v1:" + id;
    }
}
