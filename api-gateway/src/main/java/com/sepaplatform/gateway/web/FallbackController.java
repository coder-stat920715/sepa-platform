package com.sepaplatform.gateway.web;

import java.net.URI;
import java.time.Instant;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Target of the circuit-breaker fallbackUri: a clean, retryable 503 instead of a raw upstream error. */
@RestController
public class FallbackController {

    private static final Set<String> KNOWN = Set.of("ledger", "payments");

    @RequestMapping("/fallback/{service}")
    public ResponseEntity<ProblemDetail> fallback(@PathVariable String service) {
        String name = KNOWN.contains(service) ? service : "upstream";
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The " + name + " service is temporarily unavailable. Retry shortly.");
        problem.setTitle("Service unavailable");
        problem.setType(URI.create("urn:problem-type:gateway:upstream-unavailable"));
        problem.setProperty("code", "upstream-unavailable");
        problem.setProperty("timestamp", Instant.now().toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header("Retry-After", "5")
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
