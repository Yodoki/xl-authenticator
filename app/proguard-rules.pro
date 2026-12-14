# No reflection-based serialization is used; default rules are sufficient for the app's own code.

# Google code scanner (ML Kit): with R8 full mode, a minified release build crashed with an NPE in
# com.google.android.gms.internal.mlkit_code_scanner.zzny.<init> as soon as a scan was started
# (GmsBarcodeScanning.getClient). ML Kit wires its components up at runtime, so keep it as shipped.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_code_scanner.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
-keep class com.google.android.gms.common.internal.ReflectedParcelable
