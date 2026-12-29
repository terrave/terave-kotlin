package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.UnitDetail
import com.example.data.model.UnitIdentifier
import com.example.data.model.UnitListItem
import com.example.data.model.UnitTypeRef
import com.example.data.network.TerraveJsonParser
import com.example.ui.UnitScreenState
import com.example.ui.screens.UnitListCard
import com.example.ui.screens.UnitDetailScreen
import com.example.ui.screens.buildChildSummary
import com.example.ui.theme.TerraveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())
    }

    @Test
    fun `parsePaginatedUnitList handles null code and mixed identifiers`() {
        val raw = """
            {
              "data": [
                {
                  "id": "child-1",
                  "code": null,
                  "name": "Grace Auma",
                  "path": "/root/child-1",
                  "parent_id": "parent-1",
                  "unit_type": {
                    "id": "ut-farmer",
                    "name": "Farmer",
                    "plural_name": "Farmers",
                    "icon": "user",
                    "level_order": 1
                  },
                  "child_type": null,
                  "has_children": false,
                  "children_count": 0,
                  "gardens_count": 2,
                  "identifiers": [
                    { "field_name": "Farmer Name", "value": "Grace Auma" },
                    { "field_name": null, "value": "CM920145" },
                    { "field_name": "Member Number", "value": 4082 },
                    { "field_name": "Phone", "value": null }
                  ],
                  "created_at": "2026-12-01T08:12:00Z"
                }
              ],
              "current_page": 1,
              "last_page": 1,
              "per_page": 50,
              "total": 1
            }
        """.trimIndent()

        val parsed = TerraveJsonParser.parsePaginatedUnitList(raw)
        assertEquals(1, parsed.data.size)
        val item = parsed.data.first()
        assertEquals("", item.code)
        assertEquals(
            listOf(
                UnitIdentifier("Farmer Name", "Grace Auma"),
                UnitIdentifier("", "CM920145"),
                UnitIdentifier("Member Number", "4082")
            ),
            item.identifiers
        )
    }

    @Test
    fun `unit detail child card shows all unlabeled identifiers while default card omits extras`() {
        val farmerType = UnitTypeRef("ut-farmer", "Farmer", "Farmers", "user", 1)
        val childItem = UnitListItem(
            id = "child-1",
            code = "FRM-04",
            name = "Grace Auma",
            path = "/parish/child-1",
            parentId = "parish-1",
            unitType = farmerType,
            childType = null,
            hasChildren = false,
            childrenCount = 0,
            gardensCount = 2,
            identifiers = listOf(
                UnitIdentifier("Farmer Name", "Grace Auma"),
                UnitIdentifier("Farmer ID", "FRM-04"),
                UnitIdentifier("National ID", "CM920145"),
                UnitIdentifier("Phone", "+256772555123")
            ),
            createdAt = "2026-12-01T08:12:00Z"
        )
        val parentDetail = UnitDetail(
            id = "parish-1",
            code = "PAR-04",
            name = "Kabembe",
            path = "/parish",
            parent = null,
            unitType = UnitTypeRef("ut-parish", "Parish", "Parishes", "home", 2),
            childType = farmerType,
            childrenCount = 1,
            gardensCount = 0,
            createdAt = "2026-12-01T08:12:00Z",
            templates = emptyList(),
            identifiers = emptyList()
        )

        composeRule.setContent {
            TerraveTheme {
                UnitDetailScreen(
                    unitId = "parish-1",
                    unitState = UnitScreenState(detail = parentDetail, children = listOf(childItem)),
                    breadcrumb = emptyList(),
                    pendingGardenToMap = null,
                    actionBusy = false,
                    actionError = null,
                    onBack = {},
                    onOpenChild = {},
                    onAddChild = { _, _ -> },
                    onEditProfile = {},
                    onOpenGarden = {},
                    onCreateGarden = { _, _, _ -> },
                    onMapPendingGarden = {},
                    onDismissMapPrompt = {},
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithText("Grace Auma").assertIsDisplayed()
        composeRule.onNodeWithText("CM920145").assertIsDisplayed()
        composeRule.onNodeWithText("+256772555123").assertIsDisplayed()
        composeRule.onNodeWithText("National ID: CM920145").assertDoesNotExist()
        composeRule.onNodeWithText("Phone: +256772555123").assertDoesNotExist()
    }

    @Test
    fun `default UnitListCard keeps extra identifiers hidden`() {
        val farmerType = UnitTypeRef("ut-farmer", "Farmer", "Farmers", "user", 1)
        val item = UnitListItem(
            id = "child-1",
            code = "FRM-04",
            name = "Grace Auma",
            path = "/parish/child-1",
            parentId = "parish-1",
            unitType = farmerType,
            childType = null,
            hasChildren = false,
            childrenCount = 0,
            gardensCount = 2,
            identifiers = listOf(
                UnitIdentifier("Farmer Name", "Grace Auma"),
                UnitIdentifier("National ID", "CM920145")
            ),
            createdAt = "2026-12-01T08:12:00Z"
        )

        composeRule.setContent {
            TerraveTheme {
                UnitListCard(
                    item = item,
                    subtitle = buildChildSummary(item),
                    onClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Grace Auma").assertIsDisplayed()
        composeRule.onNodeWithText("CM920145").assertDoesNotExist()
    }
}
