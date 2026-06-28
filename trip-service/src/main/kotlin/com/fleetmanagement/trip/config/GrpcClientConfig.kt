package com.fleetmanagement.trip.config

import com.fleetmanagement.proto.vehicle.VehicleServiceGrpcKt
import com.fleetmanagement.trip.interceptor.AuthClientInterceptor
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.grpc.client.GlobalClientInterceptor
import org.springframework.grpc.client.GrpcChannelFactory

// Builds the VehicleService stub from a Spring gRPC managed channel (named
// "vehicle-service" → resolved from spring.grpc.client.channels.vehicle-service.*),
// and registers the outbound auth interceptor globally. Keeping the stub as a bean
// makes TripGrpcService testable: integration tests inject an in-process stub instead.
@Configuration
class GrpcClientConfig {

    @Bean
    fun vehicleServiceStub(
        channelFactory: GrpcChannelFactory
    ): VehicleServiceGrpcKt.VehicleServiceCoroutineStub =
        VehicleServiceGrpcKt.VehicleServiceCoroutineStub(channelFactory.createChannel("vehicle-service"))

    @Bean
    @GlobalClientInterceptor
    fun authClientInterceptor(
        @Value("\${fleet.auth.jwt-secret}") jwtSecret: String
    ): AuthClientInterceptor = AuthClientInterceptor(jwtSecret)
}
