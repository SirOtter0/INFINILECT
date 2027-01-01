// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import com.android.build.api.artifact.SingleArtifact
plugins {
    id("com.android.application")
    kotlin("plugin.compose")
}
// Verification must not need any developer or debug signing identity.
val unsignedDebug = providers.gradleProperty("infinilect.unsignedDebug").orNull == "true"
android {
    if (unsignedDebug) buildTypes.getByName("debug").signingConfig = null
    namespace = "org.infinilect.app"
    compileSdk = 37
    defaultConfig {
        applicationId = "org.infinilect.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 10
        versionName = project.version.toString()
    }
    buildFeatures { compose = true }
    // Debug uses the upstream prebuilt path library unchanged; no native build/NDK.
    packaging { jniLibs.keepDebugSymbols.add("**/libandroidx.graphics.path.so") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
dependencies {
    implementation(project(":app"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.12.1")
    // The manifest directly references this provider to disable automatic font
    // initialization; use the same official stable version at compile/runtime.
    implementation("androidx.startup:startup-runtime:1.2.0")
}

/** All current variants are metadata-only updaters. No remote key/release or Gradle
 * property may silently turn one into a distribution installer. Guard the merged
 * artifact so transitive manifests are covered too, rather than grepping source XML. */
abstract class VerifyUpdaterManifest : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifestFile: RegularFileProperty
    @get:Input abstract val variantName: Property<String>
    @get:OutputFile abstract val reportFile: RegularFileProperty

    @TaskAction fun verify() {
        manifestFile.get().asFile.inputStream().use { validate(it) }
        reportFile.get().asFile.apply { parentFile.mkdirs(); writeText("PASS: ${variantName.get()}; no installation permission; receiver non-exported\n") }
    }
    companion object {
        fun validate(input: java.io.InputStream) {
            val factory=DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware=true
                setFeature("http://apache.org/xml/features/disallow-doctype-decl",true)
                setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"")
                setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"")
            }
            val manifest=factory.newDocumentBuilder().parse(input).documentElement
            val ns="http://schemas.android.com/apk/res/android"
            check(manifest.tagName=="manifest" && manifest.getAttribute("package")=="org.infinilect.app") { "Unexpected application identity" }
            val nodes=manifest.getElementsByTagName("*")
            val elements=(0 until nodes.length).map {nodes.item(it) as org.w3c.dom.Element}
            val permissions=elements.filter {it.tagName.startsWith("uses-permission")}.map {it.getAttributeNS(ns,"name")}.toSet()
            check(permissions==setOf("android.permission.INTERNET","android.permission.ACCESS_NETWORK_STATE","org.infinilect.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")) { "Unexpected permissions in metadata-only variant" }
            val receivers=elements.filter {it.tagName=="receiver" && it.getAttributeNS(ns,"name")=="org.infinilect.app.updates.UpdateInstallReceiver"}
            check(receivers.size==1 && receivers.single().getAttributeNS(ns,"exported")=="false") { "Update receiver must be explicitly non-exported" }
            check(receivers.single().getElementsByTagName("intent-filter").length==0) { "Update callback must remain explicit" }
        }
    }
}

val testUpdaterManifestPolicy=tasks.register("testUpdaterManifestPolicy") {
    group="verification"
    description="Exercise updater manifest policy with safe and hostile synthetic manifests."
    doLast {
        val good="""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.infinilect.app">
            <uses-permission android:name="android.permission.INTERNET"/>
            <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE"/>
            <uses-permission android:name="org.infinilect.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"/>
            <application><receiver android:name="org.infinilect.app.updates.UpdateInstallReceiver" android:exported="false"/></application></manifest>"""
        fun verify(xml: String)=VerifyUpdaterManifest.validate(xml.byteInputStream())
        verify(good)
        val bad=listOf(
            good.replace("<application>","<uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\"/><application>"),
            good.replace("<application>","<uses-permission-sdk-23 android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\"/><application>"),
            good.replace("<application>","<uses-permission android:name=\"android.permission.INSTALL_PACKAGES\"/><application>"),
            good.replace("android:exported=\"false\"","android:exported=\"true\""),
            good.replace(" android:exported=\"false\"",""),
            good.replace("org.infinilect.app.updates.UpdateInstallReceiver","other.Receiver"),
            good.replace("package=\"org.infinilect.app\"","package=\"other.app\"")
        )
        bad.forEach {xml -> check(runCatching {verify(xml)}.isFailure) {"Unsafe synthetic manifest was accepted"} }
        logger.lifecycle("Updater manifest policy: 8 synthetic cases passed")
    }
}

