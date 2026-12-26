package app.strata

import androidx.compose.ui.AndroidComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalComposeUiApi::class)
class ScreenReaderPlaceTest {
    @After fun asBefore() = ScreenReaderPlace.reader(false)

    @Test fun aScrollDoesNotMoveAScreenReaderToTheKeyboardsPlace() {
        ScreenReaderPlace.reader(true)
        assertFalse(AndroidComposeUiFlags.isScrollAccessibilityFocusEventEnabled)
    }

    @Test fun magnifiersKeepFollowingTheKeyboardWithoutAReader() {
        ScreenReaderPlace.reader(true)
        ScreenReaderPlace.reader(false)
        assertTrue(AndroidComposeUiFlags.isScrollAccessibilityFocusEventEnabled)
    }
}
