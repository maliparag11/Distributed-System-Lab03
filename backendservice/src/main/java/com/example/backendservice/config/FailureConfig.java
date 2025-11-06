package com.example.backendservice.config;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class FailureConfig {
    // failureRate between 0 and 1
    private volatile double failureRate = 0.0;
    private volatile int statusCode = 500;

    private volatile double delayRate = 0.0;
    private volatile long delayMs = 0;

    public synchronized void setFailureRate(double r, int code) {
        this.failureRate = r;
        this.statusCode = code;
    }
    public synchronized void setDelay(long ms, double rate) {
        this.delayMs = ms;
        this.delayRate = rate;
    }
    public double getFailureRate(){ return failureRate; }
    public int getStatusCode(){ return statusCode; }
    public double getDelayRate(){ return delayRate; }
    public long getDelayMs(){ return delayMs; }
}
