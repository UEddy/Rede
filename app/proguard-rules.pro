# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# reved keeps its own classes whole: the services, receivers and activities are named in the
# manifest, and API responses are read by name.
-keep class app.reved.** { *; }
# Libraries that look classes up by name.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-keep class com.solanamobile.** { *; }
-dontwarn com.solanamobile.**
-keep class com.funkatronics.** { *; }
-keep class io.github.funkatronics.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep,includedescriptorclasses class **$$serializer { *; }
-keepclassmembers class * { *** Companion; }
-keepclasseswithmembers class * { kotlinx.serialization.KSerializer serializer(...); }
