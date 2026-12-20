package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.Achievement
import com.bitdesal.tabala.model.AchievementCreate
import com.bitdesal.tabala.model.AchievementPatch
import com.bitdesal.tabala.model.AchievementPublic
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.Group
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.GroupPatch
import com.bitdesal.tabala.model.GroupPublic
import kotlinx.serialization.KSerializer
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class GroupsAchievementsApiTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val now = Instant.parse("2026-06-15T12:00:00Z")
    private val fileRef = FileRef(
        id = "file-1",
        url = "https://api.muixerangadelx.com/api/v1/files/file-1/logo.webp",
        contentType = "image/webp",
        size = 1200,
    )
    private val group = Group(
        id = "g/1",
        name = "Muixeranga d'Elx",
        isOwn = true,
        version = 1,
        createdAt = now,
        updatedAt = now,
    )
    private val achievement = Achievement(
        id = "a 1",
        title = "Diada",
        year = 2024,
        groupId = group.id,
        version = 1,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun `group and achievement methods hit the private and public routes`() = runTest {
        val seen = mutableListOf<Pair<HttpMethod, String>>()
        val engine = MockEngine { request ->
            seen += request.method to request.url.encodedPath
            val authed = request.headers[HttpHeaders.Authorization]
            val publicCall = request.url.encodedPath.startsWith("/api/v1/public/")
            if (publicCall) {
                assertNull(authed)
            } else {
                assertEquals("Bearer token-xyz", authed)
            }
            when (request.method) {
                HttpMethod.Delete -> respond("", HttpStatusCode.NoContent)
                HttpMethod.Put -> {
                    val body = request.body.toByteArray().decodeToString()
                    assertTrue(body.contains("logo.png"))
                    respond(TabalaJson.encodeToString(fileRef), HttpStatusCode.OK, jsonHeaders)
                }
                else -> respond(bodyFor(request.method, request.url.encodedPath), HttpStatusCode.OK, jsonHeaders)
            }
        }
        val api = MuixerangaApi(
            baseUrl = "https://api.muixerangadelx.com",
            httpClient = createTabalaHttpClient(engine),
            accessTokenProvider = { "token-xyz" },
        )

        val listed = api.listGroups(GroupQuery(page = 2, perPage = 10))
        assertEquals(group.id, listed.items.single().id)
        assertEquals(group, api.getGroup(group.id))
        assertEquals(group.name, api.createGroup(GroupCreate(name = group.name, isOwn = true)).name)
        assertEquals(
            group.name,
            api.patchGroup(group.id, GroupPatch(version = 1, name = PatchField.Value(group.name))).name,
        )
        api.deleteGroup(group.id)
        assertEquals(fileRef, api.uploadGroupLogo(group.id, byteArrayOf(1), "logo.png", "image/png"))
        api.deleteGroupLogo(group.id)
        assertEquals(fileRef, api.uploadGroupImage(group.id, byteArrayOf(1), "logo.png", "image/png"))
        api.deleteGroupImage(group.id)

        val achievements = api.listAchievements(AchievementQuery(groupId = group.id, year = 2024, sort = "-year"))
        assertEquals(achievement.id, achievements.items.single().id)
        assertEquals(achievement, api.getAchievement(achievement.id))
        assertEquals(achievement.title, api.createAchievement(AchievementCreate(title = "Diada", year = 2024)).title)
        assertEquals(
            achievement.title,
            api.patchAchievement(achievement.id, AchievementPatch(version = 1, title = PatchField.Value("Diada"))).title,
        )
        api.deleteAchievement(achievement.id)
        assertEquals(fileRef, api.uploadAchievementLogo(achievement.id, byteArrayOf(1), "logo.png", "image/png"))
        api.deleteAchievementLogo(achievement.id)

        val publicGroups = api.listPublicGroups()
        assertEquals(group.name, publicGroups.items.single().name)
        assertEquals(group.id, api.getPublicGroup(group.id).id)
        val publicAchievements = api.listPublicAchievements(AchievementQuery(groupId = group.id, year = 2024))
        assertEquals(achievement.title, publicAchievements.items.single().title)

        val listRequest = engine.requestHistory.first { it.url.encodedPath == "/api/v1/groups" }
        assertEquals("2", listRequest.url.parameters["page"])
        assertEquals("10", listRequest.url.parameters["perPage"])
        val achievementList = engine.requestHistory.first { it.url.encodedPath == "/api/v1/achievements" }
        assertEquals(group.id, achievementList.url.parameters["groupId"])
        assertEquals("2024", achievementList.url.parameters["year"])
        assertEquals("-year", achievementList.url.parameters["sort"])

        assertEquals(
            listOf(
                HttpMethod.Get to "/api/v1/groups",
                HttpMethod.Get to "/api/v1/groups/g%2F1",
                HttpMethod.Post to "/api/v1/groups",
                HttpMethod.Patch to "/api/v1/groups/g%2F1",
                HttpMethod.Delete to "/api/v1/groups/g%2F1",
                HttpMethod.Put to "/api/v1/groups/g%2F1/logo",
                HttpMethod.Delete to "/api/v1/groups/g%2F1/logo",
                HttpMethod.Put to "/api/v1/groups/g%2F1/image",
                HttpMethod.Delete to "/api/v1/groups/g%2F1/image",
                HttpMethod.Get to "/api/v1/achievements",
                HttpMethod.Get to "/api/v1/achievements/a%201",
                HttpMethod.Post to "/api/v1/achievements",
                HttpMethod.Patch to "/api/v1/achievements/a%201",
                HttpMethod.Delete to "/api/v1/achievements/a%201",
                HttpMethod.Put to "/api/v1/achievements/a%201/logo",
                HttpMethod.Delete to "/api/v1/achievements/a%201/logo",
                HttpMethod.Get to "/api/v1/public/groups",
                HttpMethod.Get to "/api/v1/public/groups/g%2F1",
                HttpMethod.Get to "/api/v1/public/achievements",
            ),
            seen,
        )
    }

    private fun bodyFor(method: HttpMethod, path: String): String = when {
        path.startsWith("/api/v1/public/groups") && !path.endsWith("/groups") ->
            TabalaJson.encodeToString(GroupPublic.serializer(), GroupPublic(id = group.id, name = group.name, isOwn = true))
        path == "/api/v1/public/groups" -> page(GroupPublic.serializer(), GroupPublic(id = group.id, name = group.name, isOwn = true))
        path.startsWith("/api/v1/public/achievements") ->
            page(AchievementPublic.serializer(), AchievementPublic(id = achievement.id, title = achievement.title, year = 2024))
        path.startsWith("/api/v1/groups/") && method != HttpMethod.Post -> TabalaJson.encodeToString(group)
        path == "/api/v1/groups" && method == HttpMethod.Get -> page(Group.serializer(), group)
        path == "/api/v1/groups" -> TabalaJson.encodeToString(group)
        path.startsWith("/api/v1/achievements/") -> TabalaJson.encodeToString(achievement)
        path == "/api/v1/achievements" && method == HttpMethod.Get -> page(Achievement.serializer(), achievement)
        else -> TabalaJson.encodeToString(achievement)
    }

    private fun <T> page(serializer: KSerializer<T>, item: T): String =
        TabalaJson.encodeToString(
            PagedResponse.serializer(serializer),
            PagedResponse(items = listOf(item), page = 1, perPage = 50, totalItems = 1, totalPages = 1),
        )
}
