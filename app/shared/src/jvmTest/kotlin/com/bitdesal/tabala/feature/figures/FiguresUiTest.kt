package com.bitdesal.tabala.feature.figures

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import com.bitdesal.tabala.ui.theme.TabalaTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.model.Figure
import com.bitdesal.tabala.model.PositionInput
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.navigation.ShellNavigationPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class FiguresUiTest {
    @Test
    fun wideEditorShowsMemberAndPositionControls() = runComposeUiTest {
        val vm = FigureEditorViewModel(FakeFigures(), listOf(Permission.FIGURES_WRITE, Permission.USERS_READ), "tower")
        setContent { TabalaTheme { Surface { FigureEditorScreen(vm) {} } } }
        waitUntil(timeoutMillis = 5_000) { vm.state.value.figure != null && !vm.state.value.busy }
        onNodeWithTag("figure-grid").assertIsDisplayed()
        onNodeWithText("Test").assertIsDisplayed()
        onNodeWithText("8").assertIsDisplayed()
    }

    @Test
    fun detailLinksRequireReadPermission() {
        val route = "/figures/tower-1"
        assertEquals("tower-1", ShellNavigationPolicy.figureId(route))
        assertEquals("/figures", ShellNavigationPolicy.sectionPath(route))
        assertTrue(ShellNavigationPolicy.canAccessRoute(route, listOf(Permission.FIGURES_READ)))
        assertFalse(ShellNavigationPolicy.canAccessRoute(route, emptyList()))
        assertFalse(ShellNavigationPolicy.canAccessRoute("$route/extra", listOf(Permission.FIGURES_READ)))
    }

    @Test
    fun boardHasOnlyCreateActionAndGridHandlesTapAndDragAtPhoneWidth() = runComposeUiTest {
        val now = Instant.parse("2026-01-01T00:00:00Z")
        val centerCell = Cell(0, 0, 0)
        val state = FigureEditorUiState(
            canWrite = true, figure = Figure("tower", "Tower", version = 1, createdAt = now, updatedAt = now),
            types = listOf(PositionType("bases", "Bases", 1, now, now)),
            draft = mapOf(centerCell to PositionInput(positionTypeId = "bases", x = 0, y = 0, z = 0)),
        )
        var created = false
        var selected: Cell? = null
        var moved: Pair<Cell, Cell>? = null
        setContent {
            TabalaTheme {
                Surface {
                    Column(Modifier.width(360.dp)) {
                        FigureActions(FiguresUiState(true, false), { created = true }, { error("Unexpected type action") })
                        FigureGrid(state, { selected = it }, { from, to -> moved = from to to })
                    }
                }
            }
        }
        val actions = onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("figure-actions")))
        actions.assertCountEquals(1)
        actions[0].performClick()
        runOnIdle { assertTrue(created) }
        val grid = onNodeWithTag("figure-grid")
        grid.performTouchInput { click(center + Offset(72.dp.toPx(), 0f)) }
        runOnIdle { assertEquals(Cell(1, 0, 0), selected) }
        grid.performTouchInput { swipe(center, center + Offset(0f, 72.dp.toPx()), 350) }
        runOnIdle { assertEquals(centerCell to Cell(0, 1, 0), moved) }
    }
}
