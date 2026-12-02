// 플러그인은 루트에서 한 번만 불러옵니다 (앱 모듈 2개: app = 주식추천_YONG, lee = 주식추천_LEE).
// Android SDK 가 없는 환경에서는 Android 플러그인을 받지 않으므로 :core 만 빌드/테스트할 수 있습니다.
buildscript {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21")
        val localProps = java.io.File(rootDir, "local.properties")
        val hasSdk = System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null ||
            (localProps.exists() && localProps.readText().contains("sdk.dir"))
        if (hasSdk) {
            classpath("com.android.tools.build:gradle:8.7.3")
            classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.0.21")
        }
    }
}
