rootProject.name = "PhonIn"

// phonin-core: immutable snapshot + hot-reloadable engine + fuzzy closure + concurrent searchers +
// zero-Lucene phonetic token graph SPI.
// phonin-data: resource-only module with shared test datasets and legal notices.
// phonin-<system>: per-language modules (character tables + keyboards / config presets).
// phonin-lucene: Apache Lucene Analyzer / TokenFilter / QueryBuilder + runtime shadowed-Lucene
// bridge (e.g. for AE2 / GuideME).
include(":phonin-data")
include(":phonin-mandarin")
include(":phonin-cantonese")
include(":phonin-zhuyin")
include(":phonin-japanese")
include(":phonin-korean")
include(":phonin-core")
include(":phonin-lucene")
