-keep class com.google.ai.edge.litertlm.** { *; }
-keep class * implements com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-keepclasseswithmembernames class * {
    native <methods>;
}
-keepclassmembers class * implements com.google.ai.edge.litertlm.ToolSet {
    <methods>;
}
-keep class * implements com.google.ai.edge.litertlm.ToolSet
-keep class com.google.gson.** { *; }
-keep class kotlin.Metadata { *; }
-keepattributes *Annotation*,Signature,InnerClasses,MethodParameters
