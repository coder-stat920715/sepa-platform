package com.sepaplatform.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sepaplatform.payment.config.IdempotencyProperties;
import com.sepaplatform.payment.web.PaymentDtos.PaymentResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis-backed idempotency keys: SET NX with a short TTL claims the key atomically, and the final response is stored
 * for 24h so retries get the original answer.
 *
 * <p>Redis is an accelerator, not the source of truth: if Redis is unavailable we degrade to "acquired" and rely on
 * the UNIQUE(idempotency_key) constraint in PostgreSQL, so a duplicate can never create a second payment.
 */
@Component
public class IdempotencyStore {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyStore.class);
    private static final String PREFIX = "payment:idem:";

    record Entry(String state, String requestHash, PaymentResponse response) {
    }

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final IdempotencyProperties properties;

    public IdempotencyStore(StringRedisTemplate redis, ObjectMapper objectMapper, IdempotencyProperties properties) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public Reservation reserve(String key, String requestHash) {
        String redisKey = PREFIX + key;
        try {
            String claim = objectMapper.writeValueAsString(new Entry("IN_PROGRESS", requestHash, null));
            for (int attempt = 0; attempt < 3; attempt++) {
                if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(redisKey, claim, properties.inProgressTtl()))) {
                    return new Reservation.Acquired();
                }
                String existing = redis.opsForValue().get(redisKey);
                if (existing == null) {
                    continue; // expired between the two calls: try to claim again
                }
                Entry entry = objectMapper.readValue(existing, Entry.class);
                if (!entry.requestHash().equals(requestHash)) {
                    return new Reservation.Mismatch();
                }
                return "COMPLETED".equals(entry.state())
                        ? new Reservation.Replay(entry.response())
                        : new Reservation.InProgress();
            }
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Idempotency store unavailable, falling back to the database constraint: {}", e.toString());
        }
        return new Reservation.Acquired();
    }

    public void complete(String key, String requestHash, PaymentResponse response) {
        try {
            String json = objectMapper.writeValueAsString(new Entry("COMPLETED", requestHash, response));
            redis.opsForValue().set(PREFIX + key, json, properties.completedTtl());
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Could not store idempotent response: {}", e.toString());
        }
    }

    /** Frees the key after a failed attempt so the client can retry. */
    public void release(String key) {
        try {
            redis.delete(PREFIX + key);
        } catch (DataAccessException e) {
            log.warn("Could not release idempotency key: {}", e.toString());
        }
    }
}