androidComponents.onVariants { variant ->
    val suffix=variant.name.replaceFirstChar {it.uppercaseChar()}
    val verification=tasks.register<VerifyUpdaterManifest>("verify${suffix}UpdaterManifest") {
        group="verification"
        description="Verify installation permissions and receiver in the final ${variant.name} merged manifest."
        manifestFile.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        variantName.set(variant.name)
        reportFile.set(layout.buildDirectory.file("reports/updater-manifests/${variant.name}.txt"))
    }
    tasks.matching {it.name=="assemble$suffix" || it.name=="check"}.configureEach {dependsOn(verification,testUpdaterManifestPolicy)}
}

// Checks the installed-artifact boundary, not just the JVM test classpath.
tasks.register("verifyDebugLanguageResources") {
    group = "verification"
    description = "Verify all shipped interface languages in the assembled debug APK."
    dependsOn("assembleDebug")
    val debugName = if (unsignedDebug) "androidApp-debug-unsigned.apk" else "androidApp-debug.apk"
    val apk = layout.buildDirectory.file("outputs/apk/debug/$debugName")
    val preparedResources = project(":app").layout.buildDirectory.dir("generated/compose/resourceGenerator/preparedResources/commonMain/composeResources")
    inputs.file(apk)
    inputs.dir(preparedResources)
    doLast {
        ZipFile(apk.get().asFile).use { archive ->
            listOf("values", "values-es", "values-ca").forEach { locale ->
                listOf("strings", "plurals").forEach { resource ->
                    val path = "assets/composeResources/org.infinilect.app.generated.resources/$locale/$resource.commonMain.cvr"
                    val entry = checkNotNull(archive.getEntry(path)) { "Missing packaged language resource: $path" }
                    val prepared = preparedResources.get().file("$locale/$resource.commonMain.cvr").asFile
                    check(archive.getInputStream(entry).use { it.readBytes() }.contentEquals(prepared.readBytes())) { "Packaged language resource differs from generated resource: $locale/$resource" }
                }
            }
        }
    }
}

// Share the reviewed texts with Desktop. Generate into build/, never copy
// checkout directories or developer files into the APK.
abstract class DistributionNotices : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val notices: ConfigurableFileCollection
    @get:Input abstract val revision: Property<String>
    @get:OutputDirectory abstract val assets: DirectoryProperty

    @TaskAction fun generate() {
        val dir = assets.dir("licenses").get().asFile
        dir.mkdirs()
        notices.forEach { it.copyTo(dir.resolve(it.name), overwrite = true) }
        dir.resolve("SOURCE").writeText(revision.get() + "\n")
    }
}

val distributionNotices = tasks.register<DistributionNotices>("distributionNotices") {
    notices.from(rootProject.files(
        "LICENSE", "packaging/android-runtime.tsv", "third-party/Apache-2.0.txt",
        "third-party/slf4j-license.txt", "third-party/IbarraRealNova-OFL-1.1.txt",
        "third-party/SofiaSans-OFL-1.1.txt",
    ))
    // A source archive without Git metadata can still be built locally.
    val head = if (!rootProject.file(".git").exists()) providers.provider { "" } else providers.exec {
        workingDir(rootProject.projectDir)
        commandLine("git", "rev-parse", "--verify", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText
    revision.set(head.map { sha ->
        if (sha.trim().matches(Regex("[0-9a-f]{40}")))
            "https://github.com/SirOtter0/INFINILECT/tree/" + sha.trim()
        else "Local build from a source snapshot. See https://github.com/SirOtter0/INFINILECT"
    })
}

androidComponents.onVariants { variant ->
    variant.sources.assets!!.addGeneratedSourceDirectory(distributionNotices, DistributionNotices::assets)
}

// Match the raw runtime artifacts before merging AARs and dexing. A new
// artifact must be reviewed even if Gradle already trusts it for host tests.
androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    val external = variant.runtimeConfiguration.incoming.artifactView {
        componentFilter { it !is org.gradle.api.artifacts.component.ProjectComponentIdentifier }
    }.artifacts
    val reviewed = rootProject.file("packaging/android-runtime.tsv")
    val verify = tasks.register("verifyReleaseRuntimeInputs") {
        group = "verification"
        inputs.files(external.artifactFiles)
        inputs.file(reviewed)
        val artifacts = external.resolvedArtifacts
        doLast {
            val expected = reviewed.readLines().drop(1).map { line ->
                line.split('\t').subList(1, 4).joinToString("\t")
            }
            val actual = artifacts.get().map { artifact ->
                val checksum = MessageDigest.getInstance("SHA-256")
                    .digest(artifact.file.readBytes()).joinToString("") { "%02x".format(it) }
                listOf(artifact.id.componentIdentifier.displayName, artifact.file.name, checksum).joinToString("\t")
            }.toSet()
            check(expected.size == actual.size && expected.toSet() == actual) {
                "Review release inputs and licenses. Missing ${expected - actual}. Unexpected ${actual - expected.toSet()}."
            }
            logger.lifecycle("Verified ${actual.size} Android release inputs including Foxlet")
        }
    }
    tasks.matching { it.name == "assembleRelease" || it.name == "check" }.configureEach { dependsOn(verify) }
}
