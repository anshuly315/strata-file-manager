package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MountsTest {
    private val table = """
        /dev/block/dm-0 / ext4 ro,seclabel,relatime 0 0
        tmpfs /dev tmpfs rw,seclabel,nosuid 0 0
        /dev/block/dm-3 /vendor ext4 ro,seclabel 0 0
        /dev/fuse /storage/emulated fuse rw,lazytime,nosuid 0 0
        /dev/block/sda9 /mnt/My\040Drive vfat rw 0 0
    """.trimIndent()

    @Test fun findsTheDeepestMount() {
        val mounts = MountTable.parse(table)
        assertEquals("/", MountTable.of("/system/bin/sh", mounts)!!.point)
        assertTrue(MountTable.of("/system/bin/sh", mounts)!!.readOnly)
        assertEquals("/vendor", MountTable.of("/vendor/lib", mounts)!!.point)
        assertEquals("/storage/emulated", MountTable.of("/storage/emulated/0/Download", mounts)!!.point)
        assertEquals("/mnt/My Drive", MountTable.of("/mnt/My Drive/a.txt", mounts)!!.point)
        // "/vendor2" isn't under "/vendor".
        assertEquals("/", MountTable.of("/vendor2/x", mounts)!!.point)
    }
}
