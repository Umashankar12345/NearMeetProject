# Models are mapped from Firestore by hand (no reflection), but keep them readable in crash reports.
-keep class com.nearmeet.models.** { *; }
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses

# --- Room (used inside WorkManager) ---
# Room creates WorkDatabase_Impl by reflection through its no-arg constructor. R8 full mode keeps the
# class but drops that constructor, and the release app crashed on launch with
# "Failed to create an instance of class androidx.work.impl.WorkDatabase".
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# --- OkHttp ---
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
