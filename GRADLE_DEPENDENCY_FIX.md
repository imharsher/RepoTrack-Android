# Fixed AndroidX dependency resolution

The previous project explicitly forced androidx.activity to 1.10.1.
That version was the direct cause of the failing dependency:

androidx.core:core-viewtree:1.15.0

The project now forces androidx.activity to 1.9.3, which is compatible
with AGP 8.7.3 / compileSdk 35 and does not require that failing
Activity 1.10.1 dependency chain.

Repositories are already configured as Google + Maven Central.

Build:
gradlew --refresh-dependencies clean assembleDebug
