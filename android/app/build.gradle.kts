plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Package the exact same variable font, artwork and license as the Windows build.
val shared = layout.buildDirectory.dir("generated/celinium")
val repoRoot = rootProject.projectDir.parentFile
val nativeSync = repoRoot.resolve(".tools/sync-prebuild")
val buildSync by tasks.registering(Exec::class) {
    val script = rootProject.file("tools/build-sync.py")
    val core = repoRoot.resolve("sync-core")
    inputs.files(script, core.resolve("Cargo.toml"), core.resolve("Cargo.lock"))
    inputs.dir(core.resolve("src"))
    for (abi in listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")) {
        outputs.file(nativeSync.resolve("$abi/libcelinium_sync.so"))
    }
    workingDir(repoRoot)
    if (gradle.startParameter.isOffline) environment("CARGO_NET_OFFLINE", "true")
    val python = providers.environmentVariable("PYTHON").orNull
        ?: if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
    commandLine(python, script.absolutePath, "--out", nativeSync.absolutePath)
}
val sharedResources by tasks.registering(Sync::class) {
    into(shared)
    val repo = rootProject.projectDir.parentFile
    from(repo.resolve("ui/fonts/Chordweave-VF.ttf")) { into("res/font"); rename { "chordweave.ttf" } }
    from(repo.resolve("licenses/ChordWeave-OFL.txt")) { into("assets") }
    from(repo.resolve("src-tauri/icons/icon.png")) { into("res/drawable-nodpi"); rename { "celinium.png" } }
}

android {
    namespace = "com.celinium.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.celinium.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
        manifestPlaceholders["appLabel"] = "Celinium"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    flavorDimensions += "device"
    productFlavors {
        create("phone") { dimension = "device" }
        for (target in listOf("watch", "wear")) {
            create(target) {
                dimension = "device"
                applicationIdSuffix = ".$target"
                versionCode = 4
                versionName = "0.3.1"
                manifestPlaceholders["appLabel"] = "Celinium Watch"
            }
        }
    }
    for (target in listOf("watch", "wear")) {
        sourceSets[target].java.srcDir("src/wrist/java")
        sourceSets["androidTest" + target.replaceFirstChar { it.uppercase() }].java.srcDir("src/androidTestWrist/java")
    }
    sourceSets["main"].apply {
        res.srcDir(shared.map { it.dir("res") })
        assets.srcDir(shared.map { it.dir("assets") })
        jniLibs.srcDir(nativeSync)
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release { isMinifyEnabled = false }
    }
    packaging.resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
    androidResources.noCompress += "ttf"
}

tasks.named("preBuild") { dependsOn(sharedResources, buildSync) }

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    add("phoneImplementation", "androidx.compose.material3:material3")
    // The two wrist builds use Wear Material 3 Expressive, including on non-Wear Android.
    val wearCompose = "1.6.2"
    for (target in listOf("watch", "wear")) {
        add("${target}Implementation", "androidx.wear.compose:compose-foundation:$wearCompose")
        add("${target}Implementation", "androidx.wear.compose:compose-material3:$wearCompose")
    }
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(bom)
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
