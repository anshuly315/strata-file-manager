package app.strata.net

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.strata.skin.Vivid

/** The symbol of each kind of connection, the same on Home, in the side panel and on the Network screen. The clouds wear their own marks. */
val NetKind.mark: ImageVector
    get() = when (this) {
        NetKind.GDRIVE -> DriveMark
        NetKind.DROPBOX -> DropboxMark
        NetKind.ONEDRIVE -> OneDriveMark
        NetKind.MEGA -> MegaMark
        NetKind.FTP, NetKind.NFS -> Icons.Filled.Dns
        NetKind.SFTP -> Icons.Filled.VpnKey
        NetKind.SMB -> Icons.Filled.Computer
        NetKind.WEBDAV -> Icons.Filled.Public
        NetKind.S3 -> Icons.Filled.Storage
        NetKind.DLNA -> Icons.Filled.Tv
        NetKind.MTP, NetKind.USBDRIVE -> Icons.Filled.Usb
        NetKind.BLUETOOTH -> Icons.Filled.Bluetooth
        NetKind.DOCUMENTS -> Icons.Filled.FolderShared
        NetKind.LOCKED -> Icons.Filled.Lock
    }

/** The two colours of its badge: the ones people know a service by, and one each for the other kinds. */
val NetKind.badge: Vivid
    get() = when (this) {
        NetKind.GDRIVE -> Vivid.DRIVE
        NetKind.DROPBOX -> Vivid.DROPBOX
        NetKind.ONEDRIVE -> Vivid.ONEDRIVE
        NetKind.MEGA -> Vivid.MEGA
        NetKind.S3 -> Vivid.S3
        NetKind.DOCUMENTS -> Vivid.INDIGO
        NetKind.LOCKED -> Vivid.SLATE
        NetKind.DLNA -> Vivid.ORCHID
        else -> Vivid.GREY
    }

/** A mark drawn on a 24 by 24 square, with the small margin Material's own symbols have. */
private fun mark(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 28f, 28f).addGroup(translationX = 2f, translationY = 2f)
        .addPath(addPathNodes(path), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFF000000))) // look: a drawing, tinted where it is shown
        .clearGroup().build()

/** Google Drive's three bars around a triangle. */
private val DriveMark by lazy {
    mark("Google Drive", "M8.6 2h6.8l7.3 12.6h-6.8zM7.5 3.6L10.9 9.5 4.4 20.8 1 14.9zM9.3 16.1h13.6L19.5 22H5.9z")
}

/** Dropbox's five diamonds. */
private val DropboxMark by lazy {
    mark(
        "Dropbox",
        "M6 1.807L0 5.629l6 3.822 6.001-3.822L6 1.807zM18 1.807l-6 3.822 6 3.822 6-3.822-6-3.822z" +
            "M0 13.274l6 3.822 6.001-3.822L6 9.452l-6 3.822zM18 9.452l-6 3.822 6 3.822 6-3.822-6-3.822z" +
            "M6 18.371l6.001 3.822 6-3.822-6-3.822L6 18.371z",
    )
}

/** OneDrive's two clouds, one before the other. */
private val OneDriveMark by lazy {
    mark(
        "OneDrive",
        "M10.2 20.2H19.8A4.2 4.2 0 0 0 20.5 11.9A6 6 0 0 0 9.3 10.7A4.8 4.8 0 0 0 10.2 20.2z" +
            "M4 17.8A4.5 4.5 0 0 1 3.5 8.9A6.4 6.4 0 0 1 14.8 5.6A7.8 7.8 0 0 0 7.9 9.5A6.5 6.5 0 0 0 4 17.8z",
    )
}

/** MEGA's letter in a disc. */
private val MegaMark by lazy {
    mark("MEGA", "M12 0A12 12 0 1 0 12 24A12 12 0 1 0 12 0zM6.2 17V7H8.4L12 10.9 15.6 7H17.8V17H15.4V10.8L12 14.4 8.6 10.8V17z")
}
