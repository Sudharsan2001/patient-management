package com.pm.billingservice.grpc;

import billing.BillingLookup;
import billing.BillingRequest;
import billing.BillingResponse;
import billing.BillingServiceGrpc;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class BillingGrpcService extends BillingServiceGrpc.BillingServiceImplBase {
    private static final Logger log = LoggerFactory.getLogger(BillingGrpcService.class);
    private final JdbcTemplate jdbc;

    public BillingGrpcService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void createBillingAccount(BillingRequest request, StreamObserver<BillingResponse> observer) {
        respond(request.getPatientId(), observer, true);
    }

    @Override
    public void getBillingAccount(BillingLookup request, StreamObserver<BillingResponse> observer) {
        respond(request.getPatientId(), observer, false);
    }

    private void respond(String rawId, StreamObserver<BillingResponse> observer, boolean create) {
        try {
            UUID patientId = UUID.fromString(rawId);
            if (create) {
                jdbc.update("""
                        INSERT INTO billing_account (patient_id, account_id)
                        VALUES (?, ?) ON CONFLICT DO NOTHING
                        """, patientId, UUID.randomUUID());
            }
            var accounts = jdbc.queryForList(
                    "SELECT account_id FROM billing_account WHERE patient_id = ?", UUID.class, patientId);
            if (accounts.isEmpty()) {
                observer.onError(Status.NOT_FOUND.withDescription("Billing account not found").asRuntimeException());
                return;
            }
            observer.onNext(BillingResponse.newBuilder()
                    .setAccountId(accounts.getFirst().toString()).setStatus("ACTIVE").build());
            observer.onCompleted();
        } catch (IllegalArgumentException ex) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("Invalid patient ID").asRuntimeException());
        } catch (DataAccessException ex) {
            log.atError().addKeyValue("operation", create ? "create" : "lookup")
                    .addKeyValue("error", ex.getClass().getSimpleName()).log("billing_database_error");
            observer.onError(Status.UNAVAILABLE.withDescription("Billing database unavailable").asRuntimeException());
        }
    }
}
