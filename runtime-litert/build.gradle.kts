plugins {
    id("com.android.library")
    kotlin("android")
}
android {
    namespace = "nox.runtime"
    compileSdk = 36
    defaultConfig { minSdk = 31 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(project(":core-agent"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.1")
}
