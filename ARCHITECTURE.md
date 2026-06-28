# Fleet Management — gRPC Architecture

## Problem Statement

A logistics company manages a fleet of vehicles. Operators need to:
- Register and track vehicles and drivers
- Plan and monitor trips with multiple waypoints
- Store vehicle registration documents and driver licenses

This system demonstrates gRPC-based microservice communication covering every
major data type and all four RPC communication patterns.

---

## Services Overview

```
                         ┌────────────────────────────────────────┐
                         │          External Clients               │
                         │  (grpcurl, BloomRPC, custom app, etc.) │
                         └───────┬──────────────┬──────────┬───────┘
                                 │              │          │
                           gRPC :9091     gRPC :9092  gRPC :9093
                                 │              │          │
                    ┌────────────▼─┐   ┌────────▼──┐  ┌───▼────────────┐
                    │   vehicle-   │   │   trip-   │  │   document-    │
                    │   service    │◄──│   service │  │    service     │
                    │  port 9091   │   │ port 9092 │  │   port 9093    │
                    └──────────────┘   └───────────┘  └────────────────┘
                                              │
                              calls vehicle-service
                              via gRPC client stub
                              to validate vehicle
                              availability
```

### Ports

| Service          | REST Port | gRPC Port |
|------------------|-----------|-----------|
| vehicle-service  | 8081      | 9091      |
| trip-service     | 8082      | 9092      |
| document-service | 8083      | 9093      |

---

## Module Structure

```
grpc-fleet-management/
├── proto/                          # Shared protobuf definitions
│   └── src/main/proto/
│       ├── common.proto            # Coordinate, Address, PageInfo
│       ├── vehicle.proto           # Vehicle, Driver, LocationUpdate + service
│       ├── trip.proto              # Trip, Waypoint, TripUpdate + service
│       └── document.proto          # DocumentMetadata, UploadChunk + service
│
├── vehicle-service/
│   ├── src/main/kotlin/com/fleetmanagement/vehicle/
│   │   ├── grpc/VehicleGrpcService.kt      # All 4 RPC patterns implemented
│   │   ├── interceptor/AuthServerInterceptor.kt
│   │   └── repository/VehicleRepository.kt
│   └── src/test/kotlin/com/fleetmanagement/vehicle/
│       ├── VehicleServiceIntegrationTest.kt   # 8 tests: data types, streaming
│       └── AuthInterceptorIntegrationTest.kt  # 4 tests: JWT validation
│
├── trip-service/
│   ├── src/main/kotlin/com/fleetmanagement/trip/
│   │   ├── grpc/TripGrpcService.kt              # Takes vehicleStub via constructor
│   │   ├── config/GrpcClientConfig.kt            # Provides vehicleStub as Spring @Bean
│   │   ├── interceptor/AuthServerInterceptor.kt
│   │   ├── interceptor/AuthClientInterceptor.kt  # Adds JWT to outbound calls
│   │   └── repository/TripRepository.kt
│   └── src/test/kotlin/com/fleetmanagement/trip/
│       └── TripServiceIntegrationTest.kt         # 7 tests: cross-service + bidi streaming
│
├── document-service/
│   ├── src/main/kotlin/com/fleetmanagement/document/
│   │   ├── grpc/DocumentGrpcService.kt     # File upload/download via bytes
│   │   ├── interceptor/AuthServerInterceptor.kt
│   │   └── storage/DocumentStorage.kt
│   └── src/test/kotlin/com/fleetmanagement/document/
│       └── DocumentServiceIntegrationTest.kt  # 7 tests: bytes, oneof, round-trip
│
└── grpc-client/                    # Demo client — Spring Boot CommandLineRunner
    └── src/main/kotlin/com/fleetmanagement/client/
        ├── auth/TokenGenerator.kt          # Generates service JWT
        ├── auth/BearerTokenCredentials.kt  # CallCredentials implementation
        └── runner/FleetDemoRunner.kt       # Calls all 3 services live
```

---

## Data Types Reference

