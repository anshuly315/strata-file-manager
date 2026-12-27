package app.strata.net

import kotlinx.serialization.Serializable

/** The kinds of network storage Strata can open. */
enum class NetKind(val label: String, val defaultPort: Int, val securePort: Int) {
    FTP("FTP", 21, 21),
    SFTP("SFTP (SSH)", 22, 22),
    SMB("Windows share (SMB)", 445, 445),
    WEBDAV("WebDAV", 80, 443),
    /**
     * A folder another app shares with Android (a cloud app, a USB drive, an SD card), picked in Android's
     * own folder chooser. [NetConfig.host] holds the folder's content address; there is no server or port.
     */
    DOCUMENTS("From another app", 0, 0),
    /**
     * Google Drive, signed in on Google's own page with the person's own [GoogleKey] (its id in [NetConfig.domain], its
     * secret in privateKey). [NetConfig.password] holds the sign-in's refresh token, user the account's address.
     */
    GDRIVE("Google Drive", 443, 443),
    /** Dropbox, signed in on Dropbox's own page. [NetConfig.password] holds the sign-in's refresh token. */
    DROPBOX("Dropbox", 443, 443),
    /** OneDrive, signed in on Microsoft's own page. [NetConfig.password] holds the sign-in's refresh token. */
    ONEDRIVE("OneDrive", 443, 443),
    /**
     * S3-compatible storage (AWS, Backblaze B2, Cloudflare R2, Wasabi, MinIO). [NetConfig.host] is the
     * endpoint, user and password the access key and secret, share the bucket (empty lists them all),
     * domain the region.
     */
    S3("S3-compatible", 80, 443),
    /**
     * A media server on the local network (DLNA / UPnP), found by asking the network rather than typed.
     * [NetConfig.share] is the path browsing requests go to, domain the server's lasting name. Read only.
     */
    DLNA("Media server (DLNA)", 80, 80),
    /** NFS version 3. [NetConfig.share] is the exported folder, user an optional "uid" or "uid:gid". No password. */
    NFS("NFS", 0, 0),
    /** A camera or another phone on a cable (MTP). [NetConfig.host] is the device's maker and model numbers. */
    MTP("Camera or phone on a cable", 0, 0),
    /** A USB drive read by Strata's own driver rather than Android's. [NetConfig.host] as for [MTP]. */
    USBDRIVE("USB drive (Strata's driver)", 0, 0),
    /** A paired device that offers its files over Bluetooth. [NetConfig.host] is its Bluetooth address. */
    BLUETOOTH("Bluetooth device", 0, 0),
    /** MEGA. [NetConfig.user] is the e-mail address, password a [MegaSession.secret]; the real password isn't kept. */
    MEGA("MEGA", 443, 443),
    /** An encrypted folder seen unlocked. [NetConfig.host] is its path in Strata, label the [LockedKind], password what opens it. */
    LOCKED("Encrypted folder", 0, 0),
    ;

    /** Plugged into the phone rather than reached over a network. */
    val onCable: Boolean get() = this == MTP || this == USBDRIVE


    /** Cloud services signed in to on their own pages rather than typed in. */
    val signsIn: Boolean get() = this == GDRIVE || this == DROPBOX || this == ONEDRIVE || this == MEGA

    /** Kinds that are typed into the connection form, as opposed to picked in Android's chooser or signed in to. */
    val typed: Boolean get() = this != DOCUMENTS && this != DLNA && this != BLUETOOTH && this != LOCKED && !onCable && !signsIn
}

