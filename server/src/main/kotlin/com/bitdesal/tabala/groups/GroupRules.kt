package com.bitdesal.tabala.groups

import com.bitdesal.tabala.api.PagedResponse
import com.bitdesal.tabala.api.PatchField
import com.bitdesal.tabala.model.GeoPoint
import com.bitdesal.tabala.model.GroupCreate
import com.bitdesal.tabala.model.GroupPatch
import com.bitdesal.tabala.model.SocialLinks
import com.bitdesal.tabala.users.invalid
import com.bitdesal.tabala.validation.FieldValidators
import com.bitdesal.tabala.validation.OrgAndRepertoireValidator

internal const val GROUP_YEAR_MIN = 1000
internal const val GROUP_YEAR_MAX = 9999

private val HTTP_URL = Regex("^https?://\\S+$")
private val SOCIAL_VALUE = Regex("^(https?://\\S+|@?[A-Za-z0-9._/-]{1,200})$")

private val ACHIEVEMENT_SORT_KEYS = setOf("year", "title")

data class GroupListFilter(
    val page: Int = 1,
    val perPage: Int = 50,
) {
    init {
        if (page < 1 || perPage !in 1..200) invalid()
    }
}

data class AchievementListFilter(
    val page: Int = 1,
    val perPage: Int = 50,
    val groupId: String = "",
    val year: Int? = null,
    val sort: String = "-year",
) {
    init {
        if (page < 1 || perPage !in 1..200) invalid()
        if (sort.removePrefix("-") !in ACHIEVEMENT_SORT_KEYS) invalid(mapOf("sort" to "invalid"))
        if (year != null && year !in GROUP_YEAR_MIN..GROUP_YEAR_MAX) invalid(mapOf("year" to "invalid_year"))
    }
}

internal data class GroupWrite(
    val name: String,
    val subtitle: String?,
    val contact: String?,
    val foundation: Int?,
    val history: String?,
    val location: GeoPoint?,
    val faixa: List<String>,
    val shirt: List<String>,
    val trousers: List<String>,
    val isOwn: Boolean,
    val website: String?,
    val socialLinks: SocialLinks?,
)

internal data class AchievementWrite(
    val title: String,
    val subtitle: String?,
    val year: Int,
    val groupId: String?,
    val eventId: String?,
)

internal fun validatedGroupCreate(input: GroupCreate): GroupWrite {
    val errors = OrgAndRepertoireValidator.validateGroupCreate(input).errors.toMutableMap()
    val website = FieldValidators.trimToNull(input.website)
    val social = input.socialLinks?.normalized()
    errors += extraGroupErrors(input.foundation, website, social, input.location)
    if (errors.isNotEmpty()) invalid(errors)
    return GroupWrite(
        name = FieldValidators.trim(input.name),
        subtitle = FieldValidators.trimToNull(input.subtitle),
        contact = FieldValidators.trimToNull(input.contact),
        foundation = input.foundation,
        history = FieldValidators.trimToNull(input.history),
        location = input.location,
        faixa = input.faixa.normalizedColors(),
        shirt = input.shirt.normalizedColors(),
        trousers = input.trousers.normalizedColors(),
        isOwn = input.isOwn,
        website = website,
        socialLinks = social,
    )
}

internal fun validatedGroupPatch(current: GroupWrite, patch: GroupPatch): GroupWrite {
    val errors = OrgAndRepertoireValidator.validateGroupPatch(patch).errors.toMutableMap()
    if (patch.isOwn is PatchField.Null) errors["isOwn"] = "required"
    if (errors.isNotEmpty()) invalid(errors)
    val merged = current.merge(patch)
    val extra = extraGroupErrors(merged.foundation, merged.website, merged.socialLinks, merged.location)
    if (extra.isNotEmpty()) invalid(extra)
    return merged
}

internal fun validatedAchievementWrite(
    title: String,
    subtitle: String?,
    year: Int,
    groupId: String?,
    eventId: String?,
): AchievementWrite {
    val errors = mutableMapOf<String, String>()
    val trimmedTitle = FieldValidators.trim(title)
    if (trimmedTitle.isEmpty()) errors["title"] = "required"
    if (year !in GROUP_YEAR_MIN..GROUP_YEAR_MAX) errors["year"] = "invalid_year"
    if (errors.isNotEmpty()) invalid(errors)
    return AchievementWrite(
        title = trimmedTitle,
        subtitle = FieldValidators.trimToNull(subtitle),
        year = year,
        groupId = FieldValidators.trimToNull(groupId),
        eventId = FieldValidators.trimToNull(eventId),
    )
}

