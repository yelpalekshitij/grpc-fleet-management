plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    id("org.springframework.boot")
    id("io.spring.dependency-management")
}

dependencies {
    implementation(project(":proto"))

    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.springframework.boot:spring-boot-starter-web")

    // gRPC server (serves TripService)
    implementation("org.springframework.boot:spring-boot-starter-grpc-server")
    // gRPC client (calls VehicleService)
    implementation("org.springframework.boot:spring-boot-starter-grpc-client")
    // gRPC reflection — enables grpcurl list / grpcui browser (Swagger equivalent)
    implementation("io.grpc:grpc-services")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlin:kotlin-reflect")

    implementation("io.jsonwebtoken:jjwt-api:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")

    testImplementation(project(":vehicle-service"))  // needed to wire VehicleGrpcService + VehicleRepository in-process
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("io.grpc:grpc-testing")
    testImplementation("io.grpc:grpc-inprocess")  // InProcessServerBuilder/ChannelBuilder (split out of grpc-core in grpc 1.69+)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(25)
}