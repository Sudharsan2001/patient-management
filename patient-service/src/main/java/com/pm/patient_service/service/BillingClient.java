package com.pm.patient_service.service;

import billing.BillingRequest;
import billing.BillingServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import jakarta.annotation.PreDestroy;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class BillingClient {
    private final ManagedChannel channel;
    private final BillingServiceGrpc.BillingServiceBlockingStub stub;
    private final long deadlineMs;

    public BillingClient(@Value("${app.billing.host}") String host,
                         @Value("${app.billing.port}") int port,
                         @Value("${app.billing.deadline-ms}") long deadlineMs) {
        this.channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
        this.stub = BillingServiceGrpc.newBlockingStub(channel);
        this.deadlineMs = deadlineMs;
    }

    public void openAccount(UUID patientId) {
        var request = BillingRequest.newBuilder().setPatientId(patientId.toString()).build();
        stub.withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS).createBillingAccount(request);
    }

    @PreDestroy
    void shutdown() {
        channel.shutdownNow();
    }
}
