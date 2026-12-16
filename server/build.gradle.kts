plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ktor)
    alias(libs.plugins.sqldelight)
}

group = "com.bitdesal.tabala"
version = "1.0.0"
application {
    mainClass = "com.bitdesal.tabala.ApplicationKt"
}

ktor {
    fatJar {
        archiveFileName.set("server-all.jar")
    }
}

val flywayMigrationsDir = layout.buildDirectory.dir("generated/flyway")

sqldelight {
    databases {
        create("TabalaDatabase") {
            packageName = "com.bitdesal.tabala.db"
            dialect(libs.sqldelight.sqlite338Dialect)
            module(libs.sqldelight.sqliteJsonModule)
            // Schema is owned by the .sqm migrations; Flyway applies them at startup.
            deriveSchemaFromMigrations = true
            migrationOutputDirectory = flywayMigrationsDir.map { it.dir("db/migration") }
            migrationOutputFileFormat = ".sql"
        }
    }
}

sourceSets.main {
    resources.srcDir(flywayMigrationsDir)
}

tasks.processResources {
    dependsOn("generateMainTabalaDatabaseMigrations")
}

dependencies {
    api(project(":core"))
    implementation(libs.logback)
    implementation(libs.kotlinx.coroutinesCore)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.serverCore)
    implementation(libs.ktor.serverNetty)
    implementation(libs.ktor.serverContentNegotiation)
    implementation(libs.ktor.serializationKotlinxJson)
    implementation(libs.ktor.serverCors)
    implementation(libs.ktor.serverStatusPages)
    implementation(libs.ktor.serverCallLogging)
    implementation(libs.ktor.serverAuth)
    implementation(libs.ktor.serverAuthJwt)
    implementation(libs.auth0.javaJwt)
    implementation(libs.auth0.jwksRsa)
    implementation(libs.koin.ktor)
    implementation(libs.koin.logger.slf4j)
    implementation(libs.flyway.core)
    implementation(libs.sqlite.jdbc)
    implementation(libs.sqldelight.sqliteDriver)
    implementation(libs.twelvemonkeys.imageioWebp)
    testImplementation(libs.ktor.serverTestHost)
    testImplementation(libs.kotlin.testJunit)
    testImplementation(libs.kotlinx.coroutinesCore)
    testImplementation(libs.snakeyaml)
}
