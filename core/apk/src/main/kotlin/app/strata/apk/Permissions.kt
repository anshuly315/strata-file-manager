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
