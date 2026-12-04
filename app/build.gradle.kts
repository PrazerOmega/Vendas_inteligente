import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

// Chave de assinatura própria, configurada em keystore.properties (fora do git).
// Sem esse arquivo, a release cai na chave de debug da máquina, que muda de um PC para outro.
val assinatura = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "br.com.vendasinteligentes"
    compileSdk = 34

    defaultConfig {
        applicationId = "br.com.vendasinteligentes"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        // O app é só em português: não empacota as traduções das bibliotecas
        resourceConfigurations += listOf("pt")
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (!assinatura.isEmpty) {
            create("release") {
                storeFile = file(assinatura.getProperty("storeFile"))
                storePassword = assinatura.getProperty("storePassword")
                keyAlias = assinatura.getProperty("keyAlias")
                keyPassword = assinatura.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8: remove código e recursos não usados e otimiza o resto (APK menor e mais rápido)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // A chave tem que ser sempre a mesma que já está nos celulares: com outra, o Android
            // recusa a atualização e a única saída seria desinstalar (o que apaga os dados).
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.11"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests {
            // Necessário para os testes de integração do Room com Robolectric.
            isIncludeAndroidResources = true
        }
    }
}

ksp {
    // Esquemas exportados permitem escrever e testar migrações futuras.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.04.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")

    // Geração da imagem do QR code Pix (somente o núcleo, sem câmera/leitor)
    implementation("com.google.zxing:core:3.5.3")

    // Leitura de texto da foto do cupom (ML Kit, roda no aparelho; o modelo vem pelo Google Play Services)
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.0")
    ksp("androidx.room:room-compiler:$roomVersion")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation("androidx.test:core-ktx:1.5.0")
}
