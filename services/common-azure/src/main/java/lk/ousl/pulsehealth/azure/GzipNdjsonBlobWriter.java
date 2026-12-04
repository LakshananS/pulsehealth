package lk.ousl.pulsehealth.azure;

import com.azure.core.util.BinaryData;
import com.azure.storage.blob.BlobContainerClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

/**
 * Buffers lines in memory and writes each batch as a NEW gzip block blob:
 *
 *   {key}/part-{epochMillis}-{random}.ndjson.gz     e.g. h03/2026/12/04/08/part-1764836100000-a1b2c3d4.ndjson.gz
 *
 * Why new block blobs instead of appending to one file:
 *  - Lifecycle rules can move BLOCK blobs to Cool, Cold and Archive; append blobs can't be tiered.
 *  - Each part is written once and never changed: a natural fit for WORM immutability.
 *  - gzip shrinks NDJSON telemetry several times over, which cuts storage cost.
 */
public class GzipNdjsonBlobWriter {

    private static final Logger log = LoggerFactory.getLogger(GzipNdjsonBlobWriter.class);

    private final BlobContainerClient container;
    private Map<String, List<String>> buffer = new HashMap<>();

    public GzipNdjsonBlobWriter(BlobContainerClient container) {
        this.container = container;
    }

    public synchronized void add(String key, String line) {
        buffer.computeIfAbsent(key, k -> new ArrayList<>()).add(line);
    }

    public synchronized int pending() {
        return buffer.values().stream().mapToInt(List::size).sum();
    }

    /**
     * Uploads everything buffered so far. Returns the number of lines written.
     * If an upload fails, the lines are put back so the next flush retries them.
     */
    public int flush() {
        Map<String, List<String>> batch;
        synchronized (this) {
            if (buffer.isEmpty()) {
                return 0;
            }
            batch = buffer;
            buffer = new HashMap<>();
        }
        int written = 0;
        for (Map.Entry<String, List<String>> e : batch.entrySet()) {
            String name = e.getKey() + "/part-" + System.currentTimeMillis() + "-"
                    + UUID.randomUUID().toString().substring(0, 8) + ".ndjson.gz";
            try {
                container.getBlobClient(name).upload(BinaryData.fromBytes(gzip(e.getValue())));
                written += e.getValue().size();
            } catch (RuntimeException ex) {
                log.error("Upload of {} failed, will retry: {}", name, ex.getMessage());
                synchronized (this) {
                    buffer.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(0, e.getValue());
                }
                throw ex;
            }
        }
        return written;
    }

    static byte[] gzip(List<String> lines) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            for (String line : lines) {
                gz.write(line.getBytes(StandardCharsets.UTF_8));
                gz.write('\n');
            }
            gz.finish();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
