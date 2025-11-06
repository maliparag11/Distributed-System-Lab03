package com.example.clientservice;

import java.time.Duration;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.reactive.function.client.WebClient;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.decorators.Decorators;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;

@SpringBootApplication
public class ClientserviceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClientserviceApplication.class, args);
    }

    @Bean
    public WebClient webClient() {
        return WebClient.create("http://backendservice:8081");  // Use K8s service name
    }

    @Bean
    public CommandLineRunner loadRunner(WebClient webClient) {
        return args -> {

            // CircuitBreaker config
            CircuitBreaker circuitBreaker = CircuitBreaker.of("backendCB",
                    CircuitBreakerConfig.custom()
                            .failureRateThreshold(50)
                            .minimumNumberOfCalls(3)
                            .waitDurationInOpenState(Duration.ofSeconds(15))
                            .slidingWindowSize(5)
                            .recordExceptions(Throwable.class)
                            .build()
            );

            // Log CircuitBreaker events
            circuitBreaker.getEventPublisher()
                    .onStateTransition(event
                            -> System.out.println("INFO: Circuit Breaker state changed: " + event.getStateTransition()))
                    .onCallNotPermitted(event
                            -> System.out.println("ERROR: Circuit Breaker OPEN - failing fast"))
                    .onError(event
                            -> System.out.println("WARN: BackendService failure: " + event.getThrowable().getMessage()))
                    .onSuccess(event
                            -> System.out.println("INFO: Backend call successful"));

            // Retry config
            Retry retry = Retry.of("backendRetry",
                    RetryConfig.custom()
                            .maxAttempts(3)
                            .waitDuration(Duration.ofSeconds(1))
                            .retryExceptions(Throwable.class)
                            .build()
            );

            // Log Retry events
            retry.getEventPublisher()
                    .onRetry(event
                            -> System.out.println("WARN: Call failed (transient error). Retrying in "
                            + event.getWaitInterval().toMillis() + "ms (Attempt "
                            + event.getNumberOfRetryAttempts() + "/" + retry.getRetryConfig().getMaxAttempts() + ")"))
                    .onError(event
                            -> System.out.println("ERROR: Retry attempts exhausted. Last error: "
                            + event.getLastThrowable().getMessage()))
                    .onSuccess(event
                            -> System.out.println("INFO: Call succeeded on retry attempt "
                            + event.getNumberOfRetryAttempts()));

                while (true) {
                    try {
                        String result = Decorators.ofSupplier(()
                                -> webClient.get()
                                        .uri("/api/data")
                                        .retrieve()
                                        .bodyToMono(String.class)
                                        .block()
                        )
                                .withCircuitBreaker(circuitBreaker)
                                .withRetry(retry)
                                .get();

                        System.out.println("INFO: SUCCESS: " + result);

                    } catch (Exception e) {
                        // This will catch both circuit breaker and retry failures
                        System.out.println("ERROR: " + e.getMessage());
                    }

                    Thread.sleep(1000);
                }

        };
    }
}
