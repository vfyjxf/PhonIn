// Zhuyin/Bopomofo module: character data + Daqian keyboard layout.
plugins {
    id("phonin.library")
}

dependencies {
    api(project(":phonin-core"))
}

sourceSets {
    main {
        resources {
            srcDir(rootProject.file("phonin-data/src/main/resources"))
            include("phonin/raw/zhuyin-char.tsv")
        }
    }
}
