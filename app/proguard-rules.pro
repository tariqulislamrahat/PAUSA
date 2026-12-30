# ProGuard / R8 rules for PAUSA (com.scratch.pausa)
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
}
