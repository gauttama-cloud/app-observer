import org.gradle.api.logging.LogLevel

plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    application
}

group = "ru.gauttama.appobserver"
version = "0.1.0-skeleton"

application {
    mainClass.set("ru.gauttama.appobserver.server.ApplicationKt")
}

repositories {
    mavenCentral()
}

val ktorVersion = "2.3.12"
val exposedVersion = "0.56.0"
val hikariVersion = "5.1.0"
val postgresqlVersion = "42.7.4"
val logbackVersion = "1.5.12"
val junitVersion = "5.11.3"

dependencies {
    implementation("io.ktor:ktor-server-core-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-netty-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation-jvm:$ktorVersion")
    implementation("io.ktor:ktor-serialization-kotlinx-json-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-call-logging-jvm:$ktorVersion")

    implementation("io.ktor:ktor-client-core-jvm:$ktorVersion")
    implementation("io.ktor:ktor-client-cio-jvm:$ktorVersion")
    implementation("io.ktor:ktor-client-content-negotiation-jvm:$ktorVersion")

    implementation("org.jetbrains.exposed:exposed-core:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-dao:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-jdbc:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-java-time:$exposedVersion")

    implementation("com.zaxxer:HikariCP:$hikariVersion")
    implementation("org.postgresql:postgresql:$postgresqlVersion")
    implementation("com.typesafe:config:1.4.3")
    implementation("ch.qos.logback:logback-classic:$logbackVersion")

    // AO-3: QR для страницы загрузки; SMTP только через env
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.eclipse.angus:angus-mail:2.0.3")

    // AO-26: bcrypt для ADMIN_PASSWORD_HASH (пароль Ilia задаёт сам при деплое)
    implementation("at.favre.lib:bcrypt:0.10.2")

    testImplementation("io.ktor:ktor-server-tests-jvm:$ktorVersion")
    testImplementation("io.ktor:ktor-client-content-negotiation-jvm:$ktorVersion")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("org.junit.jupiter:junit-jupiter:$junitVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("com.h2database:h2:2.3.232")
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnitPlatform()
}

/** AO-26: хэш пароля со stdin → stdout (только bcrypt). См. scripts/set-admin-password.sh */
tasks.register<JavaExec>("setAdminPasswordHash") {
    group = "security"
    description = "Read password from stdin, print bcrypt hash to stdout"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("ru.gauttama.appobserver.server.cli.SetAdminPasswordMainKt")
    standardInput = System.`in`
    // Не засоряем stdout прогрессом Gradle — вызывающий скрипт ждёт только хэш.
    logging.captureStandardOutput(LogLevel.ERROR)
}

tasks.named<Jar>("jar") {
    manifest {
        attributes["Main-Class"] = "ru.gauttama.appobserver.server.ApplicationKt"
    }
}
