package lk.ousl.pulsehealth.azure;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonTest {

    @Test
    void writesFlatObjectWithEscaping() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("a", "x\"y");
        m.put("n", 3);
        m.put("b", true);
        m.put("z", null);
        assertEquals("{\"a\":\"x\\\"y\",\"n\":3,\"b\":true,\"z\":null}", Json.object(m));
    }

    @Test
    void gzipRoundTrip() throws IOException {
        byte[] gz = GzipNdjsonBlobWriter.gzip(List.of("{\"a\":1}", "{\"a\":2}"));
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            assertEquals("{\"a\":1}\n{\"a\":2}\n", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
