// Zhuyin/Bopomofo module: character data + Daqian keyboard layout.
plugins {
    id("phonin.library")
}

dependencies {
    api(project(":phonin-core"))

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
            include("phonin/raw/zhuyin-char.tsv")
        }
    }
}
