package com.example.clientservice.service;

import java.time.Duration;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.decorators.Decorators;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import reactor.core.publisher.Mono;

@Service
public class RemoteServiceCaller {

    private static final Logger log = LoggerFactory.getLogger(RemoteServiceCaller.class);
    private final WebClient webClient;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;
    private final Random rng = new Random();

    public RemoteServiceCaller(WebClient.Builder webClientBuilder, CircuitBreakerRegistry cbRegistry) {
        this.webClient = webClientBuilder.baseUrl("http://backendservice:8080").build();

        // Circuit Breaker configuration
        CircuitBreakerConfig cbConfig = CircuitBreakerConfig.custom()
                .failureRateThreshold(50) // percent
                .minimumNumberOfCalls(3)
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(5)
                .waitDurationInOpenState(Duration.ofSeconds(15))
                .permittedNumberOfCallsInHalfOpenState(2)
                .recordException(e -> true)
                .build();

        this.circuitBreaker = cbRegistry.circuitBreaker("backendCB", cbConfig);

        // Log state transitions
        circuitBreaker.getEventPublisher()
                .onStateTransition(evt ->
                        log.info("CircuitBreaker state changed: {}", evt.getStateTransition()))
                .onCallNotPermitted(evt ->
                        log.warn("Call not permitted by CircuitBreaker (fast-fail)"));

        // Retry config: exponential backoff with jitter
        IntervalFunction base = IntervalFunction.ofExponentialBackoff(500L, 2.0);
        IntervalFunction withJitter = attempt -> {
            long baseDelay = base.apply(attempt);
            double jitterFactor = 0.75 + rng.nextDouble() * 0.5; // ±25%
            return (long) (baseDelay * jitterFactor);
        };

        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(withJitter)
                .retryExceptions(WebClientRequestException.class, Exception.class)
                .build();

        this.retry = Retry.of("backendRetry", retryConfig);

        this.retry.getEventPublisher()
                .onRetry(evt -> log.warn("Retry attempt #{} after {}ms due to: {}",
                        evt.getNumberOfRetryAttempts(),
                        evt.getWaitInterval().toMillis(),
                        evt.getLastThrowable() == null ? "unknown" : evt.getLastThrowable().getMessage()))
                .onError(evt -> log.error("Retry exhausted. Last exception: {}", evt.getLastThrowable().toString()));
    }

    /**
     * Call backend with resilience applied.
     * Returns a CompletableFuture so it can be called from scheduled tasks or controllers.
     */
    public CompletableFuture<String> callBackend() {
        Supplier<CompletableFuture<String>> decoratedSupplier = Decorators.ofSupplier(this::doRequestAsync)
                .withCircuitBreaker(circuitBreaker)
                .withRetry(retry)
                .decorate();

        try {
            return decoratedSupplier.get();
        } catch (Exception e) {
            log.error("Call failed/fallback: {}", e.toString());
            CompletableFuture<String> failed = new CompletableFuture<>();
            failed.completeExceptionally(e);
            return failed;
        }
    }

    private CompletableFuture<String> doRequestAsync() {
        Mono<String> mono = webClient.get()
                .uri("/api/data")
                .retrieve()
                .onStatus(status -> status.is4xxClientError() || status.is5xxServerError(), response ->
                        response.bodyToMono(String.class).flatMap(body ->
                                Mono.error(new RuntimeException("Remote returned " + response.statusCode() + ": " + body))
                        ))
                .bodyToMono(String.class)
                .timeout(Duration.ofSeconds(5));

        CompletableFuture<String> future = new CompletableFuture<>();
        mono.subscribe(future::complete, future::completeExceptionally);
        return future;
    }

    public String circuitState() {
        return circuitBreaker.getState().name();
    }
}
