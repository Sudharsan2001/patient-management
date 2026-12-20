package com.pm.patient_service.service;

import billing.BillingRequest;
import billing.BillingServiceGrpc;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class BillingClient {
    private static final Logger log = LoggerFactory.getLogger(BillingClient.class);
    private final ManagedChannel channel;
    private final CircuitBreaker breaker;
    private final BillingServiceGrpc.BillingServiceBlockingStub stub;
    private final long deadlineMs;

    public BillingClient(@Value("${app.billing.host}") String host,
                         @Value("${app.billing.port}") int port,
                         @Value("${app.billing.deadline-ms}") long deadlineMs,
                         @Value("${app.billing.open-for}") Duration openFor) {
        this.breaker = CircuitBreaker.of("billing-grpc", CircuitBreakerConfig.custom()
                .slidingWindowSize(5).minimumNumberOfCalls(5).failureRateThreshold(50)
                .permittedNumberOfCallsInHalfOpenState(1).waitDurationInOpenState(openFor).build());
        breaker.getEventPublisher().onStateTransition(event -> log.atInfo()
                .addKeyValue("transition", event.getStateTransition().name()).log("billing_circuit_transition"));
        this.channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
        this.stub = BillingServiceGrpc.newBlockingStub(channel);
        this.deadlineMs = deadlineMs;
    }

    public void openAccount(UUID patientId) {
        var request = BillingRequest.newBuilder().setPatientId(patientId.toString()).build();
        try {
            breaker.executeRunnable(() -> stub.withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS)
                    .createBillingAccount(request));
        } catch (CallNotPermittedException ex) {
            throw new BillingUnavailable("billing_circuit_open", ex);
        } catch (StatusRuntimeException ex) {
            log.atWarn().addKeyValue("grpcStatus", ex.getStatus().getCode()).log("billing_grpc_failed");
            throw new BillingUnavailable("billing_unavailable", ex);
        }
    }

    public static class BillingUnavailable extends RuntimeException {
        public BillingUnavailable(String code, Throwable cause) {
            super(code, cause);
        }
    }

    @PreDestroy
    void shutdown() {
        channel.shutdownNow();
    }
}
