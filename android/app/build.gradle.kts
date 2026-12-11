import java.net.URI
plugins {
    id("org.jetbrains.kotlin.kapt") version "1.9.24"
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.24"
    id("com.android.application") version "8.5.2"
    id("org.jetbrains.kotlin.android") version "1.9.24"
}

android {
    namespace = "dev.pulse.app"
    compileSdk = 34
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        applicationId = "dev.pulse.app"
        minSdk = 26
        targetSdk = 34
        versionCode = providers.gradleProperty("pulseVersionCode").orNull?.toInt()?.also {
            require(it in 1..2_100_000_000)
        } ?: 1
        versionName = providers.gradleProperty("pulseVersionName").orNull ?: "0.1"
    }
    buildFeatures { compose = true; buildConfig = true }
    val backend = providers.gradleProperty("pulseBackendUrl").orNull
    fun urlField(url: String): String {
        val uri = URI(url)
        require(uri.scheme in setOf("https","http") && uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null)
        return "\"" + url.trimEnd('/') + "/\""
    }
    buildTypes {
        debug { buildConfigField("String","BACKEND_URL",urlField(backend ?: "http://10.0.2.2:8000")) }
        release { buildConfigField("String","BACKEND_URL",urlField(backend?.takeIf { it.startsWith("https://") } ?: "https://localhost")) }
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.compose.material:material")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.1")
    testImplementation("junit:junit:4.13.2")
}

tasks.withType<Test>().configureEach {
    testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
}
