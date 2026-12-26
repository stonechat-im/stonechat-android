import extension.setupDependencyInjection
import extension.testCommonDependencies

/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

// M13a: the Appearance screen (theme, launcher icon and favourites), the launcher icon switch and the favourites settings.
plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "ca.gureet.stonechat.features.appearance.impl"
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

setupDependencyInjection()

dependencies {
    api(projects.features.appearance.api)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.preferences.api)
    implementation(projects.libraries.uiStrings)
    // The two icon tiles draw the launcher icon's own layers.
    implementation(projects.appicon.stonechat)
    // The icon setting is checked against the launcher aliases at every start (an androidx.startup initializer, merged into the app's provider).
    implementation(libs.androidx.startup)
    implementation(libs.androidx.datastore.preferences)

    testCommonDependencies(libs)
    testImplementation(projects.features.appearance.test)
    testImplementation(projects.libraries.preferences.test)
}
