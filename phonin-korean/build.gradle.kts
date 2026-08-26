// Korean module: character data + 2-bulsik / choseong keyboard presets.
plugins {
    id("phonin.library")
}

dependencies {
    api(project(":phonin-core"))

    testImplementation(rootProject.libs.junit.jupiter)
    testImplementation(rootProject.libs.assertj)
    // KoreanKeyboardTest exercises MULTI routing over ByBlockRouter.byBlock(mandarin), whose
    // lazy data load needs the Mandarin dataset on the test runtime classpath.
    testRuntimeOnly(project(":phonin-mandarin"))
}

tasks.test {
    useJUnitPlatform()
}

sourceSets {
    main {
        resources {
            srcDir(rootProject.file("phonin-data/src/main/resources"))
            include("phonin/raw/korean-char.tsv")
        }
    }
}
