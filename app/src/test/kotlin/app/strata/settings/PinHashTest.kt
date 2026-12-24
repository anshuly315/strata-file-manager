package app.strata.settings

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PinHashTest {
    @Test fun `the same PIN and salt give the same hash, others don't`() {
        val salt = ByteArray(16) { it.toByte() }
        assertArrayEquals(PinHash.of("4821", salt), PinHash.of("4821", salt))
        assertFalse(PinHash.of("4821", salt).contentEquals(PinHash.of("4822", salt)))
        assertFalse(PinHash.of("4821", salt).contentEquals(PinHash.of("4821", ByteArray(16))))
    }

    @Test fun `guessing gets slower and never locks for good`() {
        assertEquals(0L, PinHash.wait(4))
        assertEquals(30_000L, PinHash.wait(5))
        assertEquals(60_000L, PinHash.wait(6))
        assertEquals(3_600_000L, PinHash.wait(500))
    }
}
