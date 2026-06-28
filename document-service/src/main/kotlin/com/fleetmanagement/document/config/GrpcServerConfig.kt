package com.fleetmanagement.document.config

import com.fleetmanagement.document.interceptor.AuthServerInterceptor
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.grpc.server.GlobalServerInterceptor

// Registers AuthServerInterceptor as a Spring gRPC global server interceptor.
// @GlobalServerInterceptor makes it apply to every inbound RPC on this server.
@Configuration
class GrpcServerConfig {

    @Bean
    @GlobalServerInterceptor
    fun authServerInterceptor(
        @Value("\${fleet.auth.jwt-secret}") jwtSecret: String,
        @Value("\${fleet.auth.skip-auth-methods}") skipAuthMethods: String
    ): AuthServerInterceptor = AuthServerInterceptor(jwtSecret, skipAuthMethods)
}
