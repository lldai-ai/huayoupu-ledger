// 2026-11-27: Maven Central 对 GitHub 共享 runner 限流 429（run #3 失败原因），
// 在 mavenCentral() 之前先走 Google 的中央仓库镜像，绕开限流；mavenCentral() 留作后备。
pluginManagement { repositories { google(); maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }; mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }; mavenCentral() }
}
rootProject.name = "HuimingLedger"
include(":app", ":core", ":paddle-ocr-sdk")
project(":paddle-ocr-sdk").projectDir = file(".tools/ocr-ab/sdk")
