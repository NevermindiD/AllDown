package it.uvd.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TwoPaneTest {
    private fun layout(width: Dp, check: (formBottom: Dp, formRight: Dp, listTop: Dp, listLeft: Dp) -> Unit) = runComposeUiTest {
        setContent {
            Box(Modifier.size(width, 600.dp)) {
                TwoPane({ Box(it.height(50.dp).testTag("form")) }, { Box(it.height(50.dp).testTag("list")) })
            }
        }
        val f = onNodeWithTag("form").getBoundsInRoot()
        val l = onNodeWithTag("list").getBoundsInRoot()
        check(f.bottom, f.right, l.top, l.left)
    }

    @Test
    fun sideBySideWhenRoomy() = layout(1000.dp) { _, formRight, _, listLeft -> assertTrue(listLeft >= formRight) }

    @Test
    fun stackedOnPhoneSideways() = layout(620.dp) { formBottom, _, listTop, _ -> assertTrue(listTop >= formBottom) } // Mi A3 landscape minus the rail
}
