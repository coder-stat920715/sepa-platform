package com.sepaplatform.fraud.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Component;

/**
 * Sliding window in a Redis sorted set per debtor: member = paymentId, score = timestamp. Using the paymentId as the
 * member makes redelivered messages idempotent (ZADD of an existing member only refreshes its score). The commands are
 * not one atomic script, which is acceptable for a risk heuristic; use a Lua script if exact counts are required.
 */
@Component
public class RedisVelocityStore implements VelocityStore {

    private static final String PREFIX = "fraud:velocity:";

    private final StringRedisTemplate redis;

    public RedisVelocityStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public long recordAndCount(String debtorIban, UUID paymentId, Instant now, Duration window) {
        String key = PREFIX + debtorIban;
        long nowMillis = now.toEpochMilli();
        ZSetOperations<String, String> zset = redis.opsForZSet();
        zset.add(key, paymentId.toString(), nowMillis);
        zset.removeRangeByScore(key, 0, nowMillis - window.toMillis());
        redis.expire(key, window.plusSeconds(60));
        Long count = zset.zCard(key);
        return count == null ? 0 : count;
    }
}
