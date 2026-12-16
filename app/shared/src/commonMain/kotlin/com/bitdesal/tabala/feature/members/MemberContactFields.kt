package com.bitdesal.tabala.feature.members

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.ui.theme.TabalaColors
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.*

@Composable
private fun RelationshipChoice(current: Relationship?, change: (Relationship?) -> Unit) {
    val locale = LocalLanguage.current
    val none = stringResource(Res.string.profile_option_none)
    Option(Res.string.profile_field_emergency_relationship, current, listOf(null) + Relationship.entries,
        { it?.label(locale) ?: none }, change)
}

@Composable
internal fun ContactFields(m: UserCreate, change: (UserCreate) -> Unit) {
    val address = m.address ?: PostalAddress()
    val contact = m.emergencyContact ?: EmergencyContact()
    MemberFormSection(Res.string.members_contact_section, Res.string.members_contact_hint) {
        MemberField(Res.string.profile_field_phone, m.phoneNumber) { change(m.copy(phoneNumber = it.ifBlank { null })) }
        MemberField(Res.string.profile_field_street, address.street) {
            change(m.copy(address = address.copy(street = it.ifBlank { null })))
        }
        MemberField(Res.string.profile_field_postal_code, address.postalCode) {
            change(m.copy(address = address.copy(postalCode = it.ifBlank { null })))
        }
        MemberField(Res.string.profile_field_city, address.city) {
            change(m.copy(address = address.copy(city = it.ifBlank { null })))
        }
        MemberField(Res.string.profile_field_province, address.province) {
            change(m.copy(address = address.copy(province = it.ifBlank { null })))
        }
    }
    HorizontalDivider(color = TabalaColors.BorderLight)
    MemberFormSection(Res.string.members_emergency_section, Res.string.members_emergency_hint) {
        MemberField(Res.string.profile_field_emergency_name, contact.name) {
            change(m.copy(emergencyContact = contact.copy(name = it.ifBlank { null })))
        }
        RelationshipChoice(contact.relationship) { change(m.copy(emergencyContact = contact.copy(relationship = it))) }
        MemberField(Res.string.profile_field_emergency_phone, contact.phone) {
            change(m.copy(emergencyContact = contact.copy(phone = it.ifBlank { null })))
        }
    }
}

@Composable
internal fun GuardianFields(m: UserCreate, change: (UserCreate) -> Unit) {
    m.guardians.forEachIndexed { index, guardian ->
        fun update(value: UserGuardian) = change(m.copy(guardians = m.guardians.toMutableList().apply { set(index, value) }))
        MemberField(Res.string.members_name, guardian.name) { update(guardian.copy(name = it)) }
        RelationshipChoice(guardian.relationship) { update(guardian.copy(relationship = it)) }
        MemberField(Res.string.profile_field_phone, guardian.phone) { update(guardian.copy(phone = it.ifBlank { null })) }
        MemberField(Res.string.members_email, guardian.email) { update(guardian.copy(email = it.ifBlank { null })) }
        TextButton(onClick = { change(m.copy(guardians = m.guardians.filterIndexed { i, _ -> i != index })) }) {
            Text(stringResource(Res.string.members_remove))
        }
        HorizontalDivider()
    }
    OutlinedButton(onClick = { change(m.copy(guardians = m.guardians + UserGuardian(name = ""))) }) {
        Text(stringResource(Res.string.members_add_guardian))
    }
}

@Composable
private fun ConsentToggle(label: StringResource, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = change)
        Text(stringResource(label))
    }
}

@Composable
internal fun ConsentFields(consent: UserConsent, change: (UserConsent) -> Unit) {
    ConsentToggle(Res.string.members_processing, consent.dataProcessing) { change(consent.copy(dataProcessing = it)) }
    ConsentToggle(Res.string.profile_consent_public_profile, consent.publicProfile) { change(consent.copy(publicProfile = it)) }
    ConsentToggle(Res.string.profile_consent_image_rights, consent.imageRights) { change(consent.copy(imageRights = it)) }
    ConsentToggle(Res.string.profile_consent_whatsapp, consent.whatsapp) { change(consent.copy(whatsapp = it)) }
    MemberField(Res.string.consent_setup_signed_by_label, consent.signedBy) {
        change(consent.copy(signedBy = it.ifBlank { null }, signedAt = if (it.isBlank()) null else consent.signedAt))
    }
}
