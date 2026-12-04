package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.model.VitalReading;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Redis implementation of the hot tier.
 *
 * Key design (all values are plain strings, so you can inspect them with redis-cli):
 *   dedupe:{deviceId}:{seq}        -> "1"         TTL 10 min   (drop duplicate deliveries)
 *   gate:{patientRef}:{severity}   -> "1"         TTL 2 min    (don't spam the same alert)
 *   vitals:latest:{patientRef}     -> hash        TTL 1 h      (dashboard "now" view)
 *   seen:devices                   -> sorted set  deviceId scored by last-seen millis
 *   device:patient                 -> hash        deviceId -> patientRef
 *   device:hospital                -> hash        deviceId -> hospitalId
 *   silent:flagged                 -> set         devices already reported silent
 *   alert:{id}                     -> hash        TTL 24 h
 *   alerts:recent                  -> list of alert ids, newest first, max 200
 */
@Component
public class RedisHotStateStore implements HotStateStore {

    private static final String SEEN = "seen:devices";
    private static final String DEVICE_PATIENT = "device:patient";
    private static final String DEVICE_HOSPITAL = "device:hospital";
    private static final String SILENT = "silent:flagged";
    private static final String RECENT = "alerts:recent";

    private final StringRedisTemplate redis;

    public RedisHotStateStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean firstTime(String key, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "1", ttl));
    }

    @Override
    public void saveLatest(VitalReading r, int news2Total, String severity) {
        String key = "vitals:latest:" + r.patientRef();
        Map<String, String> h = new HashMap<>();
        h.put("patientRef", r.patientRef());
        h.put("deviceId", r.deviceId());
        h.put("hospitalId", r.hospitalId());
        h.put("ts", r.ts());
        put(h, "hr", r.hr());
        put(h, "spo2", r.spo2());
        put(h, "rr", r.rr());
        put(h, "sysBp", r.sysBp());
        put(h, "tempC", r.tempC());
        put(h, "avpu", r.avpu());
        h.put("news2", Integer.toString(news2Total));
        h.put("severity", severity);
        redis.opsForHash().putAll(key, h);
        redis.expire(key, Duration.ofHours(1));
    }

    @Override
    public Map<String, String> latest(String patientRef) {
        Map<Object, Object> raw = redis.opsForHash().entries("vitals:latest:" + patientRef);
        Map<String, String> out = new HashMap<>();
        raw.forEach((k, v) -> out.put(String.valueOf(k), String.valueOf(v)));
        return out;
    }

    @Override
    public void markSeen(String deviceId, String patientRef, String hospitalId, long epochMillis) {
        redis.opsForZSet().add(SEEN, deviceId, epochMillis);
        redis.opsForHash().put(DEVICE_PATIENT, deviceId, patientRef);
        redis.opsForHash().put(DEVICE_HOSPITAL, deviceId, hospitalId);
    }

    @Override
    public Set<String> devicesSilentSince(long cutoffEpochMillis) {
        Set<String> s = redis.opsForZSet().rangeByScore(SEEN, 0, cutoffEpochMillis);
        return s == null ? Set.of() : s;
    }

    @Override
    public String patientOf(String deviceId) {
        Object v = redis.opsForHash().get(DEVICE_PATIENT, deviceId);
        return v == null ? null : v.toString();
    }

    @Override
    public String hospitalOf(String deviceId) {
        Object v = redis.opsForHash().get(DEVICE_HOSPITAL, deviceId);
        return v == null ? null : v.toString();
    }

    @Override
    public boolean flagSilent(String deviceId) {
        Long added = redis.opsForSet().add(SILENT, deviceId);
        return added != null && added > 0;
    }

    @Override
    public void clearSilent(String deviceId) {
        redis.opsForSet().remove(SILENT, deviceId);
    }

    @Override
    public void recordAlert(Alert a) {
        String key = "alert:" + a.id();
        Map<String, String> h = new HashMap<>();
        h.put("id", a.id());
        h.put("type", a.type().name());
        h.put("severity", a.severity().name());
        put(h, "patientRef", a.patientRef());
        put(h, "deviceId", a.deviceId());
        put(h, "hospitalId", a.hospitalId());
        h.put("news2", Integer.toString(a.news2Total()));
        put(h, "detail", a.detail());
        put(h, "readingTs", a.readingTs());
        h.put("detectedAt", a.detectedAt());
        h.put("latencyMs", Long.toString(a.latencyMs()));
        redis.opsForHash().putAll(key, h);
        redis.expire(key, Duration.ofHours(24));
        redis.opsForList().leftPush(RECENT, a.id());
        redis.opsForList().trim(RECENT, 0, 199);
    }

    @Override
    public List<Map<String, String>> recentAlerts(int max) {
        List<String> ids = redis.opsForList().range(RECENT, 0, max - 1L);
        List<Map<String, String>> out = new ArrayList<>();
        if (ids == null) {
            return out;
        }
        for (String id : ids) {
            Map<Object, Object> raw = redis.opsForHash().entries("alert:" + id);
            if (!raw.isEmpty()) {
                Map<String, String> m = new HashMap<>();
                raw.forEach((k, v) -> m.put(String.valueOf(k), String.valueOf(v)));
                out.add(m);
            }
        }
        return out;
    }

    private static void put(Map<String, String> h, String k, Object v) {
        if (v != null) {
            h.put(k, v.toString());
        }
    }
}
