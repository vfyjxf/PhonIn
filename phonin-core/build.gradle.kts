// Shadow 8.3.x keeps the historical com.github.jengelman class packages (relocated upstream only
// since 9.x); the maintained coordinate / plugin id is com.gradleup.shadow.
import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

// The matching engine and the PhonIn entry point. Exposes the public API and the data loader;
// phonin-core itself does not pull any language data, so consumers pick the :phonin-<system>
// modules they need and pass them in explicitly.
plugins {
    id("phonin.library")
    alias(libs.plugins.shadow)
}

// Shadowed / fat-jar variant: bundles phonin-core with its runtime dependencies and relocates
// fastutil so consumers are not exposed to the original package.

tasks.withType<ShadowJar>().configureEach {
    // Use a separate artifactId, not a classifier, to distinguish the shadow variant.
    archiveBaseName.set("${project.name}-all")
    archiveClassifier.set("")
    // Relocate all fastutil classes into a private namespace to avoid classpath conflicts.
    relocate("it.unimi.dsi.fastutil", "dev.vfyjxf.phonin.shadow.fastutil")
    // Strip unused classes from the bundled dependencies, keeping only reachable fastutil types.
    minimize()
}

// Publish the shadow jar as a standalone '-all' artifact. The publication is deliberately NOT
// wired to the java component: a fat jar carries no transitive dependencies, and a second
// component-backed publication with different coordinates breaks sibling modules' Gradle module
// metadata generation (shadow 8.3.x). Instead the shadowRuntimeElements variant is skipped on the
// java component below, and this POM-only publication owns the '-all' artifact.
afterEvaluate {
    val shadowRuntimeElements = configurations.findByName("shadowRuntimeElements")
    if (shadowRuntimeElements != null) {
        val adhoc = components["java"] as org.gradle.api.component.AdhocComponentWithVariants
        adhoc.withVariantsFromConfiguration(shadowRuntimeElements) {
            skip()
        }
    }
}

publishing {
    publications {
        create<MavenPublication>("shadow") {
            artifactId = "${project.name}-all"
            artifact(tasks.named("shadowJar"))
        }
    }
}

dependencies {
    implementation(rootProject.libs.fastutil)

    // Core tests exercise Mandarin (shuangpin), Zhuyin (Daqian), and Korean keyboards, plus all five datasets.
    testImplementation(project(":phonin-mandarin"))
    testImplementation(project(":phonin-zhuyin"))
    testImplementation(project(":phonin-korean"))
    testRuntimeOnly(project(":phonin-cantonese"))
    testRuntimeOnly(project(":phonin-japanese"))

    testImplementation(rootProject.libs.junit.jupiter)
    testImplementation(rootProject.libs.assertj)
    testImplementation(rootProject.libs.jackson.databind)
}

sourceSets {
    test {
        resources {
            srcDir(rootProject.file("phonin-data/src/main/resources"))
            include("phonin/fuzzy/**")
            include("phonin/polyphone/**")
            include("phonin/regression/**")
        }
    }
}

tasks.test {
    useJUnitPlatform()
    // The full case corpus is ~2.15M cases. Default to a 1% sample for fast `./gradlew test`;
    // run the full suite with `-Dphonin.case.sample=1.0` (or PHONIN_CASE_SAMPLE=1.0 env var).
    val sample = (System.getProperty("phonin.case.sample")
            ?: System.getenv("PHONIN_CASE_SAMPLE") ?: "0.01").toDoubleOrNull() ?: 0.01
    systemProperty("phonin.case.sample", sample.toString())
    // The generated corpus is gitignored and huge (~860MB): stream it from the source dir
    // instead of copying it through processTestResources. Absent -> CaseRunnerTest skips it.
    classpath += files(rootProject.file("phonin-data/src/main/resources"))
    // Allow the JSONL case streaming test enough memory.
    jvmArgs("-Xmx4g")
}
