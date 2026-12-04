package lk.ousl.pulsehealth.alerts;

import lk.ousl.pulsehealth.azure.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Pushes board changes to every open browser, live.
 *
 *   change on any replica -> Redis channel "board:events" -> every replica -> its browsers (SSE)
 *
 * Server-Sent Events: a plain HTTP response that stays open; the server writes a
 * line whenever something happens. Simpler than WebSockets, works through proxies,
 * and the browser's EventSource reconnects on its own.
 */
@Component
public class SseHub {

    private static final Logger log = LoggerFactory.getLogger(SseHub.class);
    private static final String CHANNEL = "board:events";

    private final List<SseEmitter> clients = new CopyOnWriteArrayList<>();
    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer container;

    public SseHub(StringRedisTemplate redis, RedisConnectionFactory factory) {
        this.redis = redis;
        this.container = new RedisMessageListenerContainer();
        container.setConnectionFactory(factory);
        MessageListener listener = (message, pattern) ->
                broadcastLocal(new String(message.getBody(), StandardCharsets.UTF_8));
        container.addMessageListener(listener, new ChannelTopic(CHANNEL));
        container.afterPropertiesSet();
        container.start();
    }

    public SseEmitter register() {
        SseEmitter emitter = new SseEmitter(0L); // no server-side timeout
        clients.add(emitter);
        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onTimeout(() -> clients.remove(emitter));
        emitter.onError(e -> clients.remove(emitter));
        return emitter;
    }

    /** Announce a change to all replicas (including this one). */
    public void publish(String event, Map<String, String> alert) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("event", event);
        m.putAll(alert);
        redis.convertAndSend(CHANNEL, Json.object(m));
    }

    private void broadcastLocal(String json) {
        for (SseEmitter e : clients) {
            try {
                e.send(SseEmitter.event().name("alert").data(json));
            } catch (IOException | IllegalStateException ex) {
                clients.remove(e);
            }
        }
        log.debug("Pushed event to {} browser(s)", clients.size());
    }

    @jakarta.annotation.PreDestroy
    public void shutdown() {
        container.stop();
    }
}
