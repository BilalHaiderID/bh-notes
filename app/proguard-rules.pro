# BH Notes ProGuard / R8 Rules

# Keep Room schema/entity reflection safe if needed
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**

# Strip verbose debug/info logs in release builds (extra privacy defense)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
