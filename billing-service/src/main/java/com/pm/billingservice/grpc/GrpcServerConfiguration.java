package com.pm.billingservice.grpc;

import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class GrpcServerConfiguration {
    @Bean(destroyMethod = "shutdownNow")
    Server billingGrpcServer(BillingGrpcService billing, @Value("${app.billing.port}") int port) throws IOException {
        return NettyServerBuilder.forPort(port).addService(billing).build().start();
    }
}
