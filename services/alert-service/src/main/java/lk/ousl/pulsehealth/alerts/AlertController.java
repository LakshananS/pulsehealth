package lk.ousl.pulsehealth.alerts;

import lk.ousl.pulsehealth.alerts.store.AlertRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * REST API behind the ward dashboard (static/index.html).
 *
 * Authentication: in Azure, Container Apps built-in authentication (Entra ID) sits
 * in front of this app, signs the nurse in, and passes their name in the
 * X-MS-CLIENT-PRINCIPAL-NAME header. The app trusts that header ONLY because
 * Container Apps strips any client-supplied copy. Locally there is no sign-in.
 */
@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AlertBoard board;
    private final AlertWorkflow workflow;
    private final SseHub hub;
    private final AlertRepository repository;

    public AlertController(AlertBoard board, AlertWorkflow workflow, SseHub hub, AlertRepository repository) {
        this.board = board;
        this.workflow = workflow;
        this.hub = hub;
        this.repository = repository;
    }

    @GetMapping
    public List<Map<String, String>> list(@RequestParam(defaultValue = "false") boolean openOnly,
                                          @RequestParam(required = false) String hospitalId,
                                          @RequestParam(defaultValue = "100") int max) {
        return board.list(openOnly, hospitalId, Math.min(Math.max(max, 1), 500));
    }

    @PostMapping("/{id}/ack")
    public ResponseEntity<Map<String, String>> ack(
            @PathVariable String id,
            @RequestHeader(value = "X-MS-CLIENT-PRINCIPAL-NAME", required = false) String principal) {
        Map<String, String> row = workflow.acknowledge(id, principal == null ? "local-user" : principal);
        return row.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(row);
    }

    @GetMapping("/stream")
    public SseEmitter stream() {
        return hub.register();
    }

    /** Durable history from Cosmos DB (survives Redis restarts), newest first. */
    @GetMapping("/history")
    public List<Map<String, Object>> history(@RequestParam String hospitalId,
                                             @RequestParam(defaultValue = "50") int max) {
        return repository.recent(hospitalId, Math.min(Math.max(max, 1), 500));
    }
}
