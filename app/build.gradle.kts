plugins {
    id("com.android.application") version "9.1.1"
}

android {
    namespace = "com.reoxlab.linuxtlan"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.reoxlab.linuxtlan"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.activity:activity:1.10.1")
    implementation("androidx.core:core-ktx:1.13.0")
    implementation("androidx.work:work-runtime:2.10.1")
    // Pruebas de Actualizaciones: org.json real en la JVM (el android.jar
    // de las pruebas unitarias trae solo stubs de org.json).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
