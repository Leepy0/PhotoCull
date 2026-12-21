import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

val versionProps = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
val appVersionName: String = versionProps.getProperty("versionName").trim()

// 0.1.0 -> 100, 1.2.3 -> 10203. 업데이트 비교는 versionCode 기준이라 버전 문자열만 올리면 된다.
val appVersionCode: Int = appVersionName.split(".").map { it.toInt() }.let { (major, minor, patch) ->
    require(minor < 100 && patch < 100) { "minor/patch must be < 100: $appVersionName" }
    major * 10000 + minor * 100 + patch
}

// 서명 키는 저장소에 두지 않는다. CI는 GitHub Secrets에서, 로컬은 환경변수로 받는다.
// 키가 없으면 디버그 키로 서명되며, 그 APK는 정식 설치본을 업데이트할 수 없다.
val releaseKeystore: String? = System.getenv("PHOTOCULL_KEYSTORE")?.takeIf { it.isNotBlank() && file(it).exists() }
val releaseKeyPassword: String? = System.getenv("PHOTOCULL_KEYSTORE_PASSWORD")

// 진단용 프로브 빌드(-Pprobe=1..4): 토스 악성 앱 탐지가 어느 권한에 반응하는지 확인하는 용도.
// 패키지 이름을 따로 줘서 원래 앱과 나란히 설치되고, src/probeN의 매니페스트로 권한만 다르게 한다.
// 정식 릴리스에는 쓰지 않는다(.github/workflows/probe.yml에서만 빌드).
// 프로브 5는 패키지 이름·앱 이름·권한을 원래 앱 그대로 두고 파일(해시)만 다르게 한다.
// 토스가 PhotoCull을 패키지 이름으로 올렸는지, APK 파일로 올렸는지 가르는 용도.
val probe: String? = (findProperty("probe") as String?)?.also {
    require(it in setOf("1", "2", "3", "4", "5", "6")) { "probe must be 1..6: $it" }
}
val probeKeepsIdentity: Boolean = probe == "5"
// 프로브 6은 패키지 이름만 바꾸고 앱 이름(PhotoCull)과 권한은 그대로 둔다.
// 토스 목록이 패키지 이름 기준인지 앱 이름 기준인지 가르는 용도.
val probeHasOverlay: Boolean = probe in setOf("1", "2", "3", "4")

android {
    namespace = "com.leepy0.photocull"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.leepy0.photocull"
        minSdk = 31
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        if (probe != null && !probeKeepsIdentity) applicationIdSuffix = ".probe$probe"
        // 프로브 5: 코드에 값 하나를 넣어 정식 릴리스 APK와 해시가 반드시 달라지게 한다.
        if (probeKeepsIdentity) buildConfigField("String", "PROBE_TAG", "\"probe5\"")

        buildConfigField("String", "UPDATE_REPO", "\"Leepy0/PhotoCull\"")
        buildConfigField("String", "UPDATE_ASSET", "\"PhotoCull.apk\"")
        buildConfigField("String", "UPDATE_MANIFEST", "\"PhotoCull.json\"")
        // release: 정식 키로 서명된 빌드(자동 업데이트 가능), local: 디버그 키 빌드.
        buildConfigField("String", "BUILD_CHANNEL", "\"${if (releaseKeystore != null) "release" else "local"}\"")
        buildConfigField("String", "GIT_SHA", "\"${System.getenv("GITHUB_SHA")?.take(7) ?: "local"}\"")
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = releaseKeyPassword
                keyAlias = System.getenv("PHOTOCULL_KEY_ALIAS") ?: "photocull"
                keyPassword = releaseKeyPassword
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        release {
            // APK 용량: R8 코드 축소 + 리소스 축소. 규칙은 proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    if (probeHasOverlay) {
        sourceSets.getByName("release") {
            manifest.srcFile("src/probe$probe/AndroidManifest.xml")
            res.srcDir("src/probe$probe/res")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxHeapSize = "2g" }
        }
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/LICENSE*", "/META-INF/NOTICE*")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.window.size)
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.exifinterface)
    implementation(libs.work.runtime.ktx)

    implementation(libs.coil.compose)
    implementation(libs.coil.video)
    implementation(libs.telephoto.zoomable.image.coil3)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}