| Proto Type             | Kotlin Type      | Used In                          | Example                          |
|------------------------|------------------|----------------------------------|----------------------------------|
| `string`               | `String`         | IDs, names, plates               | `"Toyota"`, `"veh-001"`          |
| `int32`                | `Int`            | Year, counts, percentages        | `2023`, `85` (fuel%)             |
| `int64`                | `Long`           | File sizes (can exceed 2GB)      | `10485760L` (10MB)               |
| `float`                | `Float`          | Rating, speed, heading           | `4.8f`, `65.5f`                  |
| `double`               | `Double`         | Lat/lng, distances, fuel_liters  | `52.5200`, `13.4050`             |
| `bool`                 | `Boolean`        | Active flags, mandatory waypoint | `true`, `false`                  |
| `bytes`                | `ByteString`     | File content                     | Binary PDF/image data            |
| `enum`                 | Generated enum   | Status fields                    | `VehicleStatus.AVAILABLE`        |
| `google.protobuf.Timestamp` | `Timestamp` | All datetime fields            | registered_at, trip start/end    |
| Nested `message`       | Generated class  | Driver in Vehicle, Coordinate    | `vehicle.assignedDriver.rating`  |
| `repeated string`      | `List<String>`   | Features, tags, certifications   | `["GPS", "AC", "DASH_CAM"]`      |
| `repeated <Message>`   | `List<T>`        | Waypoints array in Trip          | List of Waypoint objects         |
| `map<string, string>`  | `Map<String,String>` | Trip metadata                | `{"cargo": "refrigerated"}`      |
| `oneof`                | Sealed-like union | Upload/download chunks         | Either metadata OR bytes          |

### Date vs DateTime

- **DateTime** → `google.protobuf.Timestamp` (seconds + nanos since Unix epoch)
  - Used for: registered_at, trip start/end, location recorded_at
  - Kotlin: `Timestamp.newBuilder().setSeconds(Instant.now().epochSecond).build()`

- **Date only** (e.g. license expiry) → also uses `Timestamp` interpreted as date-only
  - Alternative: `google.type.Date` (requires `proto-google-common-protos` dep)
  - We use Timestamp for simplicity and show the trade-off in comments

### GPS Coordinates

```protobuf
message Coordinate {
  double latitude = 1;       // WGS84, -90.0 to 90.0  (double for precision)
  double longitude = 2;      // WGS84, -180.0 to 180.0
  float altitude_meters = 3; // float is sufficient for altitude
}
```

`double` is used for lat/lng because GPS coordinates need ~7 decimal places of
precision (centimeter accuracy). `float` only gives ~5 decimal places (~1m accuracy).

---

## gRPC Communication Patterns

### 1. Unary RPC (most common)

```
Client ──── request ────► Server
Client ◄─── response ─── Server
```

```kotlin
// Proto
rpc GetVehicle(GetVehicleRequest) returns (Vehicle);

// Server implementation
override suspend fun getVehicle(request: GetVehicleRequest): Vehicle {
    return repository.findById(request.id) ?: throw StatusException(Status.NOT_FOUND)
}

// Client call
val vehicle = vehicleStub.getVehicle(getVehicleRequest { id = "veh-001" })
```

### 2. Server-Streaming RPC

```
Client ──── request ────► Server
Client ◄─── response 1 ──┐
Client ◄─── response 2 ──┤ Server streams multiple
Client ◄─── response 3 ──┘
```

Used in: `VehicleService.StreamLocationUpdates`

```kotlin
// Proto
rpc StreamLocationUpdates(StreamLocationRequest) returns (stream LocationUpdate);

// Server: returns a Flow — emit() sends each message
override fun streamLocationUpdates(request: StreamLocationRequest): Flow<LocationUpdate> = flow {
    repeat(20) { i ->
        delay(500L)
        emit(locationUpdate { ... })
    }
}

// Client: collect the flow
vehicleStub.streamLocationUpdates(request).collect { update ->
    println("Vehicle at: ${update.coordinates.latitude}, ${update.coordinates.longitude}")
}
```

### 3. Client-Streaming RPC

```
Client ──── request 1 ──► Server
Client ──── request 2 ──► Server
Client ──── request 3 ──► Server
Client ◄─── response ─── Server (after all requests received)
```

