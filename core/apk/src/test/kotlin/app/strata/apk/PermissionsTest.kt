package app.strata.apk

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionsTest {
    @Test
    fun knownOnesInPlainWords() {
        assertEquals("Precise location", Permissions.plain("android.permission.ACCESS_FINE_LOCATION"))
        assertEquals("Use the local network", Permissions.plain("android.permission.ACCESS_LOCAL_NETWORK"))
        assertEquals("Receive push messages", Permissions.plain("com.google.android.c2dm.permission.RECEIVE"))
    }

    @Test
    fun unknownOnesSpeltOutWithTheirOwner() {
        assertEquals("Some new thing", Permissions.plain("android.permission.SOME_NEW_THING"))
        assertEquals("Read data (com.example.app)", Permissions.plain("com.example.app.permission.READ_DATA"))
        assertEquals("Pass messages within itself", Permissions.plain("com.example.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"))
        assertEquals("Read my data (its own)", Permissions.plain("com.example.app.permission.READ_MY_DATA", "com.example.app"))
        assertEquals("Read gmail (Google)", Permissions.plain("com.google.android.gm.permission.READ_GMAIL"))
    }
}
