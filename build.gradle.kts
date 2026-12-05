plugins {
    kotlin("jvm") version "1.9.25"
    kotlin("plugin.serialization") version "1.9.25"
    id("org.jlleitschuh.gradle.ktlint") version "12.1.1"
    `java-library`
    `maven-publish`
}

group = "tz.co.paysafe"
version = "0.1.0"
description = "Official Kotlin SDK for the PaySafe payments API"

repositories {
    mavenCentral()
}

dependencies {
    api("com.squareup.okhttp3:okhttp:4.12.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(17)
    explicitApi()
}

java {
    withSourcesJar()
    withJavadocJar()
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        allWarningsAsErrors.set(true)
        freeCompilerArgs.add("-opt-in=kotlinx.serialization.ExperimentalSerializationApi")
    }
}

tasks.test {
    useJUnitPlatform()
    // The sandbox suite depends on the environment, so cached results are not reused when a key is set.
    outputs.upToDateWhen { System.getenv("PAYSAFE_SECRET_KEY").isNullOrEmpty() }
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            pom {
                name.set("PaySafe Kotlin SDK")
                description.set(project.description)
                url.set("https://paysafe.co.tz/docs")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                developers {
                    developer {
                        name.set("PaySafe")
                        url.set("https://paysafe.co.tz")
                    }
                }
                scm {
                    url.set("https://github.com/AmDev255/paysafe-kotlin")
                    connection.set("scm:git:https://github.com/AmDev255/paysafe-kotlin.git")
                }
            }
        }
    }
}

tasks.register("printTestClasspath") {
    doLast { println(sourceSets["test"].runtimeClasspath.asPath) }
}
