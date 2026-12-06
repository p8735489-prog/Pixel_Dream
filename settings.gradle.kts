pluginManagement { repositories { maven { url = uri("https://maven.aliyun.com/repository/public") }; maven { url = uri("https://maven.aliyun.com/repository/google") }; google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { maven { url = uri("https://maven.aliyun.com/repository/public") }; maven { url = uri("https://maven.aliyun.com/repository/google") }; google(); mavenCentral() } }
rootProject.name = "InkRealm"
include(":app")
