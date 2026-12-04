package lk.ousl.pulsehealth.alerts;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The ward's live alert board, kept in Redis.
 *
 * Why Redis and not a Java map: Container Apps may run several alert-service
 * replicas, and Service Bus gives each message to ONE of them (competing
 * consumers). Shared state in Redis means every replica, and every nurse's
 * browser connected to any replica, sees the same board.
 *
 *   board:alert:{id}  hash: the alert fields + state (OPEN / ACKED / ESCALATED)
 *   board:open        sorted set of unacknowledged alert ids, scored by detection time
 *   board:all         sorted set of recent alert ids (acknowledged too), max 500
 */
@Component
public class AlertBoard {

    public static final String OPEN = "OPEN";
    public static final String ACKED = "ACKED";
    public static final String ESCALATED = "ESCALATED";

    private static final Duration KEEP = Duration.ofHours(24);
    private final StringRedisTemplate redis;

    public AlertBoard(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** True the first time this alert id is seen (Service Bus delivers at least once). */
    public boolean firstDelivery(String id) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent("board:seen:" + id, "1", KEEP));
    }

    public Map<String, String> add(Map<String, String> alert) {
        Map<String, String> row = new LinkedHashMap<>(alert);
        row.values().removeIf(v -> v == null);
        row.put("state", OPEN);
        String id = row.get("id");
        long score = millis(row.get("detectedAt"));
        redis.opsForHash().putAll(key(id), row);
        redis.expire(key(id), KEEP);
        redis.opsForZSet().add("board:open", id, score);
        redis.opsForZSet().add("board:all", id, score);
        redis.opsForZSet().removeRange("board:all", 0, -501);
        return row;
    }

    /** Returns the updated alert, or an empty map if it doesn't exist. */
    public Map<String, String> acknowledge(String id, String by) {
        if (!Boolean.TRUE.equals(redis.hasKey(key(id)))) {
            return Map.of();
        }
        redis.opsForHash().put(key(id), "state", ACKED);
        redis.opsForHash().put(key(id), "ackBy", by);
        redis.opsForHash().put(key(id), "ackAt", Instant.now().toString());
        redis.opsForZSet().remove("board:open", id);
        return get(id);
    }

    /** Open alerts older than the cutoff that have not been escalated yet. */
    public List<String> dueForEscalation(long cutoffMillis) {
        Set<String> ids = redis.opsForZSet().rangeByScore("board:open", 0, cutoffMillis);
        List<String> due = new ArrayList<>();
        if (ids == null) {
            return due;
        }
        for (String id : ids) {
            Object state = redis.opsForHash().get(key(id), "state");
            if (OPEN.equals(state)
                    && Boolean.TRUE.equals(redis.opsForValue().setIfAbsent("board:escalated:" + id, "1", KEEP))) {
                due.add(id);
            }
        }
        return due;
    }

    public Map<String, String> markEscalated(String id) {
        redis.opsForHash().put(key(id), "state", ESCALATED);
        redis.opsForHash().put(key(id), "escalatedAt", Instant.now().toString());
        return get(id);
    }

    public List<Map<String, String>> list(boolean openOnly, String hospitalId, int max) {
        Set<String> ids = redis.opsForZSet().reverseRange(openOnly ? "board:open" : "board:all", 0, 499);
        List<Map<String, String>> out = new ArrayList<>();
        if (ids == null) {
            return out;
        }
        for (String id : ids) {
            Map<String, String> a = get(id);
            if (a.isEmpty() || (hospitalId != null && !hospitalId.equals(a.get("hospitalId")))) {
                continue;
            }
            out.add(a);
            if (out.size() >= max) {
                break;
            }
        }
        return out;
    }

    public Map<String, String> get(String id) {
        Map<Object, Object> raw = redis.opsForHash().entries(key(id));
        Map<String, String> m = new HashMap<>();
        raw.forEach((k, v) -> m.put(String.valueOf(k), String.valueOf(v)));
        return m;
    }

    private static String key(String id) {
        return "board:alert:" + id;
    }

    private static long millis(String iso) {
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (RuntimeException e) {
            return System.currentTimeMillis();
        }
    }
}
