plugins {
    id("java")
    id("war")
    id("io.freefair.lombok") version "8.11"
    id("checkstyle")
    id("pmd")
    id("com.github.spotbugs") version "6.1.7"
}

group = "ru.ifmo.se"
version = "1.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

repositories {
    mavenCentral()
}

dependencies {
    providedCompile("jakarta.platform:jakarta.jakartaee-api:10.0.0")
    providedCompile("org.eclipse.persistence:eclipselink:4.0.4")
    providedCompile("org.infinispan:infinispan-core:16.0.13")
    providedCompile("org.infinispan:infinispan-component-annotations:16.0.13")
    providedCompile("org.postgresql:postgresql:42.7.14")
    providedCompile("com.fasterxml.jackson.core:jackson-databind:2.21.7")
    providedCompile("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:2.21.7")
    providedCompile("org.jboss.narayana.jts:narayana-jts-idlj:7.3.4.Final")
    implementation("org.apache.commons:commons-dbcp2:2.13.0")
    implementation("org.mindrot:jbcrypt:0.4")
    implementation("com.auth0:java-jwt:4.6.2")
    implementation("software.amazon.awssdk:s3:2.31.18") {
        exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
        exclude(group = "software.amazon.awssdk", module = "apache-client")
    }
    implementation("software.amazon.awssdk:url-connection-client:2.31.18")
}

tasks.withType<JavaCompile> {
    options.release.set(17)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror", "-parameters"))
}

checkstyle {
    toolVersion = "10.21.4"
    isIgnoreFailures = false
    maxWarnings = 0
    maxErrors = 0
    configFile = file("${projectDir}/config/checkstyle/checkstyle.xml")
}

tasks.withType<Checkstyle> {
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

pmd {
    toolVersion = "7.11.0"
    isIgnoreFailures = false
    isConsoleOutput = true
    ruleSets = listOf()
    ruleSetFiles = files("${projectDir}/config/pmd/pmd.xml")
}

tasks.withType<Pmd> {
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

spotbugs {
    ignoreFailures.set(false)
    effort.set(com.github.spotbugs.snom.Effort.MAX)
    reportLevel.set(com.github.spotbugs.snom.Confidence.LOW)
    excludeFilter.set(file("${projectDir}/config/spotbugs/spotbugs-exclude.xml"))
}

tasks.withType<com.github.spotbugs.snom.SpotBugsTask> {
    reports.create("html") {
        required.set(true)
    }
    reports.create("xml") {
        required.set(true)
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.war {
    archiveFileName.set("backend.war")
}
