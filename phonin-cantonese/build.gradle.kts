// Cantonese module: character data.
plugins {
    id("phonin.library")
}

dependencies {
    testImplementation(project(":phonin-core"))
    testImplementation(rootProject.libs.junit.jupiter)
    testImplementation(rootProject.libs.assertj)
}

tasks.test {
    useJUnitPlatform()
}

sourceSets {
    main {
        resources {
            srcDir(rootProject.file("phonin-data/src/main/resources"))
            include("phonin/raw/cantonese-char.tsv")
        }
    }
}
