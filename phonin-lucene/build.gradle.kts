// Apache Lucene integration: Analyzer, TokenFilter, QueryBuilder, and runtime shadowed-Lucene
// classfile remapper for mods that relocate org.apache.lucene (e.g. AE2 / GuideME).
plugins {
    id("phonin.library")
}

// Lucene 10.x targets Java 21 (matching Minecraft 1.21+ / GuideME).
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}

dependencies {
    api(project(":phonin-core"))
    compileOnly(rootProject.libs.lucene.core)

    testImplementation(project(":phonin-mandarin"))
    testImplementation(project(":phonin-zhuyin"))
    testImplementation(rootProject.libs.lucene.core)
    testImplementation(rootProject.libs.lucene.analysis.common)
    testImplementation(rootProject.libs.lucene.queryparser)
    testImplementation(rootProject.libs.lucene.highlighter)
    testImplementation(rootProject.libs.junit.jupiter)
    testImplementation(rootProject.libs.assertj)
}

tasks.test {
    useJUnitPlatform()
}
