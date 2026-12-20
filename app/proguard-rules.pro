# Arc release rules — supabase-kt + kotlinx.serialization ship consumer rules;
# keep rules below only when R8 reports a need (never blanket-keep).

# kotlinx.serialization: keep serializers for @Serializable models in com.arc.app.**
-keepclassmembers class com.arc.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.arc.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
