package com.bitdesal.tabala.i18n

import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getString
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.app_name
import tabala.app.shared.generated.resources.nav_calendar
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LanguageResourcesTest {
    @Test
    fun `explicit language selects the right Compose strings independently of the system`() = runTest {
        for ((locale, expected) in mapOf(
            PreferredLocale.CA to "Calendari",
            PreferredLocale.ES to "Calendario",
            PreferredLocale.EN to "Calendar",
        )) {
            val environment = languageResources(locale, 1f, false)
            assertEquals(expected, getString(environment, Res.string.nav_calendar))
            assertEquals("Muixeranga d'Elx", getString(environment, Res.string.app_name))
        }
    }

    @Test
    fun `translated bundles have identical keys and format arguments without fallback`() {
        val default = signatures("values")
        assertEquals(default, signatures("values-es"))
        assertEquals(default, signatures("values-en"))
    }

    private fun signatures(folder: String): Map<String, List<String>> {
        val source = File("src/commonMain/composeResources/$folder/strings.xml")
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(source).getElementsByTagName("string")
        val placeholders = Regex("""%\d+\$[a-zA-Z]""")
        return (0 until strings.length).associate { index ->
            val node = strings.item(index)
            val key = node.attributes.getNamedItem("name").nodeValue
            assertTrue(node.textContent.isNotBlank(), "$folder/$key")
            key to placeholders.findAll(node.textContent).map { it.value }.sorted().toList()
        }
    }
}
