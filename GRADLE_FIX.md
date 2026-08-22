# Gradle dependency fix

The previous build used AndroidX Activity 1.10.1, whose dependency graph requested
androidx.core:core-viewtree:1.15.0. This project was not resolving that artifact.

Activity was pinned to 1.9.3, compatible with the existing compileSdk 35 / AGP 8.7.3
setup, and Google Maven + Maven Central repositories were ensured in settings.

Build:
gradlew clean
gradlew assembleDebug
