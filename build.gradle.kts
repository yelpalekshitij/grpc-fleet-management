import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "2.3.20" apply false
    kotlin("plugin.spring") version "2.3.20" apply false
    id("org.springframework.boot") version "4.1.0" apply false
    id("io.spring.dependency-management") version "1.1.6" apply false
    id("com.google.protobuf") version "0.9.5" apply false
}

allprojects {
    group = "com.fleetmanagement"
    version = "1.0.0"

    repositories {
        mavenCentral()
    }
}

subprojects {
    // gRPC versions are managed by the Spring Boot 4.1 BOM (grpc-java 1.80.0).
    // The proto module, which is not a Spring Boot module, pins them explicitly.

    tasks.withType<KotlinCompile> {
        compilerOptions {
            freeCompilerArgs.add("-Xjsr305=strict")
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
        }
    }

    tasks.withType<JavaCompile> {
        sourceCompatibility = "25"
        targetCompatibility = "25"
    }

    tasks.withType<Test> {
        useJUnitPlatform()
    }
}