package com.bitdesal.tabala.model

import com.bitdesal.tabala.api.PatchField
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class Group(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val contact: String? = null,
    val foundation: Int? = null,
    val history: String? = null,
    val image: FileRef? = null,
    val logo: FileRef? = null,
    val location: GeoPoint? = null,
    val faixa: List<String> = emptyList(),
    val shirt: List<String> = emptyList(),
    val trousers: List<String> = emptyList(),
    val isOwn: Boolean = false,
    val website: String? = null,
    val socialLinks: SocialLinks? = null,
    val eventIds: List<String> = emptyList(),
    val achievementIds: List<String> = emptyList(),
    val memberIds: List<String> = emptyList(),
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class GroupPublic(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val contact: String? = null,
    val foundation: Int? = null,
    val history: String? = null,
    val image: FileRef? = null,
    val logo: FileRef? = null,
    val location: GeoPoint? = null,
    val faixa: List<String> = emptyList(),
    val shirt: List<String> = emptyList(),
    val trousers: List<String> = emptyList(),
    val isOwn: Boolean = false,
    val website: String? = null,
    val socialLinks: SocialLinks? = null,
    val eventIds: List<String> = emptyList(),
    val achievementIds: List<String> = emptyList(),
    val memberIds: List<String> = emptyList(),
)

@Serializable
data class GroupCreate(
    val name: String,
    val subtitle: String? = null,
    val contact: String? = null,
    val foundation: Int? = null,
    val history: String? = null,
    val location: GeoPoint? = null,
    val faixa: List<String> = emptyList(),
    val shirt: List<String> = emptyList(),
    val trousers: List<String> = emptyList(),
    val isOwn: Boolean = false,
    val website: String? = null,
    val socialLinks: SocialLinks? = null,
)

@Serializable
data class GroupPatch(
    val version: Int,
    val name: PatchField<String> = PatchField.Absent,
    val subtitle: PatchField<String> = PatchField.Absent,
    val contact: PatchField<String> = PatchField.Absent,
    val foundation: PatchField<Int> = PatchField.Absent,
    val history: PatchField<String> = PatchField.Absent,
    val location: PatchField<GeoPoint> = PatchField.Absent,
    val faixa: PatchField<List<String>> = PatchField.Absent,
    val shirt: PatchField<List<String>> = PatchField.Absent,
    val trousers: PatchField<List<String>> = PatchField.Absent,
    val isOwn: PatchField<Boolean> = PatchField.Absent,
    val website: PatchField<String> = PatchField.Absent,
    val socialLinks: PatchField<SocialLinks> = PatchField.Absent,
)

@Serializable
data class Achievement(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val year: Int,
    val logo: FileRef? = null,
    val groupId: String? = null,
    val eventId: String? = null,
    val version: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class AchievementPublic(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val year: Int,
    val logo: FileRef? = null,
    val groupId: String? = null,
    val eventId: String? = null,
)

@Serializable
data class AchievementCreate(
    val title: String,
    val subtitle: String? = null,
    val year: Int,
    val groupId: String? = null,
    val eventId: String? = null,
)

@Serializable
data class AchievementPatch(
    val version: Int,
    val title: PatchField<String> = PatchField.Absent,
    val subtitle: PatchField<String> = PatchField.Absent,
    val year: PatchField<Int> = PatchField.Absent,
    val groupId: PatchField<String> = PatchField.Absent,
    val eventId: PatchField<String> = PatchField.Absent,
)
