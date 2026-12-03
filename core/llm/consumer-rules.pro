-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-keepclassmembers class * implements com.google.ai.edge.litertlm.ToolSet {
    <methods>;
}
-keep class * implements com.google.ai.edge.litertlm.ToolSet
-keepattributes *Annotation*,Signature,InnerClasses,MethodParameters
