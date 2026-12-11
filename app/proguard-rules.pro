# Names
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# youtubedl-android + FFmpeg
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**

# Apache Commons Compress (ZipUtils.unzip -> ExtraFieldUtils reflection)
-keep class org.apache.commons.compress.** { *; }
-keep class * implements org.apache.commons.compress.archivers.zip.ZipExtraField { *; }
-dontwarn org.apache.commons.**

# youtubedl-android (Jackson / Apache Commons)
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**

-dontwarn java.nio.file.**
-dontwarn javax.naming.**
-dontwarn org.codehaus.mojo.**

# Models fvkLI
-keep class io.github.maxkunev.fvkli.models.** { *; }