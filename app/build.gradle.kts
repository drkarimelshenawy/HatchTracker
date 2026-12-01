plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val pilotRequested = providers.gradleProperty("hatchtrackerAppCorePilot").orNull == "true"
val accountsRegistry = providers.gradleProperty("hatchtrackerAccountsRegistry").orNull == "true"
require(!accountsRegistry || pilotRequested) { "Account registry requires the configured AppCore pilot" }
if (pilotRequested) {
    val config = file("google-services.json")
    require(config.isFile) { "HatchTracker Android Firebase configuration is required for the AppCore pilot" }
    val json = groovy.json.JsonSlurper().parse(config) as Map<*, *>
    val project = json["project_info"] as? Map<*, *>
    val clients = json["client"] as? List<*>
    require(project?.get("project_id") == "appcore-2026" && clients.orEmpty().any { entry ->
        val info = (entry as? Map<*, *>)?.get("client_info") as? Map<*, *>
        val androidInfo = info?.get("android_client_info") as? Map<*, *>
        androidInfo?.get("package_name") == "com.hatchtracker.app"
    }) { "Firebase configuration must belong to AppCore and HatchTracker Android" }
    apply(plugin = "com.google.gms.google-services")
}
android {
    namespace = "com.hatchtracker.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.hatchtracker.app"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("boolean", "APPCORE_PILOT", pilotRequested.toString())
        buildConfigField("boolean", "ACCOUNTS_REGISTRY", accountsRegistry.toString())
    }
    testOptions { unitTests.all { it.systemProperty("hatchtracker.qa.samples", layout.buildDirectory.dir("qa-samples").get().asFile.absolutePath) } }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-messaging")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