Used in: `VehicleService.BatchUpdateLocations`, `DocumentService.UploadDocument`

```kotlin
// Proto
rpc UploadDocument(stream UploadChunk) returns (DocumentMetadata);

// Server: receives a Flow, collects it, returns one response
override suspend fun uploadDocument(requests: Flow<UploadChunk>): DocumentMetadata {
    val buffer = ByteArrayOutputStream()
    requests.collect { chunk ->
        when (chunk.dataCase) {
            METADATA -> { /* store metadata */ }
            CONTENT  -> buffer.write(chunk.content.toByteArray())
        }
    }
    return storage.save(metadata, buffer.toByteArray())
}
```

### 4. Bidirectional Streaming RPC

```
Client ──── ping 1 ───► Server ──── update 1 ──► Client
Client ──── ping 2 ───► Server ──── update 2 ──► Client
Client ──── ping 3 ───► Server ──── update 3 ──► Client
```

Used in: `TripService.TrackTrip`

```kotlin
// Proto
rpc TrackTrip(stream PositionPing) returns (stream TripUpdate);

// Server: Flow<in> → Flow<out>  (map each input to one output)
override fun trackTrip(requests: Flow<PositionPing>): Flow<TripUpdate> {
    return requests.map { ping ->
        tripUpdate {
            tripId = ping.tripId
            currentPosition = ping.coordinates
            // ... enrich with trip data
        }
    }
}
```

---

## Authentication

gRPC uses **Metadata** (equivalent to HTTP/2 headers) for authentication.

### Flow

```
Client                              Server
  │                                    │
  │  Metadata: authorization: Bearer   │
  │  <jwt-token>                       │
  ├─────────────── RPC call ──────────►│
  │                                    │ AuthServerInterceptor validates token
  │                                    │ Stores AuthenticatedUser in gRPC Context
  │                                    │ Calls the actual RPC handler
  │◄─────────────── response ──────────┤
```

### Server Interceptor (vehicle-service, trip-service, document-service)

`AuthServerInterceptor`, registered as a Spring gRPC global interceptor via a
`@Bean @GlobalServerInterceptor` factory method (in `GrpcServerConfig`) — runs
before every incoming RPC:
1. Reads `authorization` header from `Metadata`
2. Validates the JWT signature using HMAC-SHA256
3. Puts the `AuthenticatedUser` into `Context` for handlers to read
4. Returns `UNAUTHENTICATED` status if token is missing/invalid

```kotlin
// In any RPC handler — reading the caller's identity:
val caller = AUTHENTICATED_USER_KEY.get()  // from Context
log.info("Called by: ${caller.subject}, roles: ${caller.roles}")
```

### Client Interceptor (trip-service only)

`AuthClientInterceptor`, registered via a `@Bean @GlobalClientInterceptor` factory
method (in `GrpcClientConfig`) — runs before every outbound gRPC call:
- Generates a service-to-service JWT at startup (signed with the same `jwt-secret`)
- Injects `"Authorization: Bearer <service-token>"` into outbound `Metadata`

```kotlin
// Token generated once at startup — signed with the same secret vehicle-service validates
private val serviceToken: String by lazy {
    val key = Keys.hmacShaKeyFor(jwtSecret.toByteArray(StandardCharsets.UTF_8))
    Jwts.builder().subject("trip-service").claim("roles", listOf("SERVICE"))
        .issuedAt(Date()).signWith(key).compact()
}

// ForwardingClientCall — wraps every outbound call transparently
override fun start(responseListener: Listener<RespT>, headers: Metadata) {
    headers.put(AUTHORIZATION_KEY, "Bearer $serviceToken")
    super.start(responseListener, headers)
}
```

### Production Authentication Options

| Option             | Description                                      | When to use               |
|--------------------|--------------------------------------------------|---------------------------|
| JWT in metadata    | HS256/RS256 token in `authorization` header      | User-facing services      |
| mTLS               | Client certificate verified at TLS layer         | Service-to-service only   |
| mTLS + JWT         | Both: network-level + application-level auth     | High security deployments |
| Service mesh (Istio/Linkerd) | mTLS auto-managed by sidecar proxy     | Kubernetes deployments    |

