plugins {
    `java-library`
    `maven-publish`
}

val modVersion: String = Regex("""(?m)^mod\.version\s*=\s*"([^"]+)"""")
    .find(rootProject.file("stonecutter.properties.toml").readText())
    ?.groupValues?.get(1)
    ?: error("Could not read mod.version from stonecutter.properties.toml")

group = "com.macuguita"
version = modVersion
base.archivesName = "npcasm"

repositories {
    mavenCentral()
}

dependencies {
    compileOnly("org.jspecify:jspecify:1.0.0")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
    testCompileOnly("org.jspecify:jspecify:1.0.0")
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17

    toolchain {
        vendor = JvmVendorSpec.ADOPTIUM
        languageVersion = JavaLanguageVersion.of(17)
    }
}

tasks {
    jar {
        manifest {
            attributes("Automatic-Module-Name" to "com.macuguita.npcasm")
        }
        val licenseName = "NPC_Assembler_LICENSE.md"
        from(rootProject.file("LICENSE.md")) { rename { licenseName } }
    }

    withType<Test>().configureEach {
        useJUnitPlatform()
    }
}

publishing {
    publications {
        register<MavenPublication>("maven") {
            groupId = project.group.toString()
            artifactId = "npcasm"
            from(components["java"])
        }
    }
}
