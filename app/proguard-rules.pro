# Tokkie is GPLv3 open source; obfuscation buys nothing and makes crash reports unreadable.
-dontobfuscate

# youtubedl-android reflects into Jackson-mapped classes and commons-compress.
-keep class com.yausername.** { *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-keep class com.fasterxml.jackson.databind.** { *; }
-dontwarn com.fasterxml.jackson.databind.**
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.DOMImplementationRegistry
