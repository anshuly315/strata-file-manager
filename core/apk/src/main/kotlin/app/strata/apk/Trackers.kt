package app.strata.apk

/**
 * Libraries that follow people for analytics or advertising, recognised by the packages their code
 * lives in. The prefixes are the vendors' own published package names. The list is ours: short, and
 * limited to well-known libraries, so a clean result means none of these, not none at all.
 */
class Tracker(val name: String, val kind: Kind, val prefixes: List<String>) {
    enum class Kind(val label: String) {
        ADS("Advertising"), ANALYTICS("Analytics"), ATTRIBUTION("Install and campaign tracking"),
        CRASH("Crash reporting"), PROFILING("Messaging and user profiles"),
    }
}

/** A tracker found in an app, with how many of its classes the app carries. */
class TrackerHit(val tracker: Tracker, val classes: Int)

object Trackers {
    val known: List<Tracker> = listOf(
        Tracker("Google AdMob", Tracker.Kind.ADS, listOf("com.google.android.gms.ads", "com.google.ads")),
        Tracker("Google Analytics", Tracker.Kind.ANALYTICS, listOf("com.google.android.gms.analytics")),
        Tracker("Google Firebase Analytics", Tracker.Kind.ANALYTICS, listOf("com.google.firebase.analytics", "com.google.android.gms.measurement")),
        Tracker("Google Crashlytics", Tracker.Kind.CRASH, listOf("com.google.firebase.crashlytics", "com.crashlytics")),
        Tracker("Facebook Ads", Tracker.Kind.ADS, listOf("com.facebook.ads")),
        Tracker("Facebook Analytics", Tracker.Kind.ANALYTICS, listOf("com.facebook.appevents")),
        Tracker("Facebook Login and Share", Tracker.Kind.PROFILING, listOf("com.facebook.login", "com.facebook.share")),
        Tracker("AppLovin", Tracker.Kind.ADS, listOf("com.applovin")),
        Tracker("Unity Ads", Tracker.Kind.ADS, listOf("com.unity3d.ads", "com.unity3d.services")),
        Tracker("ironSource", Tracker.Kind.ADS, listOf("com.ironsource")),
        Tracker("Mintegral", Tracker.Kind.ADS, listOf("com.mbridge", "com.mintegral")),
        Tracker("Pangle (ByteDance)", Tracker.Kind.ADS, listOf("com.bytedance.sdk.openadsdk", "com.bytedance.sdk")),
        Tracker("Vungle (Liftoff)", Tracker.Kind.ADS, listOf("com.vungle")),
        Tracker("Chartboost", Tracker.Kind.ADS, listOf("com.chartboost")),
        Tracker("InMobi", Tracker.Kind.ADS, listOf("com.inmobi")),
        Tracker("MoPub", Tracker.Kind.ADS, listOf("com.mopub")),
        Tracker("StartApp", Tracker.Kind.ADS, listOf("com.startapp")),
        Tracker("Tapjoy", Tracker.Kind.ADS, listOf("com.tapjoy")),
        Tracker("Fyber", Tracker.Kind.ADS, listOf("com.fyber")),
        Tracker("Smaato", Tracker.Kind.ADS, listOf("com.smaato")),
        Tracker("Criteo", Tracker.Kind.ADS, listOf("com.criteo")),
        Tracker("Taboola", Tracker.Kind.ADS, listOf("com.taboola")),
        Tracker("Outbrain", Tracker.Kind.ADS, listOf("com.outbrain")),
        Tracker("Yandex Ads", Tracker.Kind.ADS, listOf("com.yandex.mobile.ads")),
        Tracker("Huawei Ads", Tracker.Kind.ADS, listOf("com.huawei.hms.ads")),
        Tracker("AppsFlyer", Tracker.Kind.ATTRIBUTION, listOf("com.appsflyer")),
        Tracker("Adjust", Tracker.Kind.ATTRIBUTION, listOf("com.adjust.sdk")),
        Tracker("Branch", Tracker.Kind.ATTRIBUTION, listOf("io.branch")),
        Tracker("Kochava", Tracker.Kind.ATTRIBUTION, listOf("com.kochava")),
        Tracker("Singular", Tracker.Kind.ATTRIBUTION, listOf("com.singular.sdk")),
        Tracker("Mixpanel", Tracker.Kind.ANALYTICS, listOf("com.mixpanel")),
        Tracker("Amplitude", Tracker.Kind.ANALYTICS, listOf("com.amplitude")),
        Tracker("Flurry", Tracker.Kind.ANALYTICS, listOf("com.flurry")),
        Tracker("Segment", Tracker.Kind.ANALYTICS, listOf("com.segment.analytics")),
        Tracker("Yandex AppMetrica", Tracker.Kind.ANALYTICS, listOf("com.yandex.metrica", "io.appmetrica")),
        Tracker("Huawei Analytics", Tracker.Kind.ANALYTICS, listOf("com.huawei.hms.analytics")),
        Tracker("Microsoft App Center", Tracker.Kind.ANALYTICS, listOf("com.microsoft.appcenter.analytics")),
        Tracker("Umeng", Tracker.Kind.ANALYTICS, listOf("com.umeng")),
        Tracker("New Relic", Tracker.Kind.ANALYTICS, listOf("com.newrelic")),
        Tracker("Sentry", Tracker.Kind.CRASH, listOf("io.sentry")),
        Tracker("Bugsnag", Tracker.Kind.CRASH, listOf("com.bugsnag")),
        Tracker("Instabug", Tracker.Kind.CRASH, listOf("com.instabug")),
        Tracker("Tencent Bugly", Tracker.Kind.CRASH, listOf("com.tencent.bugly")),
        Tracker("OneSignal", Tracker.Kind.PROFILING, listOf("com.onesignal")),
        Tracker("Braze", Tracker.Kind.PROFILING, listOf("com.braze", "com.appboy")),
        Tracker("CleverTap", Tracker.Kind.PROFILING, listOf("com.clevertap")),
        Tracker("MoEngage", Tracker.Kind.PROFILING, listOf("com.moengage")),
        Tracker("Leanplum", Tracker.Kind.PROFILING, listOf("com.leanplum")),
    )

    private val byPrefix: Map<String, Tracker> = known.flatMap { t -> t.prefixes.map { it to t } }.toMap()

    /** The trackers among [classNames], most classes first. */
    fun find(classNames: Collection<String>): List<TrackerHit> {
        val counts = LinkedHashMap<Tracker, Int>()
        for (name in classNames) {
            // Walk up the package: a.b.c.D tries a.b.c, then a.b, then a.
            var cut = name.lastIndexOf('.')
            while (cut > 0) {
                val tracker = byPrefix[name.substring(0, cut)]
                if (tracker != null) { counts[tracker] = (counts[tracker] ?: 0) + 1; break }
                cut = name.lastIndexOf('.', cut - 1)
            }
        }
        return counts.map { (t, n) -> TrackerHit(t, n) }.sortedByDescending { it.classes }
    }
}
