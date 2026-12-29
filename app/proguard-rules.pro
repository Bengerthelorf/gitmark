# SESL's optional barcode scanner is never instantiated by GitMark.
-dontwarn androidx.camera.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
# Optional One UI color dialog. GitMark uses the system palette.
-dontwarn androidx.picker3.app.SeslColorPickerDialog**

# JLaTeXMath registers optional alphabets and dispatches custom commands by name.
-keep,allowoptimization class org.scilab.forge.jlatexmath.NewCommandMacro { *; }
-keep,allowoptimization class org.scilab.forge.jlatexmath.greek.GreekRegistration { public <init>(); }
-keep,allowoptimization class org.scilab.forge.jlatexmath.cyrillic.CyrillicRegistration { public <init>(); }
