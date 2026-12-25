package app.strata.elevated

import org.junit.Assert.assertTrue
import org.junit.Test

/** The shell line that starts the helper. What it does on a phone was checked by hand; this keeps what made it work. */
class HelperCommandTest {
    private val start = HelperCommand.start("/data/app/x/base.apk", "dev.anshul.strata", 0)
    private val restart = HelperCommand.restart("dev.anshul.strata", 0)

    @Test fun adbDoesNotClearTheHelperAway() {
        // Ending right after "&" left Android 17 no helper: the shell has to stay until it has cut itself loose.
        assertTrue(start, Regex("""app_process .* & sleep [1-9]$""").containsMatchIn(start))
        assertTrue(restart, Regex("""& sleep [1-9]; \}$""").containsMatchIn(restart))
    }

    @Test fun anOlderHelperIsStoppedFirst() {
        // By process name, and by the name it was started with, which is the one that Android 17 still shows.
        assertTrue(start, start.indexOf("kill $(pidof strata_helper)") in 0 until start.indexOf("app_process"))
        assertTrue(start, start.startsWith("pkill -x strata_helper"))
    }

    @Test fun startsTheClassTheShrinkerKeeps() {
        assertTrue(start, "app.strata.elevated.HelperMain dev.anshul.strata 0" in start)
        assertTrue(java.io.File("proguard-rules.pro").readText().contains("-keep class app.strata.elevated.HelperMain "))
    }
}
