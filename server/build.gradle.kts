plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
    application
}

group = "delivery"
version = "1.0.0"
repositories { mavenCentral() }

val ktor = "3.6.2"
dependencies {
    implementation("io.ktor:ktor-server-netty-jvm:$ktor")
    implementation("io.ktor:ktor-server-content-negotiation-jvm:$ktor")
    implementation("io.ktor:ktor-serialization-kotlinx-json-jvm:$ktor")
    implementation("io.ktor:ktor-server-auth-jwt-jvm:$ktor")
    implementation("io.ktor:ktor-server-websockets-jvm:$ktor")
    implementation("io.ktor:ktor-server-status-pages-jvm:$ktor")
    implementation("io.ktor:ktor-server-call-logging-jvm:$ktor")
    implementation("io.ktor:ktor-server-metrics-micrometer-jvm:$ktor")
    implementation("io.micrometer:micrometer-registry-prometheus:1.16.1")
    implementation("com.auth0:java-jwt:4.6.2")
    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.postgresql:postgresql:42.7.15")
    implementation("org.flywaydb:flyway-core:13.14.0")
    implementation("org.flywaydb:flyway-database-postgresql:13.14.0")
    implementation("io.minio:minio:9.0.4")
    implementation("ch.qos.logback:logback-classic:1.5.21")
    testImplementation(kotlin("test"))
    testImplementation("io.ktor:ktor-server-test-host-jvm:$ktor")
    testImplementation("io.ktor:ktor-client-content-negotiation-jvm:$ktor")
    testImplementation("org.testcontainers:postgresql:1.21.4")
}

kotlin { jvmToolchain(21) }
application { mainClass.set("delivery.MainKt") }
tasks.test { useJUnitPlatform() }
