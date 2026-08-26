plugins {
    id("phonin.library")
    id("me.champeau.jmh") version "0.7.3"
}

// Manual profiling probes (HeatProbe et al.) live in the probe source set; declare it before the
// dependency block so its configurations exist by then.
sourceSets {
    create("probe") {
        java.srcDir("src/probe/java")
    }
}

dependencies {
    implementation(project(":phonin-core"))

    runtimeOnly(project(":phonin-mandarin"))
    runtimeOnly(project(":phonin-cantonese"))
    runtimeOnly(project(":phonin-zhuyin"))
    runtimeOnly(project(":phonin-japanese"))
    runtimeOnly(project(":phonin-korean"))

    "probeImplementation"(project(":phonin-core"))
    "probeImplementation"(rootProject.libs.junit.jupiter)
    "probeImplementation"(project(":phonin-mandarin"))
    "probeRuntimeOnly"(project(":phonin-korean"))
}

jmh {
    warmupIterations.set(3)
    iterations.set(5)
    fork.set(1)
    profilers.add("gc")
    timeOnIteration.set("5s")
    benchmarkMode.set(listOf("avgt"))
    timeUnit.set("us")
}

// PerfBenchmarkTest is a gated JUnit survey (not an assertion test) — wire the probe source set as
// this module's test suite so `:benchmark:test` runs it under the bench flag.
tasks.test {
    useJUnitPlatform()
    testClassesDirs = sourceSets["probe"].output.classesDirs
    classpath = sourceSets["probe"].runtimeClasspath
    // Bridge the perf-survey flag (the survey skips itself unless set).
    systemProperty("phonin.bench", System.getProperty("phonin.bench", "false"))
    jvmArgs("-Xmx4g")
}

// Run one manual probe, e.g.: ./gradlew :benchmark:heatProbe
// (JProfiler attaches to the launched JVM; see the probe class javadoc.)
fun probeTask(name: String, mainClassFqn: String) =
        tasks.register<JavaExec>(name) {
            group = "phonin"
            description = "Run the manual profiling probe $mainClassFqn."
            classpath = sourceSets["probe"].runtimeClasspath
            mainClass.set(mainClassFqn)
        }

probeTask("heatProbe", "dev.vfyjxf.phonin.probe.HeatProbe")
probeTask("mixedHeatProbe", "dev.vfyjxf.phonin.probe.MixedHeatProbe")
probeTask("capabilityProbe", "dev.vfyjxf.phonin.probe.CapabilityProbe")

// HeapProbe blocks forever; run it in the background when profiling manually.
tasks.register<JavaExec>("heapProbe") {
    group = "phonin"
    description = "Run HeapProbe (blocks forever; attach a heap dumper)."
    classpath = sourceSets["probe"].runtimeClasspath
    mainClass.set("dev.vfyjxf.phonin.probe.HeapProbe")
}

// Emit the probe runtime classpath to a file so HeapProbe can be run directly with `java -cp`
// (for JProfiler heap analysis): ./gradlew :benchmark:printProbeClasspath
tasks.register("printProbeClasspath") {
    doLast {
        val cp = sourceSets["probe"].runtimeClasspath.asPath
        file("build/probe.classpath").writeText(cp)
        println("wrote build/probe.classpath")
    }
}