/** One saved connection. Its [name] is also the folder it appears as under the network root. */
@Serializable
data class NetConfig(
    val id: String,
    val name: String,
    val kind: NetKind,
    val host: String,
    /** 0 means the usual port for [kind]. */
    val port: Int = 0,
    /** Empty means anonymous or guest. */
    val user: String = "",
    val password: String = "",
    /** SMB: the shared folder's name. Google Drive: a shared drive's id, or [DriveFileSystem.WITH_ME]; empty is My Drive. */
    val share: String = "",
    /** SMB only: the Windows domain or workgroup, usually empty. */
    val domain: String = "",
    /** The folder on the server to treat as the top, e.g. "/home/me". */
    val path: String = "",
    /** FTP: explicit TLS. WebDAV: https. */
    val secure: Boolean = false,
    /** Trust a certificate the phone can't verify, as home servers often have: the first one seen, remembered in [hostKey]. */
    val trustAll: Boolean = false,
    /** SFTP: a private key in OpenSSH or PEM text, used instead of the password; the password then unlocks the key. */
    val privateKey: String = "",
    /** SFTP: the server key's fingerprint; FTP and WebDAV: its own certificate's. Remembered the first time and checked ever after. */
    val hostKey: String = "",
    /** From another app: which app and place it is, e.g. "OneDrive" or "USB drive", to show under the name. */
    val label: String = "",
    /** Nothing is changed through this connection: no new, rename, delete or write. */
    val readOnly: Boolean = false,
    /** Shown as a card on Home. */
    val showOnHome: Boolean = true,
    /** FTP: TLS from the first byte (implicit FTPS, usually port 990) rather than asked for after connecting. */
    val implicitTls: Boolean = false,
    /** FTP: the server connects back for data (active mode); for old servers behind no firewall. */
    val activeMode: Boolean = false,
    /** FTP: the server's file name encoding when it isn't UTF-8, e.g. "windows-1251". Empty means UTF-8. */
    val encoding: String = "",
    /** Seconds to wait for the server before giving up. 0 means Strata's usual wait. */
    val timeoutSeconds: Int = 0,
    /** S3: the bucket in the host name (bucket.endpoint), as AWS prefers, rather than in the path. */
    val virtualHost: Boolean = false,
    /** The network card's address of the computer behind this connection, to wake it from sleep. */
    val mac: String = "",
) {
    val effectivePort: Int get() = if (port > 0) port else if (secure) kind.securePort else kind.defaultPort

    /** A short address to show under the name, e.g. "sftp://me@nas:22/home". */
    val address: String
        get() {
            if (kind == NetKind.DOCUMENTS) return label.ifEmpty { "A folder from another app" }
            if (kind == NetKind.GDRIVE && share.isNotEmpty()) return (if (share == DriveFileSystem.WITH_ME) "Shared with you" else "Shared drive") + " · $user"
            if (kind.signsIn) return if (user.isEmpty()) kind.label else "${kind.label} · $user"
            if (kind == NetKind.DLNA) return "Media server · $host"
            if (kind.onCable) return label.ifEmpty { kind.label }
            if (kind == NetKind.LOCKED) return "$label · $host"
            if (kind == NetKind.BLUETOOTH) return "Bluetooth · $host"
            val scheme = when (kind) {
                NetKind.FTP -> if (secure) "ftps" else "ftp"
                NetKind.SFTP -> "sftp"
                NetKind.SMB -> "smb"
                NetKind.WEBDAV -> if (secure) "https" else "http"
                NetKind.S3 -> "s3"
                NetKind.DOCUMENTS -> "content"
                NetKind.DLNA -> "http"
                NetKind.NFS -> "nfs"
                NetKind.MTP, NetKind.USBDRIVE -> "usb"
                NetKind.BLUETOOTH -> "bluetooth"
                NetKind.LOCKED -> "file"
                NetKind.GDRIVE, NetKind.DROPBOX, NetKind.ONEDRIVE, NetKind.MEGA -> "https"
            }
            val who = if (user.isEmpty()) "" else "$user@"
            val where = when (kind) {
                NetKind.SMB, NetKind.NFS -> "/" + share.trim('/') + cleanPath(path).let { if (it == "/") "" else it }
                NetKind.S3 -> (if (share.isBlank()) "" else "/" + share.trim('/')) + cleanPath(path).let { if (it == "/") "" else it }
                else -> cleanPath(path).let { if (it == "/") "" else it }
            }
            if (kind == NetKind.NFS) return "nfs://$host" + (if (port > 0) ":$port" else "") + where
            return "$scheme://$who$host:$effectivePort$where"
        }

    /** What is wrong with this connection's details, or null when it can be tried. */
    fun problem(): String? = when {
        name.isBlank() -> "Give the connection a name"
        name.contains('/') || name == "." || name == ".." -> "The name can't contain /"
        host.isBlank() && kind == NetKind.DOCUMENTS -> "Pick the folder again"
        host.isBlank() && !kind.signsIn -> "Enter the server's address"
        port !in 0..65535 -> "The port must be between 1 and 65535"
        kind == NetKind.SMB && share.isBlank() -> "Enter the shared folder's name"
        kind == NetKind.NFS && share.isBlank() -> "Enter the shared folder's path on the server, such as /volume1/files"
        kind == NetKind.NFS && user.isNotBlank() && !Regex("\\d+(:\\d+)?").matches(user.trim()) -> "The user number is digits, or two numbers as 1000:100"
        kind == NetKind.S3 && (user.isBlank() || password.isEmpty()) -> "Enter the access key and the secret key"
        kind == NetKind.S3 && share.contains('/') -> "The bucket's name can't contain /"
        mac.isNotBlank() && WakeOnLan.parse(mac) == null -> "The network card's address is six pairs, such as 3C:7C:3F:12:34:56"
        else -> null
    }

    companion object {
        internal fun cleanPath(path: String): String = app.strata.vfs.Paths.normalize(path.replace('\\', '/'))
    }
}