**mTLS config (add to application.yml):** Spring gRPC reuses Spring Boot SSL
bundles. Define a bundle under `spring.ssl.bundle.*`, then reference it:
```yaml
spring:
  grpc:
    server:
      ssl:
        bundle: grpc-server     # enforce mTLS: client-auth: REQUIRE
    client:
      channel:
        vehicle-service:
          target: "static://vehicle-service:9091"
          ssl:
            enabled: true
            bundle: grpc-client
```

---

## File Transfer via gRPC (`bytes` type)

**Yes — gRPC can transfer files.** The key constraint is the 4MB default message
size limit. The solution is chunked streaming.

### Upload sequence

```
Client                                   document-service
  │                                           │
  │── UploadChunk { metadata: {...} } ───────►│  (1st: announce the file)
  │── UploadChunk { content: <64KB> } ───────►│  (2nd: first byte chunk)
  │── UploadChunk { content: <64KB> } ───────►│  (3rd: second byte chunk)
  │── UploadChunk { content: <rest> } ───────►│  (last chunk)
  │                    ──stream end──          │
  │◄───────────── DocumentMetadata ───────────│  (response: stored file info)
```

### `oneof` — discriminated union in proto

```protobuf
message UploadChunk {
  oneof data {
    DocumentMetadata metadata = 1;  // first message
    bytes content             = 2;  // all subsequent messages
  }
}
```

`oneof` guarantees exactly one field is set — impossible to accidentally send
both metadata and bytes in the same message.

---

## Testing Strategy

### In-Process gRPC (no network, no Spring context)

All integration tests use `InProcessServerBuilder` / `InProcessChannelBuilder`.
This means:
- Tests run in the same JVM process — no TCP, no port allocation, no port conflicts
- No `@SpringBootTest` needed — the service class is instantiated directly
- Fast: full gRPC serialization/deserialization is exercised without network overhead

```kotlin
@BeforeAll
fun startServer() {
    val serverName = InProcessServerBuilder.generateName()  // unique name per test run

    server = InProcessServerBuilder.forName(serverName)
        .directExecutor()
        .addService(VehicleGrpcService(VehicleRepository()))  // real service, no mocks
        .build().start()

    channel = InProcessChannelBuilder.forName(serverName).directExecutor().build()
    stub = VehicleServiceGrpcKt.VehicleServiceCoroutineStub(channel)
}
```

### Cross-Service Testing (trip-service calls vehicle-service)

`TripGrpcService` accepts its `VehicleServiceCoroutineStub` via constructor instead
of channel field injection. This allows tests to inject a stub pointing at an
in-process vehicle server:

```kotlin
// Production wiring (GrpcClientConfig.kt) — Spring gRPC GrpcChannelFactory
@Configuration
class GrpcClientConfig {
    @Bean
    fun vehicleServiceStub(channelFactory: GrpcChannelFactory) =
        VehicleServiceGrpcKt.VehicleServiceCoroutineStub(channelFactory.createChannel("vehicle-service"))
}

// Test wiring (TripServiceIntegrationTest.kt)
val vehicleStub = VehicleServiceGrpcKt.VehicleServiceCoroutineStub(vehicleChannel)  // in-process channel
tripServer = InProcessServerBuilder.forName(tripServerName)
    .addService(TripGrpcService(TripRepository(), vehicleStub))  // inject real stub
    .build().start()
```

The test starts **two in-process servers** (one for vehicle-service, one for trip-service),
wires them together, and tests the real cross-service gRPC call without any network.

### Test Method Pattern

All `@Test` methods use a block body wrapping `runBlocking { }` rather than an
expression body. This is required because JUnit 5 skips methods with non-`void`
return types, and expression bodies infer their return type from the last AssertJ
expression (non-`Unit`):

```kotlin
// Correct — block body always returns Unit
@Test
fun `my test`() { runBlocking {
    assertThat(result).isEqualTo(expected)
} }

// Wrong — return type inferred as AbstractStringAssert<*>, JUnit 5 skips it
@Test
fun `my test`() = runBlocking {
    assertThat(result).isEqualTo(expected)
}
```

### Gradle Test Configuration (Gradle 9+)

