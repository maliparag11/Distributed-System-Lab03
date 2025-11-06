package com.example.clientservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class WebClientConfig {
    @Bean
    public WebClient webClient() {
        // Note: backendservice is the K8s service DNS
        return WebClient.builder()
                .baseUrl("http://backendservice:8081")
                .build();
    }
}