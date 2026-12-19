package app.strata.apk

/** Something worth knowing before installing an APK. [stops] means Android will refuse the install. */
class ApkNote(val text: String, val stops: Boolean)

/** What the phone the APK would go on is like. */
class Device(val sdk: Int, val abis: List<String>)

/** Plain-word notes about an APK for this phone: what will stop an install, and what to be aware of. */
object ApkAdvice {
    /**
     * [abis] are the processor kinds across every part of the app. [signer] and [installedSigner] are the
     * fingerprints of the APK's signing certificate and of the app already on the phone, when there is one.
     */
    fun notes(facts: ApkFacts, abis: List<String>, device: Device, signer: String?, installedSigner: String?): List<ApkNote> {
        val out = ArrayList<ApkNote>()
        val m = facts.manifest
        if (signer == null && !facts.signing.any) {
            out += ApkNote("It isn't signed. Android only installs signed apps.", true)
        }
        if (installedSigner != null && signer != null && installedSigner != signer) {
            out += ApkNote(
                "It is signed with a different key than the app already installed. Android will refuse it as an update; " +
                    "it installs only after the installed app is removed, which deletes that app's data.",
                true,
            )
        }
        if (m != null && m.minSdk > device.sdk) {
            out += ApkNote("It needs a newer Android than this phone has.", true)
        }
        if (abis.isNotEmpty() && abis.none { it in device.abis }) {
            out += ApkNote("Its native code is for ${abis.joinToString(", ")}. This phone runs ${device.abis.firstOrNull() ?: "something else"}, so it won't install.", true)
        }
        if (m?.testOnly == true) {
            out += ApkNote("It is marked test-only. The normal installer refuses such builds.", true)
        }
        if (m?.split != null) {
            out += ApkNote("This file is one part (\"${m.split}\") of an app delivered in pieces. On its own it does not install.", true)
        }
        if (facts.signing.v1 && !facts.signing.v2 && !facts.signing.v3 && !facts.signing.v31 && (m?.targetSdk ?: 0) >= 30) {
            out += ApkNote("It is signed the old way only (v1). Apps made for Android 11 or newer must also carry a v2 signature.", true)
        }
        if (m?.debuggable == true) {
            out += ApkNote("It is a debug build: a computer connected to the phone can look inside it while it runs.", false)
        }
        if (m?.cleartextTraffic == true) {
            out += ApkNote("It allows unencrypted web traffic.", false)
        }
        if (m != null && m.targetSdk in 1..22) {
            out += ApkNote("It was made for a very old Android. It gets all its permissions at once, with no asking as it goes.", false)
        }
        if (facts.protection.isNotEmpty()) {
            out += ApkNote("Its code is wrapped by ${facts.protection.joinToString(" and ")}, so what it does can't be read from the file.", false)
        }
        val open = m?.components.orEmpty().count { it.exported && it.permission == null && !it.launcher }
        if (open > 0) {
            out += ApkNote(if (open == 1) "One of its parts can be started by any other app." else "$open of its parts can be started by any other app.", false)
        }
        return out
    }
}
