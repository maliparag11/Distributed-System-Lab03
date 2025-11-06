package com.example.backendservice.controller;

import com.example.backendservice.config.FailureConfig;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/")
public class BackendController {

    private static final Logger log = LoggerFactory.getLogger(BackendController.class);
    private final FailureConfig config = new FailureConfig();
    private final Random rng = new Random();

    @GetMapping("/config")
    public ResponseEntity<?> getConfig() {
        return ResponseEntity.ok(Map.of(
                "failure_rate", config.getFailureRate(),
                "status_code", config.getStatusCode(),
                "delay_rate", config.getDelayRate(),
                "delay_ms", config.getDelayMs()
        ));
    }

    @PostMapping("/config/failure")
    public ResponseEntity<?> setFailure(@RequestBody Map<String, Object> body) {
        double failureRate = ((Number) body.getOrDefault("failure_rate", 0.0)).doubleValue();
        int status = ((Number) body.getOrDefault("status_code", 500)).intValue();
        config.setFailureRate(failureRate, status);
        log.info("Set failure config: rate={}, status={}", failureRate, status);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/config/latency")
    public ResponseEntity<?> setLatency(@RequestBody Map<String, Object> body) {
        long delayMs = ((Number) body.getOrDefault("delay_ms", 0)).longValue();
        double delayRate = ((Number) body.getOrDefault("delay_rate", 0.0)).doubleValue();
        config.setDelay(delayMs, delayRate);
        log.info("Set latency config: delayMs={}, delayRate={}", delayMs, delayRate);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping("/api/data")
    public ResponseEntity<?> getData() throws InterruptedException {
        // Apply latency
        if (ThreadLocalRandom.current().nextDouble() < config.getDelayRate()) {
            long ms = config.getDelayMs();
            log.info("Injecting latency of {} ms", ms);
            Thread.sleep(ms);
        }

        // Apply failure
        if (ThreadLocalRandom.current().nextDouble() < config.getFailureRate()) {
            int status = config.getStatusCode();
            log.warn("Injecting failure with status {}", status);
            throw new RuntimeException("Simulated failure with status " + status);
        }

        // Success
        return ResponseEntity.ok(Map.of("message", "Hello from Backend", "timestamp", System.currentTimeMillis()));
    }

}