Two entries are required in every service's `build.gradle.kts` for JUnit 5 to work
with Gradle 9:

```kotlin
// 1. Tell Gradle to use JUnit Platform (in root build.gradle.kts subprojects block)
tasks.withType<Test> { useJUnitPlatform() }

// 2. JUnit Platform launcher must be explicit on the test runtime classpath
testRuntimeOnly("org.junit.platform:junit-platform-launcher")
```

---

## Technology Stack

| Component          | Technology                                |
|--------------------|-------------------------------------------|
| Language           | Kotlin 2.3.20                             |
| Framework          | Spring Boot 4.1.0                         |
| gRPC framework     | Spring gRPC (`spring-boot-starter-grpc-server`/`-client`), grpc-java 1.80.0 |
| Protobuf           | Protocol Buffers 4.34.2                   |
| gRPC Kotlin stubs  | `grpc-kotlin-stub:1.4.3`                  |
| Coroutines         | `kotlinx-coroutines-core:1.10.2`          |
| Authentication     | JJWT 0.12.6 (HMAC-SHA256)                |
| Runtime            | Java 25 (LTS)                            |
| Testing            | JUnit 5 + AssertJ, in-process gRPC        |
| API explorer       | gRPC reflection + grpcui (Swagger equiv.) |
| Build              | Gradle 9.2.1 (Kotlin DSL, multi-module)   |

---

## API Exploration (gRPC Reflection)

gRPC **Server Reflection** is the equivalent of Swagger/OpenAPI for gRPC. A running
server advertises its full service definitions so clients can discover methods and
schema without the `.proto` files.

### How it's enabled

Each service has `io.grpc:grpc-services` on its classpath. Spring gRPC
auto-configuration detects `ProtoReflectionService` and registers it — no explicit
configuration needed.

```kotlin
// build.gradle.kts (each service) — version managed by the Spring Boot BOM
implementation("io.grpc:grpc-services")  // adds ProtoReflectionService
```

### grpcui — browser-based UI (like Swagger UI)

```
grpcui -plaintext localhost:9091
```

Opens a web page with:
- All services and their methods listed in a sidebar
- Auto-generated request form for each method (from proto schema)
- Live call execution with response display
- Streaming support — shows each message as it arrives

### grpcurl — CLI tool (like curl)

```bash
# List all services
grpcurl -plaintext localhost:9091 list

# Describe service methods + request/response types
grpcurl -plaintext localhost:9091 describe fleetmanagement.vehicle.VehicleService

# Describe a specific message
grpcurl -plaintext localhost:9091 describe fleetmanagement.vehicle.Vehicle

# Make a call
grpcurl -plaintext \
  -H "authorization: Bearer <token>" \
  -d '{"id": "veh-001"}' \
  localhost:9091 fleetmanagement.vehicle.VehicleService/GetVehicle
```

---

## Error Handling

gRPC uses **Status codes** instead of HTTP codes. Key codes:

| Status Code           | Meaning                              | HTTP equiv |
|-----------------------|--------------------------------------|------------|
| `OK`                  | Success                              | 200        |
| `NOT_FOUND`           | Resource doesn't exist               | 404        |
| `INVALID_ARGUMENT`    | Bad request data                     | 400        |
| `UNAUTHENTICATED`     | Missing/invalid token                | 401        |
| `PERMISSION_DENIED`   | Authenticated but not authorized     | 403        |
| `ALREADY_EXISTS`      | Duplicate creation                   | 409        |
| `FAILED_PRECONDITION` | Business rule violated               | 422        |
| `RESOURCE_EXHAUSTED`  | Quota/size exceeded                  | 429        |
| `INTERNAL`            | Unexpected server error              | 500        |
| `UNAVAILABLE`         | Service down/overloaded              | 503        |

```kotlin
// Throwing a gRPC error from a handler:
throw StatusException(
    Status.NOT_FOUND.withDescription("Vehicle 'veh-001' not found")
)

// With additional details (optional, for machine-readable errors):
throw StatusException(
    Status.FAILED_PRECONDITION
        .withDescription("Vehicle is not available")
        .augmentDescription("current_status=ON_TRIP")
)
```
