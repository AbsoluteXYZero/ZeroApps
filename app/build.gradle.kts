import java.util.Properties

plugins {
    id("com.android.application")
}

// keystore.properties (gitignored) holds storeFile, storePassword, keyAlias and keyPassword.
// Without it, the release build is left unsigned.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties()
if (keystoreFile.exists()) {
    keystoreFile.inputStream().use { keystore.load(it) }
}

android {
    namespace = "zeroapps.zerolabs.fyi"
    compileSdk = 36

    defaultConfig {
        applicationId = "zeroapps.zerolabs.fyi"
        minSdk = 31
        // Do not raise this. At targetSdk 26 and above, Android stops sending the implicit PACKAGE_ADDED /
        // PACKAGE_REPLACED / PACKAGE_REMOVED broadcasts to manifest receivers, and install detection stops.
        //noinspection ExpiredTargetSdkVersion
        targetSdk = 25
        versionCode = 2
        versionName = "1.1"
    }

    signingConfigs {
        create("release") {
            if (keystoreFile.exists()) {
                storeFile = file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    packaging {
        resources.excludes += listOf("kotlin/**", "META-INF/*.kotlin_module", "META-INF/*.version", "DebugProbesKt.bin")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (keystoreFile.exists()) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // lintVitalRelease treats an expired targetSdk as fatal and stops the build.
    lint {
        disable += "ExpiredTargetSdkVersion"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Android has org.json built in, but the unit tests run on the JVM and need a real implementation.
    testImplementation("org.json:json:20240303")
}
