# Names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# youtubedl-android + FFmpeg
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**

# youtubedl-android (Jackson / Apache Commons)
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.**
-dontwarn java.nio.file.**
-dontwarn javax.naming.**
-dontwarn org.codehaus.mojo.**

# Models fvkLI
-keep class com.example.fvkli.models.** { *; }