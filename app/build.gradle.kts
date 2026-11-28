import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
    alias(libs.plugins.jetbrains.kotlin.plugin.serialization)
    jacoco
}

android {
    namespace = "com.combustiblelemonlabs.bioshot"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt())
    }

    defaultConfig {
        applicationId = "com.combustiblelemonlabs.bioshot"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        buildConfigField("int", "COMPILE_SDK", libs.versions.compileSdk.get())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            enableUnitTestCoverage = true
        }
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric requires opened JDK internals on Java 17+; the test JVM is JDK 27 here.
            it.jvmArgs(
                "--enable-native-access=ALL-UNNAMED",
                "--add-opens=java.base/java.lang=ALL-UNNAMED",
                "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
                "--add-opens=java.base/java.util=ALL-UNNAMED",
                "--add-opens=java.base/java.io=ALL-UNNAMED",
                "--add-opens=java.base/java.net=ALL-UNNAMED",
                "--add-opens=java.base/java.nio=ALL-UNNAMED",
                "--add-opens=java.base/java.security=ALL-UNNAMED",
                "--add-opens=java.base/java.text=ALL-UNNAMED",
                "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
                "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
            )
        }
    }
    lint {
        disable += listOf("GradleDependency", "NewerVersionAvailable", "AutoboxingStateCreation")
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.accompanist.permissions)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.compose.adaptive)
    implementation(libs.androidx.compose.adaptive.layout)
    implementation(libs.androidx.compose.adaptive.navigation3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.coil.compose)
    implementation(libs.converter.moshi)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.logging.interceptor)
    implementation(libs.moshi.kotlin)
    implementation(libs.okhttp)
    implementation(libs.play.services.location)
    implementation(libs.retrofit)
    implementation(libs.androidx.work.runtime.ktx)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.work.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    "ksp"(libs.androidx.room.compiler)
    "ksp"(libs.moshi.kotlin.codegen)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Robolectric must run on the same SDK the app compiles against. The properties
// file is regenerated from the version catalog at configuration time, so bumping
// compileSdk updates the Robolectric runtime too. No task output means no implicit
// dependency or configuration-cache problem with the test resource tasks.
val robolectricPropertiesDir = layout.buildDirectory.dir("generated/robolectric/resources").get().asFile
robolectricPropertiesDir.mkdirs()
File(robolectricPropertiesDir, "robolectric.properties")
    .writeText("sdk=${libs.versions.compileSdk.get()}\n")
android.sourceSets.getByName("test").resources.srcDir(robolectricPropertiesDir)

tasks.withType<Test> {
    configure<JacocoTaskExtension> {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}

val jacocoFileFilter = listOf(
    "**/R.class",
    "**/R$*.class",
    "**/BuildConfig.*",
    "**/Manifest*.*",
    "**/*Test*.*",
    "android/**/*.*"
)

// AGP 9 emits Kotlin classes under built_in_kotlinc; older AGP used tmp/kotlin-classes.
// Include both so the coverage gate cannot silently measure an empty set.
val jacocoKotlinTrees = listOf(
    fileTree("${project.layout.buildDirectory.get()}/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes") {
        exclude(jacocoFileFilter)
    },
    fileTree("${project.layout.buildDirectory.get()}/tmp/kotlin-classes/debug") {
        exclude(jacocoFileFilter)
    }
)
val jacocoJavaTree = fileTree("${project.layout.buildDirectory.get()}/intermediates/javac/debug/classes") {
    exclude(jacocoFileFilter)
}
val jacocoMainSrc = "${project.projectDir}/src/main/java"
val jacocoExecutionData = fileTree(project.layout.buildDirectory.get()) {
    include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec", "jacoco/*.exec")
}

tasks.register<JacocoReport>("jacocoTestReport") {
    dependsOn("testDebugUnitTest")
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
    classDirectories.setFrom(files(jacocoKotlinTrees, jacocoJavaTree))
    sourceDirectories.setFrom(files(jacocoMainSrc))
    executionData.setFrom(jacocoExecutionData)
}

// The gate covers feature/ and ui/ too: those were the layers that kept regressing.
// Check the generated XML directly: JacocoCoverageVerification reported 0.0 with a
// populated report under AGP 9, which would make the gate vacuous.
val coverageReportFile = file("${project.layout.buildDirectory.get()}/reports/jacoco/jacocoTestReport/jacocoTestReport.xml")
tasks.register("verifyCoverage") {
    dependsOn("jacocoTestReport")
    val reportFile = coverageReportFile
    doLast {
        val xml = reportFile.readText()
        // Class/package counters come first; the bundle total is the last one.
        val counter = Regex("""<counter type="INSTRUCTION" missed="(\d+)" covered="(\d+)"/>""")
            .findAll(xml).lastOrNull()
            ?: throw GradleException("No instruction coverage counter in ${reportFile}; coverage gate cannot be evaluated")
        val missed = counter.groupValues[1].toLong()
        val covered = counter.groupValues[2].toLong()
        val total = missed + covered
        if (total == 0L) throw GradleException("Coverage measured zero classes; gate is vacuous")
        val ratio = covered.toDouble() / total.toDouble()
        val floor = 0.15
        println("Instruction coverage: ${String.format("%.1f%%", ratio * 100)} (floor ${String.format("%.0f%%", floor * 100)})")
        if (ratio < floor) {
            throw GradleException("Instruction coverage ${ratio * 100}% is below the ${floor * 100}% floor")
        }
    }
}