internal fun <T> paginate(ids: List<String>, page: Int, perPage: Int, load: (String) -> T): PagedResponse<T> {
    val offset = ((page - 1L) * perPage).coerceAtMost(ids.size.toLong()).toInt()
    val items = ids.subList(offset, minOf(offset + perPage, ids.size)).map(load)
    val totalPages = if (ids.isEmpty()) 0 else (ids.size + perPage - 1) / perPage
    return PagedResponse(items, page, perPage, ids.size, totalPages)
}

internal fun Boolean.sqlBit(): Long = if (this) 1L else 0L

internal fun Throwable.isOwnGroupConflict(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        val message = current.message.orEmpty()
        if ("groups_single_own" in message || "groups.is_own" in message) return true
        current = current.cause
    }
    return false
}

private fun GroupWrite.merge(patch: GroupPatch): GroupWrite = GroupWrite(
    name = when (val field = patch.name) {
        PatchField.Absent -> name
        PatchField.Null -> invalid(mapOf("name" to "required"))
        is PatchField.Value -> FieldValidators.trim(field.value)
    },
    subtitle = patch.subtitle.resolveOptional(subtitle),
    contact = patch.contact.resolveOptional(contact),
    foundation = patch.foundation.resolveNullable(foundation),
    history = patch.history.resolveOptional(history),
    location = patch.location.resolveNullable(location),
    faixa = patch.faixa.resolveColors(faixa),
    shirt = patch.shirt.resolveColors(shirt),
    trousers = patch.trousers.resolveColors(trousers),
    isOwn = when (val field = patch.isOwn) {
        PatchField.Absent -> isOwn
        PatchField.Null -> invalid(mapOf("isOwn" to "required"))
        is PatchField.Value -> field.value
    },
    website = when (val field = patch.website) {
        PatchField.Absent -> website
        PatchField.Null -> null
        is PatchField.Value -> FieldValidators.trimToNull(field.value)
    },
    socialLinks = when (val field = patch.socialLinks) {
        PatchField.Absent -> socialLinks
        PatchField.Null -> null
        is PatchField.Value -> field.value.normalized()
    },
)

private fun extraGroupErrors(
    foundation: Int?,
    website: String?,
    social: SocialLinks?,
    location: GeoPoint?,
): Map<String, String> {
    val errors = mutableMapOf<String, String>()
    if (foundation != null && foundation !in GROUP_YEAR_MIN..GROUP_YEAR_MAX) {
        errors["foundation"] = "invalid_year"
    }
    if (website != null && !HTTP_URL.matches(website)) errors["website"] = "invalid_url"
    social?.instagram?.let { validateSocial(errors, "socialLinks.instagram", it) }
    social?.facebook?.let { validateSocial(errors, "socialLinks.facebook", it) }
    social?.x?.let { validateSocial(errors, "socialLinks.x", it) }
    social?.youtube?.let { validateSocial(errors, "socialLinks.youtube", it) }
    if (location != null) {
        if (location.latitude !in -90.0..90.0) errors["location.latitude"] = "out_of_range"
        if (location.longitude !in -180.0..180.0) errors["location.longitude"] = "out_of_range"
    }
    return errors
}

private fun validateSocial(errors: MutableMap<String, String>, field: String, value: String) {
    if (!SOCIAL_VALUE.matches(value)) errors[field] = "invalid_url"
}

private fun SocialLinks.normalized(): SocialLinks? {
    val links = SocialLinks(
        instagram = FieldValidators.trimToNull(instagram),
        facebook = FieldValidators.trimToNull(facebook),
        x = FieldValidators.trimToNull(x),
        youtube = FieldValidators.trimToNull(youtube),
    )
    return links.takeUnless {
        it.instagram == null && it.facebook == null && it.x == null && it.youtube == null
    }
}

private fun List<String>.normalizedColors(): List<String> = map { it.trim() }

private fun PatchField<String>.resolveOptional(current: String?): String? = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> FieldValidators.trimToNull(value)
}

private fun <T> PatchField<T>.resolveNullable(current: T?): T? = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> null
    is PatchField.Value -> value
}

private fun PatchField<List<String>>.resolveColors(current: List<String>): List<String> = when (this) {
    PatchField.Absent -> current
    PatchField.Null -> emptyList()
    is PatchField.Value -> value.normalizedColors()
}
