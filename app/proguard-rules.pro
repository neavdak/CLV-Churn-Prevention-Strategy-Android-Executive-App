# Keep Glance ActionCallback zero-argument constructors (invoked via reflection by RunCallbackAction)
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}

# Keep WorkManager CoroutineWorker constructors
-keep class com.example.mbaanalysis.worker.** {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Optional OkHttp/Conscrypt/BouncyCastle warning suppressions under R8 full mode
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
