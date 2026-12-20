package app.strata.apk

/** What a permission lets an app do, in plain words, and whether Android counts it as sensitive. */
class PermissionInfo(val name: String, val group: String, val sensitive: Boolean)

/**
 * Android's runtime ("dangerous") permissions and the special ones that reach furthest, grouped the
 * way the phone's own settings group them. Anything else is an ordinary permission Android grants by itself.
 */
object Permissions {
    private val groups: Map<String, String> = buildMap {
        fun g(group: String, vararg names: String) = names.forEach { put("android.permission.$it", group) }
        g("Location", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "ACCESS_MEDIA_LOCATION")
        g("Camera", "CAMERA")
        g("Microphone", "RECORD_AUDIO")
        g("Contacts", "READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS")
        g("Calendar", "READ_CALENDAR", "WRITE_CALENDAR")
        g("Phone", "READ_PHONE_STATE", "READ_PHONE_NUMBERS", "CALL_PHONE", "ANSWER_PHONE_CALLS", "ADD_VOICEMAIL", "USE_SIP", "ACCEPT_HANDOVER")
        g("Call logs", "READ_CALL_LOG", "WRITE_CALL_LOG", "PROCESS_OUTGOING_CALLS")
        g("SMS", "SEND_SMS", "RECEIVE_SMS", "READ_SMS", "RECEIVE_WAP_PUSH", "RECEIVE_MMS")
        g("Files and media", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO", "READ_MEDIA_VISUAL_USER_SELECTED", "MANAGE_EXTERNAL_STORAGE")
        g("Body sensors and activity", "BODY_SENSORS", "BODY_SENSORS_BACKGROUND", "ACTIVITY_RECOGNITION")
        g("Nearby devices", "BLUETOOTH_SCAN", "BLUETOOTH_CONNECT", "BLUETOOTH_ADVERTISE", "NEARBY_WIFI_DEVICES", "UWB_RANGING")
        g("Notifications", "POST_NOTIFICATIONS")
        g("Special access", "SYSTEM_ALERT_WINDOW", "REQUEST_INSTALL_PACKAGES", "PACKAGE_USAGE_STATS", "QUERY_ALL_PACKAGES", "WRITE_SETTINGS",
            "BIND_ACCESSIBILITY_SERVICE", "BIND_DEVICE_ADMIN", "BIND_NOTIFICATION_LISTENER_SERVICE", "SCHEDULE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT", "READ_PRIVILEGED_PHONE_STATE")
    }

    private val words: Map<String, String> = buildMap {
        fun w(name: String, text: String) = put("android.permission.$name", text)
        w("ACCESS_FINE_LOCATION", "Precise location")
        w("ACCESS_COARSE_LOCATION", "Approximate location")
        w("ACCESS_BACKGROUND_LOCATION", "Location while not in use")
        w("ACCESS_MEDIA_LOCATION", "Where your photos were taken")
        w("CAMERA", "Take pictures and videos")
        w("RECORD_AUDIO", "Record audio")
        w("READ_CONTACTS", "Read your contacts")
        w("WRITE_CONTACTS", "Change your contacts")
        w("GET_ACCOUNTS", "See the accounts on the phone")
        w("READ_CALENDAR", "Read your calendar")
        w("WRITE_CALENDAR", "Change your calendar")
        w("READ_PHONE_STATE", "See phone status and identity")
        w("READ_PHONE_NUMBERS", "Read phone numbers")
        w("CALL_PHONE", "Make phone calls")
        w("ANSWER_PHONE_CALLS", "Answer phone calls")
        w("ADD_VOICEMAIL", "Add voicemail")
        w("USE_SIP", "Make internet calls")
        w("READ_CALL_LOG", "Read your call log")
        w("WRITE_CALL_LOG", "Change your call log")
        w("PROCESS_OUTGOING_CALLS", "See outgoing calls")
        w("SEND_SMS", "Send text messages")
        w("RECEIVE_SMS", "Receive text messages")
        w("READ_SMS", "Read your text messages")
        w("RECEIVE_MMS", "Receive picture messages")
        w("RECEIVE_WAP_PUSH", "Receive service messages")
        w("READ_EXTERNAL_STORAGE", "Read your files")
        w("WRITE_EXTERNAL_STORAGE", "Change your files")
        w("MANAGE_EXTERNAL_STORAGE", "Manage all files")
        w("READ_MEDIA_IMAGES", "See your photos")
        w("READ_MEDIA_VIDEO", "See your videos")
        w("READ_MEDIA_AUDIO", "See your music and audio")
        w("READ_MEDIA_VISUAL_USER_SELECTED", "See photos and videos you pick")
        w("BODY_SENSORS", "Body sensors such as heart rate")
        w("BODY_SENSORS_BACKGROUND", "Body sensors while not in use")
        w("ACTIVITY_RECOGNITION", "Your physical activity")
        w("BLUETOOTH_SCAN", "Find nearby Bluetooth devices")
        w("BLUETOOTH_CONNECT", "Connect to paired Bluetooth devices")
        w("BLUETOOTH_ADVERTISE", "Be seen by nearby Bluetooth devices")
        w("NEARBY_WIFI_DEVICES", "Find nearby Wi-Fi devices")
        w("UWB_RANGING", "Measure distance to nearby devices")
        w("POST_NOTIFICATIONS", "Show notifications")
        w("SYSTEM_ALERT_WINDOW", "Draw over other apps")
        w("REQUEST_INSTALL_PACKAGES", "Install other apps")
        w("REQUEST_DELETE_PACKAGES", "Ask to remove apps")
        w("PACKAGE_USAGE_STATS", "See how you use other apps")
        w("QUERY_ALL_PACKAGES", "See all your installed apps")
        w("WRITE_SETTINGS", "Change system settings")
        w("BIND_ACCESSIBILITY_SERVICE", "Act as an accessibility service")
        w("BIND_DEVICE_ADMIN", "Act as a device administrator")
        w("BIND_NOTIFICATION_LISTENER_SERVICE", "Read all notifications")
        w("SCHEDULE_EXACT_ALARM", "Set exact alarms")
        w("USE_EXACT_ALARM", "Set exact alarms")
        w("USE_FULL_SCREEN_INTENT", "Show full-screen alerts")
        w("READ_PRIVILEGED_PHONE_STATE", "Read protected phone details")
        w("INTERNET", "Use the internet")
        w("ACCESS_NETWORK_STATE", "See network connections")
        w("ACCESS_WIFI_STATE", "See Wi-Fi connections")
        w("CHANGE_WIFI_STATE", "Turn Wi-Fi on and off")
        w("CHANGE_NETWORK_STATE", "Change network connections")
        w("ACCESS_LOCAL_NETWORK", "Use the local network")
        w("WAKE_LOCK", "Keep the phone awake")
        w("VIBRATE", "Vibrate")
        w("RECEIVE_BOOT_COMPLETED", "Start when the phone starts")
        w("FOREGROUND_SERVICE", "Run in the background with a notice")
        w("FOREGROUND_SERVICE_DATA_SYNC", "Sync in the background")
        w("FOREGROUND_SERVICE_MEDIA_PLAYBACK", "Play media in the background")
        w("FOREGROUND_SERVICE_LOCATION", "Use location in the background")
        w("FOREGROUND_SERVICE_CAMERA", "Use the camera in the background")
        w("FOREGROUND_SERVICE_MICROPHONE", "Use the microphone in the background")
        w("FOREGROUND_SERVICE_SPECIAL_USE", "Run special background work")
        w("FOREGROUND_SERVICE_SHORT_SERVICE", "Finish short tasks in the background")
        w("FOREGROUND_SERVICE_CONNECTED_DEVICE", "Talk to connected devices in the background")
        w("FOREGROUND_SERVICE_REMOTE_MESSAGING", "Handle messages in the background")
        w("FOREGROUND_SERVICE_PHONE_CALL", "Keep calls going in the background")
        w("FOREGROUND_SERVICE_HEALTH", "Track health in the background")
        w("FOREGROUND_SERVICE_MEDIA_PROJECTION", "Share the screen in the background")
        w("FOREGROUND_SERVICE_MEDIA_PROCESSING", "Process media in the background")
        w("BLUETOOTH", "Use Bluetooth")
        w("BLUETOOTH_ADMIN", "Change Bluetooth settings")
        w("NFC", "Use NFC")
        w("USE_BIOMETRIC", "Use fingerprint or face unlock")
        w("USE_FINGERPRINT", "Use fingerprint unlock")
        w("MODIFY_AUDIO_SETTINGS", "Change audio settings")
        w("READ_SYNC_SETTINGS", "See sync settings")
        w("WRITE_SYNC_SETTINGS", "Turn sync on and off")
        w("READ_SYNC_STATS", "See sync activity")
        w("MANAGE_ACCOUNTS", "Manage accounts")
        w("USE_CREDENTIALS", "Use your accounts")
        w("AUTHENTICATE_ACCOUNTS", "Add accounts")
        w("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "Ask to skip battery saving")
        w("EXPAND_STATUS_BAR", "Open the notification shade")
        w("SET_WALLPAPER", "Set the wallpaper")
        w("SET_WALLPAPER_HINTS", "Adjust the wallpaper")
        w("DOWNLOAD_WITHOUT_NOTIFICATION", "Download without a notice")
        w("DISABLE_KEYGUARD", "Turn off the screen lock")
        w("TRANSMIT_IR", "Use the infrared remote")
        w("READ_PROFILE", "Read your profile")
        w("MANAGE_OWN_CALLS", "Handle its own calls")
        w("GET_PACKAGE_SIZE", "Measure app storage")
        w("KILL_BACKGROUND_PROCESSES", "Close other apps")
        w("REORDER_TASKS", "Reorder running apps")
        w("INSTALL_SHORTCUT", "Add home screen shortcuts")
        w("ACCESS_NOTIFICATION_POLICY", "Change Do Not Disturb")
        w("CREDENTIAL_MANAGER_SET_ORIGIN", "Sign in for websites")
        w("DETECT_SCREEN_CAPTURE", "Notice screenshots")
        w("RUN_USER_INITIATED_JOBS", "Finish tasks you start")
        w("HIGH_SAMPLING_RATE_SENSORS", "Read sensors at high speed")
        put("com.android.launcher.permission.INSTALL_SHORTCUT", "Add home screen shortcuts")
        put("com.google.android.c2dm.permission.RECEIVE", "Receive push messages")
        put("com.google.android.gms.permission.AD_ID", "Use the advertising ID")
        put("com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE", "Learn where it was installed from")
        put("com.android.vending.BILLING", "Take payments through Google Play")
        put("com.android.vending.CHECK_LICENSE", "Check its Play licence")
    }

    /**
     * A permission in plain words: "Precise location" for ACCESS_FINE_LOCATION. One Strata doesn't know is
     * spelt out from its name ("Access local network"); one belonging to another app or maker gets their name
     * after it, so it isn't taken for Android's own.
     */
    fun plain(name: String, ownPackage: String? = null): String {
        words[name]?.let { return it }
        val last = name.substringAfterLast('.')
        // Two that build tools add to almost every app, named after the app itself.
        if (last == "DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") return "Pass messages within itself"
        if (last == "C2D_MESSAGE") return "Receive push messages"
        val spelt = last.split('_').filter { it.isNotEmpty() }.joinToString(" ") { it.lowercase() }
            .replaceFirstChar { it.uppercase() }
            .ifEmpty { name }
        val owner = name.substringBeforeLast('.', "").removeSuffix(".permission")
        return when {
            owner.isEmpty() || owner == "android" -> spelt
            ownPackage != null && owner == ownPackage -> "$spelt (its own)"
            owner.startsWith("com.google.") -> "$spelt (Google)"
            owner.startsWith("com.samsung.") || owner.startsWith("com.sec.") -> "$spelt (Samsung)"
            owner.startsWith("com.vivo.") || owner.startsWith("com.bbk.") -> "$spelt (vivo)"
            owner.startsWith("com.miui.") || owner.startsWith("com.xiaomi.") -> "$spelt (Xiaomi)"
            owner.startsWith("com.huawei.") -> "$spelt (Huawei)"
            owner.startsWith("com.oppo.") || owner.startsWith("com.coloros.") || owner.startsWith("com.oplus.") -> "$spelt (Oppo)"
            else -> "$spelt ($owner)"
        }
    }

    fun info(name: String): PermissionInfo {
        val group = groups[name]
        return PermissionInfo(name, group ?: "Other", group != null)
    }

    /** The sensitive permissions by group, in the order the phone's settings list them, then the rest. */
    fun grouped(names: Collection<String>): List<Pair<String, List<String>>> {
        val order = groups.values.distinct() + "Other"
        val by = names.groupBy { info(it).group }
        return order.mapNotNull { g -> by[g]?.sorted()?.let { g to it } }
    }
}
