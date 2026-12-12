plugins {
    id("com.android.application")
    id("kotlin-android")
    id("kotlin-parcelize")
    id("kotlin-kapt")
    id("com.apollographql.apollo3").version("3.1.0")
    id("com.mikepenz.aboutlibraries.plugin").version("10.0.1")
}

fun loadConfig(): HashMap<String, String> {
    val configs: HashMap<String, String> = HashMap()
    configs["GITHUB_CLIENT_ID"] = "473e333123519beadd63"
    configs["GITHUB_SECRET"] = "b2d158f949d3615078eaf570ff99eba81cfa1ff9"
    configs["IMGUR_CLIENT_ID"] = "5fced7f255e1dc9"
    configs["IMGUR_SECRET"] = "03025033403196a4b68b48f0738e67ef136ad64f"
    try {
        val inputFile = rootProject.file("app/secrets.properties")
        if (inputFile.exists()) {
            println("Secrets found!\nLoading FastHub-RE credentials...")
            inputFile.forEachLine {
                val data = it.split("=", limit = 2)
                if (data.size == 2) configs[data[0].trim()] = data[1].trim()
            }
        } else {
            println("Secrets not found!\nUsing demo credentials...")
        }
    } catch (e: Exception) {
        println("Secrets not found!\nUsing demo credentials...")
    }
    return configs
}

val config = loadConfig()

android {
    namespace = "com.fastaccess"
    compileSdk = 31
    buildToolsVersion = "31.0.0"
    defaultConfig {
        applicationId = "com.fastaccess.github.revival"
        minSdk = 25
        targetSdk = 31
        versionCode = 477
        versionName = "4.7.7"
        buildConfigField("String", "GITHUB_APP_ID", "\"com.fastaccess.github.revival\"")
        buildConfigField("String", "GITHUB_CLIENT_ID", "\"${config["GITHUB_CLIENT_ID"]}\"")
        buildConfigField("String", "GITHUB_SECRET", "\"${config["GITHUB_SECRET"]}\"")
        buildConfigField("String", "IMGUR_CLIENT_ID", "\"${config["IMGUR_CLIENT_ID"]}\"")
        buildConfigField("String", "IMGUR_SECRET", "\"${config["IMGUR_SECRET"]}\"")
        buildConfigField("String", "REST_URL", "\"https://api.github.com/\"")
        buildConfigField("String", "IMGUR_URL", "\"https://api.imgur.com/3/\"")
        buildConfigField("String", "GITHUB_STATUS_URL", "\"https://www.githubstatus.com/\"")
        buildConfigField("String", "GITHUB_STATUS_COMPONENTS_PATH", "\"api/v2/components.json\"")
        multiDexEnabled = true
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("app/keys_debug.jks")
        }
        create("release") {
            storeFile = rootProject.file("app/keys_release.jks")
            storePassword = config["PASSWORD"]
            keyPassword = config["PASSWORD"]
            keyAlias = config["KEY_ALIAS"]
        }
    }
    buildTypes {
        release {
            isShrinkResources = true
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android.txt"), "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    lint {
        htmlReport = true
        xmlReport = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    sourceSets {
        getByName("main") {
            res.srcDirs(
                "src/main/res/",
                "src/main/res/layouts/main_layouts",
                "src/main/res/layouts/row_layouts",
                "src/main/res/layouts/other_layouts",
                "src/main/res/translations"
            )
        }
    }
}

//kapt {
//    keepJavacAnnotationProcessors = true
//}

apollo {
    packageName.set("com.fastaccess.github")
//    generateKotlinModels.set(false)
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))

    // androidx
    implementation("androidx.appcompat:appcompat:1.4.2")
    implementation("androidx.fragment:fragment-ktx:1.5.0")
    implementation("com.google.android.material:material:1.6.1")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.recyclerview:recyclerview:1.2.1")
    implementation("androidx.legacy:legacy-preference-v14:1.0.0")
    implementation("androidx.browser:browser:1.4.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.core:core-splashscreen:1.0.0-rc01")

    // thirtyinch
    implementation("com.github.Grandcentrix.ThirtyInch:thirtyinch:v1.0.1")
    implementation("com.github.Grandcentrix.ThirtyInch:thirtyinch-rx2:v1.0.1")
    implementation("com.github.Grandcentrix.ThirtyInch:thirtyinch-kotlin:v1.0.1")
    implementation("com.github.Grandcentrix.ThirtyInch:thirtyinch-kotlin-coroutines:v1.0.1")

    // retrofit2
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.retrofit2:adapter-rxjava2:2.9.0")
    implementation("com.squareup.retrofit2:converter-scalars:2.9.0")

    // glide
    implementation("com.github.bumptech.glide:glide:4.13.1")

    // ShapedImageView
    implementation("cn.gavinliu:ShapedImageView:0.8.7")
//    implementation("io.woong.shapedimageview:shapedimageview:1.4.3")

    // bottom-navigation
    implementation("it.sephiroth.android.library.bottomnavigation:bottom-navigation:3.0.0")

    // rx2
    implementation("io.reactivex.rxjava2:rxjava:2.2.21")
    implementation("io.reactivex.rxjava2:rxandroid:2.1.1")

    // autodispose
//    implementation("com.uber.autodispose2:autodispose:2.1.1")
//    implementation("com.uber.autodispose2:autodispose-lifecycle:2.1.1")
//    implementation("com.ube
