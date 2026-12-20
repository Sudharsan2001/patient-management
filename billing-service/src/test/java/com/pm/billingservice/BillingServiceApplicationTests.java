package com.pm.billingservice;

import billing.BillingLookup;
import billing.BillingRequest;
import billing.BillingServiceGrpc;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class BillingServiceApplicationTests {
    @Autowired Server server;

    @Test
    void createsIdempotentlyAndLooksUpAccountOverGrpc() {
        var channel = ManagedChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
        try {
            var client = BillingServiceGrpc.newBlockingStub(channel);
            String id = UUID.randomUUID().toString();
            var request = BillingRequest.newBuilder().setPatientId(id).build();
            var account = client.withDeadlineAfter(3, TimeUnit.SECONDS).createBillingAccount(request);
            assertEquals("ACTIVE", account.getStatus());
            assertEquals(account, client.withDeadlineAfter(3, TimeUnit.SECONDS).createBillingAccount(request));
            assertEquals(account, client.withDeadlineAfter(3, TimeUnit.SECONDS)
                    .getBillingAccount(BillingLookup.newBuilder().setPatientId(id).build()));
            var ex = assertThrows(StatusRuntimeException.class, () -> client.withDeadlineAfter(3, TimeUnit.SECONDS)
                    .getBillingAccount(BillingLookup.newBuilder().setPatientId(UUID.randomUUID().toString()).build()));
            assertEquals(Status.Code.NOT_FOUND, ex.getStatus().getCode());
        } finally {
            channel.shutdownNow();
        }
    }
}
