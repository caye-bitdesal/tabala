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
import com.bitdesal.tabala.model.PositionType
import com.bitdesal.tabala.navigation.ShellNavigationPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class FiguresUiTest {
    @Test
    fun wideEditorShowsTemplateGrid() = runComposeUiTest {
        val vm = TemplateEditorViewModel(FakeTemplates(), listOf(Permission.FIGURES_WRITE), "tpl")
        setContent { TabalaTheme { Surface { TemplateEditorScreen(vm) {} } } }
        waitUntil(timeoutMillis = 5_000) { vm.state.value.template != null && !vm.state.value.busy }
        onNodeWithTag("figure-grid").assertIsDisplayed()
        onNodeWithText("Tower").assertIsDisplayed()
    }

    @Test
    fun repertoireDefaultTemplateSwitchesFloors() = runComposeUiTest {
        val vm = FigureEditorViewModel(
            FakeFigures(), FakeTemplates(), listOf(Permission.FIGURES_READ), "tower",
        )
        setContent { TabalaTheme { Surface { FigureEditorScreen(vm) {} } } }
        waitUntil(timeoutMillis = 5_000) { vm.state.value.figure != null && !vm.state.value.busy }
        onNodeWithTag("figure-level-0").assertIsSelected()
        onNodeWithTag("figure-level-2").performClick()
        onNodeWithTag("figure-level-2").assertIsSelected()
        onNodeWithTag("figure-level-0").assertIsNotSelected()
    }

    @Test
    fun detailLinksRequireReadPermission() {
        val route = "/figures/tower-1"
        assertEquals("tower-1", ShellNavigationPolicy.figureId(route))
        assertEquals("/figures", ShellNavigationPolicy.sectionPath(route))
        assertTrue(ShellNavigationPolicy.canAccessRoute(route, listOf(Permission.FIGURES_READ)))
        assertFalse(ShellNavigationPolicy.canAccessRoute(route, emptyList()))
        assertFalse(ShellNavigationPolicy.canAccessRoute("$route/extra", listOf(Permission.FIGURES_READ)))
        assertEquals("tpl-1", ShellNavigationPolicy.templateId("/figures/templates/tpl-1"))
        assertEquals("/figures", ShellNavigationPolicy.sectionPath("/figures/templates"))
        assertTrue(ShellNavigationPolicy.canAccessRoute("/figures/templates", listOf(Permission.FIGURES_READ)))
        assertNull(ShellNavigationPolicy.figureId("/figures/templates"))
        assertNull(ShellNavigationPolicy.figureId("/figures/templates/tpl-1"))
        assertEquals(FiguresDestination.Templates, ShellNavigationPolicy.figuresDestination("/figures/templates"))
        assertEquals(
            FiguresDestination.TemplateDetail("tpl-1"),
            ShellNavigationPolicy.figuresDestination("/figures/templates/tpl-1"),
        )
    }

    @Test
    fun boardHasOnlyCreateActionAndGridHandlesTapAndDragAtPhoneWidth() = runComposeUiTest {
        val now = Instant.parse("2026-01-01T00:00:00Z")
        val centerCell = Cell(0, 0, 0)
        val draft = mapOf(centerCell to GridOccupant(positionTypeId = "bases", x = 0, y = 0, z = 0))
        var created = false
        var selected: Cell? = null
        var moved: Pair<Cell, Cell>? = null
        setContent {
            TabalaTheme {
                Surface {
                    Column(Modifier.width(360.dp)) {
                        FigureActions(FiguresUiState(true, false), false, { created = true }, {}, { error("Unexpected type action") })
                        FigureGrid(
                            draft, centerCell, listOf(PositionType("bases", "Bases", 1, now, now)), emptyList(),
                            true, true, { selected = it }, { from, to -> moved = from to to },
                        )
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

    @Test
    fun lineupEditorOpensMemberPickerOnPositionClickAndAssignsPerson() = runComposeUiTest {
        val fakeLineups = FakeLineups()
        val vm = LineupEditorViewModel(
            fakeLineups,
            listOf(Permission.FIGURES_READ, Permission.FIGURES_WRITE, Permission.USERS_READ),
            "lu",
        )
        setContent {
            TabalaTheme {
                Surface {
                    LineupEditorDialog(vm = vm, canWrite = true, delete = {}, close = {})
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { vm.state.value.lineup != null && !vm.state.value.busy }
        // Click directly on the occupied slot at (0, 0, 0) in the center of the grid
        onNodeWithTag("figure-grid", useUnmergedTree = true).performTouchInput { click(center) }
        onNodeWithText("Anna").assertIsDisplayed().performClick()
        runOnIdle {
            assertEquals("m-anna", vm.state.value.draft[Cell(0, 0, 0)]?.userId)
            assertTrue(vm.state.value.dirty)
        }
    }
}
