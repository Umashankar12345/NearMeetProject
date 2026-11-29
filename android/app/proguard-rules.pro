# Models are mapped from Firestore by hand (no reflection), but keep them readable in crash reports.
-keep class com.nearmeet.models.** { *; }
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses

# --- OkHttp ---
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
