plugins {
    java
    application
    id("com.gradleup.shadow") version "9.6.1"
}

group = "dev.andrewd1.vfgui"
version = "1.0.0"

repositories {
    mavenCentral()
}

val vineflowerVersion = "1.12.0"

dependencies {
    implementation("org.vineflower:vineflower:$vineflowerVersion")
    implementation("com.formdev:flatlaf:3.8")
    implementation("com.fifesoft:rsyntaxtextarea:3.6.0")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    // Built with whatever JDK runs Gradle, targeting Java 21 bytecode.
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
}

tasks.processResources {
    val props = mapOf("version" to project.version.toString(), "vineflower" to vineflowerVersion)
    inputs.properties(props)
    filesMatching("**/version.properties") { expand(props) }
}

application {
    mainClass = "dev.andrewd1.vfgui.Main"
}

tasks.shadowJar {
    archiveFileName = "vineflower-gui.jar"
    mergeServiceFiles()
}

tasks.test {
    useJUnitPlatform()
}
