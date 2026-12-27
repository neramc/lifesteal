plugins {
    java
    alias(libs.plugins.shadow)
    alias(libs.plugins.spotless)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencyLocking {
    lockAllConfigurations()
}

dependencies {
    // 서버가 제공하는 API이므로 JAR에 넣지 않는다. slf4j와 Adventure도 여기에 포함된다.
    compileOnly(libs.folia.api)
    implementation(libs.sqlite.jdbc) {
        exclude(group = "org.slf4j")
    }

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.folia.api)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.slf4j.simple)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 25
    options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial", "-Werror"))
}

tasks.withType<Test>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    systemProperty("org.slf4j.simpleLogger.defaultLogLevel", "error")
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    description = "SQLite 파일을 사용하지 않는 단위 테스트를 실행한다."
    useJUnitPlatform { excludeTags("sqlite") }
}

val sqliteTest by tasks.registering(Test::class) {
    description = "실제 SQLite 파일을 사용하는 통합 테스트를 실행한다."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("sqlite") }
}

tasks.check {
    dependsOn(sqliteTest)
}

tasks.processResources {
    val pluginVersion = project.version.toString()
    inputs.property("version", pluginVersion)
    filesMatching("plugin.yml") {
        expand("version" to pluginVersion)
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// 배포 산출물은 shadowJar 하나뿐이다.
tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveBaseName = "Lifesteal"
    archiveClassifier = ""
    // minimize()와 relocate()는 사용하지 않는다. sqlite-jdbc의 JNI 심볼과 네이티브 리소스가 깨진다.
    exclude("META-INF/maven/**", "META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
    from("LICENSE") { into("META-INF") }
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

spotless {
    java {
        target("src/*/java/**/*.java")
        palantirJavaFormat(libs.versions.palantir.java.format.get())
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        trimTrailingWhitespace()
        endWithNewline()
    }
    format("misc") {
        target("*.md", "docs/**/*.md", ".claude/**/*.md", ".github/**/*.yml", "src/main/resources/**/*.yml", "gradle/*.toml", "scripts/**/*.sh", "scripts/**/*.py")
        trimTrailingWhitespace()
        endWithNewline()
    }
}
