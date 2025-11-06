package com.example.clientservice.controller;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.clientservice.service.RemoteServiceCaller;

@RestController
@RequestMapping("/")
public class ClientController {
    private static final Logger log = LoggerFactory.getLogger(ClientController.class);
    private final RemoteServiceCaller caller;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final AtomicBoolean loadRunning = new AtomicBoolean(false);
    private volatile ScheduledFuture<?> loadFuture;

    public ClientController(RemoteServiceCaller caller) {
        this.caller = caller;
    }

    @GetMapping("/call")
    public ResponseEntity<?> callOnce() {
        try {
            CompletableFuture<String> fut = caller.callBackend();
            String result = fut.get(10, TimeUnit.SECONDS);
            log.info("Call result: {}", result);
            return ResponseEntity.ok(Map.of("status", "success", "body", result, "cb", caller.circuitState()));
        } catch (Exception e) {
            log.warn("Call error: {}", e.toString());
            return ResponseEntity.status(500).body(Map.of("status", "error", "message", e.toString(), "cb", caller.circuitState()));
        }
    }

    @PostMapping("/load/start")
    public ResponseEntity<?> startLoad() {
        if (loadRunning.compareAndSet(false, true)) {
            loadFuture = scheduler.scheduleAtFixedRate(() -> {
                caller.callBackend().whenComplete((res, err) -> {
                    if (err != null) {
                        log.warn("LOAD -> call failed: {} | Circuit: {}", err.toString(), caller.circuitState());
                    } else {
                        log.info("LOAD -> call success | Circuit: {}", caller.circuitState());
                    }
                });
            }, 0, 1, TimeUnit.SECONDS);
            return ResponseEntity.ok(Map.of("load", "started"));
        } else {
            return ResponseEntity.ok(Map.of("load", "already running"));
        }
    }

    @PostMapping("/load/stop")
    public ResponseEntity<?> stopLoad() {
        if (loadRunning.compareAndSet(true, false)) {
            loadFuture.cancel(true);
            return ResponseEntity.ok(Map.of("load", "stopped"));
        } else {
            return ResponseEntity.ok(Map.of("load", "not running"));
        }
    }

    @GetMapping("/cbstate")
    public ResponseEntity<?> cbState() {
        return ResponseEntity.ok(Map.of("circuit", caller.circuitState()));
    }
}