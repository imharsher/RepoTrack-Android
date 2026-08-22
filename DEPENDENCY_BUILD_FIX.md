# Dependency build fix

The app remains on AGP 8.7.3 and compileSdk 35. A dependency-resolution rule now prevents transitive AndroidX upgrades to Activity 1.13.x, Core 1.18.x, Lifecycle 2.11.x, and NavigationEvent 1.0.0, which require newer AGP/compile SDK levels.

Build with:
`gradlew clean assembleDebug`
