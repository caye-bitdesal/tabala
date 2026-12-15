package com.bitdesal.tabala.api

import com.bitdesal.tabala.model.enums.AccountRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiPrimitivesTest {

    @Serializable
    private data class MoneyHolder(
        val amount: MoneyCents,
    )

    @Serializable
    private data class SamplePatch(
        val version: Int,
        val name: PatchField<String> = PatchField.Absent,
        val nickname: PatchField<String> = PatchField.Absent,
        val price: PatchField<MoneyCents> = PatchField.Absent,
        val tags: PatchField<List<String>> = PatchField.Absent,
    )

    @Test
    fun `MoneyCents serializes to 2 decimal places without quotes`() {
        assertEquals("""{"amount":450.00}""", TabalaJson.encodeToString(MoneyHolder(MoneyCents(45000))))
        assertEquals("""{"amount":0.00}""", TabalaJson.encodeToString(MoneyHolder(MoneyCents.ZERO)))
        assertEquals("""{"amount":0.05}""", TabalaJson.encodeToString(MoneyHolder(MoneyCents(5))))
        assertEquals("""{"amount":12.30}""", TabalaJson.encodeToString(MoneyHolder(MoneyCents(1230))))
        assertEquals("""{"amount":-12.34}""", TabalaJson.encodeToString(MoneyHolder(MoneyCents(-1234))))
    }

    @Test
    fun `MoneyCents parses integer, 1-dp, and 2-dp JSON numbers accurately`() {
        assertEquals(MoneyCents(45000), TabalaJson.decodeFromString<MoneyHolder>("""{"amount":450}""").amount)
        assertEquals(MoneyCents(45050), TabalaJson.decodeFromString<MoneyHolder>("""{"amount":450.5}""").amount)
        assertEquals(MoneyCents(45000), TabalaJson.decodeFromString<MoneyHolder>("""{"amount":450.00}""").amount)
        assertEquals(MoneyCents(5), TabalaJson.decodeFromString<MoneyHolder>("""{"amount":0.05}""").amount)
        assertEquals(MoneyCents(0), TabalaJson.decodeFromString<MoneyHolder>("""{"amount":0}""").amount)
    }

    @Test
    fun `MoneyCents rejects more than 2 decimal places or string values`() {
        assertFailsWith<SerializationException> {
            TabalaJson.decodeFromString<MoneyHolder>("""{"amount":450.123}""")
        }
        assertFailsWith<SerializationException> {
            TabalaJson.decodeFromString<MoneyHolder>("""{"amount":"450.00"}""")
        }
        assertFailsWith<SerializationException> {
            TabalaJson.decodeFromString<MoneyHolder>("""{"amount":"abc"}""")
        }
        assertFailsWith<SerializationException> {
            TabalaJson.decodeFromString<MoneyHolder>("""{"amount":true}""")
        }
    }

    @Test
    fun `PatchField distinguishes Absent, Null, and Value on encode and decode`() {
        val patch = SamplePatch(
            version = 3,
            name = PatchField.Value("Toni"),
            nickname = PatchField.Null,
            price = PatchField.Value(MoneyCents(1500)),
            // tags left as PatchField.Absent
        )

        val encoded = TabalaJson.encodeToString(patch)
        assertEquals("""{"version":3,"name":"Toni","nickname":null,"price":15.00}""", encoded)

        val decoded = TabalaJson.decodeFromString<SamplePatch>(encoded)
        assertEquals(3, decoded.version)
        assertEquals(PatchField.Value("Toni"), decoded.name)
        assertEquals(PatchField.Null, decoded.nickname)
        assertEquals(PatchField.Value(MoneyCents(1500)), decoded.price)
        assertEquals(PatchField.Absent, decoded.tags)
    }

    @Test
    fun `PatchField decodes omitted keys as Absent and explicit null as Null`() {
        val minimal = TabalaJson.decodeFromString<SamplePatch>("""{"version":1,"unknownKey":"ignored"}""")
        assertEquals(PatchField.Absent, minimal.name)
        assertEquals(PatchField.Absent, minimal.nickname)
        assertEquals(PatchField.Absent, minimal.price)
        assertEquals(PatchField.Absent, minimal.tags)

        val clearing = TabalaJson.decodeFromString<SamplePatch>(
            """{"version":2,"price":null,"tags":["a","b"]}""",
        )
        assertEquals(PatchField.Absent, clearing.name)
        assertEquals(PatchField.Null, clearing.price)
        assertEquals(PatchField.Value(listOf("a", "b")), clearing.tags)
    }

    @Test
    fun `ApiErrorResponse, HealthResponse, and PagedResponse round-trip cleanly`() {
        val error = ApiErrorResponse(
            ApiErrorDetail(
                code = ErrorCodes.VERSION_CONFLICT,
                message = "El registre ha canviat.",
                fields = mapOf("version" to "conflict"),
                current = buildJsonObject { put("version", JsonPrimitive(4)) },
            ),
        )
        val decodedError = TabalaJson.decodeFromString<ApiErrorResponse>(TabalaJson.encodeToString(error))
        assertEquals(error, decodedError)
        assertEquals(ErrorCodes.VERSION_CONFLICT, decodedError.code)

        val health = HealthResponse(status = "ok", version = "1.0.0", db = "ok")
        assertEquals(health, TabalaJson.decodeFromString<HealthResponse>(TabalaJson.encodeToString(health)))

        val page = PagedResponse(items = listOf("a", "b"), page = 1, perPage = 50, totalItems = 2, totalPages = 1)
        assertEquals(
            page,
            TabalaJson.decodeFromString<PagedResponse<String>>(TabalaJson.encodeToString(page)),
        )
    }

    @Test
    fun `permissionsForRole matches all rows of section 6_1_1`() {
        val member = permissionsForRole(AccountRole.MEMBER)
        assertEquals(
            setOf(
                Permission.ORG_CHART_READ,
                Permission.EVENTS_READ,
                Permission.FIGURES_READ,
                Permission.GROUPS_READ,
            ),
            member,
        )

        val technical = permissionsForRole(AccountRole.TECHNICAL)
        assertEquals(
            setOf(
                Permission.ORG_CHART_READ,
                Permission.EVENTS_READ,
                Permission.EVENTS_WRITE,
                Permission.USERS_READ,
                Permission.FIGURES_READ,
                Permission.FIGURES_WRITE,
                Permission.POSITION_TYPES_WRITE,
                Permission.GROUPS_READ,
                Permission.ACHIEVEMENTS_WRITE,
                Permission.ATTENDANCE_WRITE,
            ),
            technical,
        )

        val board = permissionsForRole(AccountRole.BOARD)
        assertTrue(Permission.CONTRACTS_WRITE in board)
        assertTrue(Permission.INVENTORY_WRITE in board)
        assertTrue(Permission.USERS_WRITE in board)
        assertTrue(Permission.DOCUMENTS_WRITE in board)
        assertTrue(Permission.GROUPS_WRITE in board)
        assertTrue(Permission.CONFIG_WRITE in board)
        assertFalse(Permission.POSITION_TYPES_WRITE in board)
        assertFalse(Permission.ACCOUNTS_ADMIN in board)
        assertEquals(18, board.size)

        val admin = permissionsForRole(AccountRole.ADMIN)
        assertEquals(Permission.ALL, admin)
        assertEquals(20, admin.size)
        assertTrue(Permission.POSITION_TYPES_WRITE in admin)
        assertTrue(Permission.ACCOUNTS_ADMIN in admin)
    }
}
