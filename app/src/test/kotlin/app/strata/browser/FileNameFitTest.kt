package app.strata.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNameFitTest {
    @Test fun findsTheLongestStartWhateverTheGuess() {
        for (most in 0..40) for (answer in 0..most) for (guess in listOf(-5, 0, 1, answer - 1, answer, answer + 1, most, most + 9)) {
            assertEquals("most $most guess $guess", answer, longestFit(most, guess) { it <= answer })
        }
    }

    @Test fun neverAsksOutsideTheNameAndNeverAboutNothing() {
        for (most in 0..40) for (answer in 0..most) for (guess in 0..most) longestFit(most, guess) {
            assertTrue("asked about $it of $most", it in 1..most)
            it <= answer
        }
    }

    @Test fun aGoodGuessNeedsOnlyTwoLayouts() {
        var asked = 0
        assertEquals(17, longestFit(60, 17) { asked++; it <= 17 })
        assertEquals(2, asked)
    }

    @Test fun breaksAreOfferedAfterSeparatorsAndHumps() {
        assertEquals("Owner​Manual_​2026.​pdf", breakableName("OwnerManual_2026.pdf"))
        assertEquals("a.pdf", breakableName("a.pdf"))
    }
}
