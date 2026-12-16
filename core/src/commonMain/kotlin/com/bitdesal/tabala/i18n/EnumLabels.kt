package com.bitdesal.tabala.i18n

import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountStatus
import com.bitdesal.tabala.model.enums.AreaKind
import com.bitdesal.tabala.model.enums.AreaStatus
import com.bitdesal.tabala.model.enums.AttendanceStatus
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.DocumentKind
import com.bitdesal.tabala.model.enums.DressCode
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.model.enums.FigureStatus
import com.bitdesal.tabala.model.enums.InventoryCategory
import com.bitdesal.tabala.model.enums.ItemCondition
import com.bitdesal.tabala.model.enums.MeetingFrequency
import com.bitdesal.tabala.model.enums.MemberStatus
import com.bitdesal.tabala.model.enums.MembershipType
import com.bitdesal.tabala.model.enums.PaymentMethod
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.model.enums.Relationship
import com.bitdesal.tabala.model.enums.ShirtSize

val PreferredLocale.code: String
    get() = when (this) {
        PreferredLocale.CA -> "ca"
        PreferredLocale.ES -> "es"
        PreferredLocale.EN -> "en"
    }

private fun PreferredLocale.text(ca: String, es: String, en: String): String = when (this) {
    PreferredLocale.CA -> ca
    PreferredLocale.ES -> es
    PreferredLocale.EN -> en
}

fun AccountRole.labelCa(): String = label(PreferredLocale.CA)

fun AccountRole.label(locale: PreferredLocale): String = when (this) {
    AccountRole.MEMBER -> locale.text("Membre", "Miembro", "Member")
    AccountRole.TECHNICAL -> locale.text("Equip tècnic", "Equipo técnico", "Technical team")
    AccountRole.BOARD -> locale.text("Junta", "Junta", "Board")
    AccountRole.ADMIN -> locale.text("Administració", "Administración", "Administration")
}

fun AccountStatus.labelCa(): String = label(PreferredLocale.CA)

fun AccountStatus.label(locale: PreferredLocale): String = when (this) {
    AccountStatus.INVITED -> locale.text("Convidat", "Invitado", "Invited")
    AccountStatus.ACTIVE -> locale.text("Actiu", "Activo", "Active")
    AccountStatus.DISABLED -> locale.text("Desactivat", "Desactivado", "Disabled")
}

fun MemberStatus.labelCa(): String = label(PreferredLocale.CA)

fun MemberStatus.label(locale: PreferredLocale): String = when (this) {
    MemberStatus.ACTIVE -> locale.text("Actiu", "Activo", "Active")
    MemberStatus.INACTIVE -> locale.text("Inactiu", "Inactivo", "Inactive")
    MemberStatus.ON_LEAVE -> locale.text("De baixa temporal", "De baja temporal", "On leave")
    MemberStatus.DELETED -> locale.text("Eliminat", "Eliminado", "Deleted")
}

fun MembershipType.labelCa(): String = label(PreferredLocale.CA)

fun MembershipType.label(locale: PreferredLocale): String = when (this) {
    MembershipType.MEMBER -> locale.text("Soci/sòcia", "Socio/a", "Member")
    MembershipType.COLLABORATOR -> locale.text("Col·laborador/a", "Colaborador/a", "Collaborator")
    MembershipType.HONORARY -> locale.text("D'honor", "De honor", "Honorary")
}

fun Relationship.labelCa(): String = label(PreferredLocale.CA)

fun Relationship.label(locale: PreferredLocale): String = when (this) {
    Relationship.MOTHER -> locale.text("Mare", "Madre", "Mother")
    Relationship.FATHER -> locale.text("Pare", "Padre", "Father")
    Relationship.LEGAL_GUARDIAN -> locale.text("Tutor/a legal", "Tutor/a legal", "Legal guardian")
    Relationship.PARTNER -> locale.text("Parella", "Pareja", "Partner")
    Relationship.SIBLING -> locale.text("Germà/germana", "Hermano/a", "Sibling")
    Relationship.GRANDPARENT -> locale.text("Avi/àvia", "Abuelo/a", "Grandparent")
    Relationship.FRIEND -> locale.text("Amic/amiga", "Amigo/a", "Friend")
    Relationship.OTHER -> locale.text("Altre", "Otro", "Other")
}

fun ShirtSize.labelCa(): String = label(PreferredLocale.CA)

fun ShirtSize.label(locale: PreferredLocale): String = when (this) {
    ShirtSize.XS -> "XS"
    ShirtSize.S -> "S"
    ShirtSize.M -> "M"
    ShirtSize.L -> "L"
    ShirtSize.XL -> "XL"
    ShirtSize.XXL -> "XXL"
    ShirtSize.XXXL -> "XXXL"
    ShirtSize.KIDS_4 -> locale.text("Infantil 4", "Infantil 4", "Kids 4")
    ShirtSize.KIDS_6 -> locale.text("Infantil 6", "Infantil 6", "Kids 6")
    ShirtSize.KIDS_8 -> locale.text("Infantil 8", "Infantil 8", "Kids 8")
    ShirtSize.KIDS_10 -> locale.text("Infantil 10", "Infantil 10", "Kids 10")
    ShirtSize.KIDS_12 -> locale.text("Infantil 12", "Infantil 12", "Kids 12")
    ShirtSize.KIDS_14 -> locale.text("Infantil 14", "Infantil 14", "Kids 14")
}

fun PreferredLocale.labelCa(): String = label(PreferredLocale.CA)

/** Language selectors always show each language's own name (§7.5). */
@Suppress("UNUSED_PARAMETER")
fun PreferredLocale.label(locale: PreferredLocale): String = when (this) {
    PreferredLocale.CA -> "Valencià"
    PreferredLocale.ES -> "Castellano"
    PreferredLocale.EN -> "English"
}

fun AreaKind.labelCa(): String = label(PreferredLocale.CA)

fun AreaKind.label(locale: PreferredLocale): String = when (this) {
    AreaKind.BOARD -> locale.text("Junta directiva", "Junta directiva", "Board of directors")
    AreaKind.AREA -> locale.text("Àrea", "Área", "Area")
}

fun AreaStatus.labelCa(): String = label(PreferredLocale.CA)

fun AreaStatus.label(locale: PreferredLocale): String = when (this) {
    AreaStatus.ACTIVE -> locale.text("Activa", "Activa", "Active")
    AreaStatus.DEVELOPING -> locale.text("En desenvolupament", "En desarrollo", "In development")
    AreaStatus.INACTIVE -> locale.text("Inactiva", "Inactiva", "Inactive")
}

fun MeetingFrequency.labelCa(): String = label(PreferredLocale.CA)

fun MeetingFrequency.label(locale: PreferredLocale): String = when (this) {
    MeetingFrequency.WEEKLY -> locale.text("Setmanal", "Semanal", "Weekly")
    MeetingFrequency.BIWEEKLY -> locale.text("Quinzenal", "Quincenal", "Fortnightly")
    MeetingFrequency.MONTHLY -> locale.text("Mensual", "Mensual", "Monthly")
    MeetingFrequency.AS_NEEDED -> locale.text("Segons necessitat", "Según necesidad", "As needed")
}

fun EventType.labelCa(): String = label(PreferredLocale.CA)

fun EventType.label(locale: PreferredLocale): String = when (this) {
    EventType.ASSAIG -> locale.text("Assaig", "Ensayo", "Rehearsal")
    EventType.ACTUACIO -> locale.text("Actuació", "Actuación", "Performance")
    EventType.ALTRE -> locale.text("Altre", "Otro", "Other")
}

fun EventCategory.labelCa(): String = label(PreferredLocale.CA)

fun EventCategory.label(locale: PreferredLocale): String = when (this) {
    EventCategory.ACTUACIO -> EventType.ACTUACIO.label(locale)
    EventCategory.TALLER -> locale.text("Taller", "Taller", "Workshop")
    EventCategory.DIADA -> locale.text("Diada", "Jornada", "Festival day")
    EventCategory.TROBADA -> locale.text("Trobada", "Encuentro", "Gathering")
    EventCategory.ASSAIG -> EventType.ASSAIG.label(locale)
    EventCategory.REUNIO -> locale.text("Reunió", "Reunión", "Meeting")
    EventCategory.TERMINI -> locale.text("Termini", "Plazo", "Deadline")
    EventCategory.ALTRE -> EventType.ALTRE.label(locale)
}

fun EventStatus.labelCa(): String = label(PreferredLocale.CA)

fun EventStatus.label(locale: PreferredLocale): String = when (this) {
    EventStatus.PLANNED -> locale.text("Previst", "Previsto", "Planned")
    EventStatus.CONFIRMED -> locale.text("Confirmat", "Confirmado", "Confirmed")
    EventStatus.DONE -> locale.text("Realitzat", "Realizado", "Completed")
    EventStatus.CANCELLED -> locale.text("Cancel·lat", "Cancelado", "Cancelled")
}

fun DressCode.labelCa(): String = label(PreferredLocale.CA)

fun DressCode.label(locale: PreferredLocale): String = when (this) {
    DressCode.FULL -> locale.text("Indumentària completa", "Indumentaria completa", "Full uniform")
    DressCode.SHIRT -> locale.text("Camiseta", "Camiseta", "T-shirt")
    DressCode.CASUAL -> locale.text("Roba de carrer", "Ropa de calle", "Casual clothes")
    DressCode.NONE -> locale.text("Sense indicar", "Sin indicar", "Not specified")
}

fun ContractType.labelCa(): String = label(PreferredLocale.CA)

fun ContractType.label(locale: PreferredLocale): String = when (this) {
    ContractType.DIPU_CATALOG -> locale.text("Catàleg Diputació", "Catálogo Diputación", "Provincial council catalogue")
    ContractType.GRANT -> locale.text("Subvenció", "Subvención", "Grant")
    ContractType.DIRECT -> locale.text("Contractació directa", "Contratación directa", "Direct booking")
    ContractType.EXCHANGE -> locale.text("Intercanvi", "Intercambio", "Exchange")
    ContractType.NEIGHBOURHOOD_PARTY -> locale.text("Festa de barri", "Fiesta de barrio", "Neighbourhood party")
    ContractType.OTHER -> locale.text("Altres", "Otros", "Other")
}

fun ContractStatus.labelCa(): String = label(PreferredLocale.CA)

fun ContractStatus.label(locale: PreferredLocale): String = when (this) {
    ContractStatus.TO_CONTACT -> locale.text("Per contactar", "Por contactar", "To contact")
    ContractStatus.CONTACTED -> locale.text("Contactat", "Contactado", "Contacted")
    ContractStatus.PROPOSAL_SENT -> locale.text("Proposta enviada", "Propuesta enviada", "Proposal sent")
    ContractStatus.NEGOTIATING -> locale.text("Negociació", "Negociación", "In negotiation")
    ContractStatus.CONFIRMED -> locale.text("Confirmada", "Confirmada", "Confirmed")
    ContractStatus.DONE -> locale.text("Realitzada", "Realizada", "Completed")
    ContractStatus.INVOICED -> locale.text("Facturada", "Facturada", "Invoiced")
    ContractStatus.PAID -> locale.text("Cobrada", "Cobrada", "Paid")
    ContractStatus.DISCARDED -> locale.text("Descartada", "Descartada", "Discarded")
}

fun PaymentMethod.labelCa(): String = label(PreferredLocale.CA)

fun PaymentMethod.label(locale: PreferredLocale): String = when (this) {
    PaymentMethod.TRANSFER -> locale.text("Transferència", "Transferencia", "Bank transfer")
    PaymentMethod.CASH -> locale.text("Efectiu", "Efectivo", "Cash")
    PaymentMethod.BIZUM -> "Bizum"
    PaymentMethod.OTHER -> locale.text("Altre", "Otro", "Other")
}

fun InventoryCategory.labelCa(): String = label(PreferredLocale.CA)

fun InventoryCategory.label(locale: PreferredLocale): String = when (this) {
    InventoryCategory.MERCH -> locale.text("Marxandatge", "Merchandising", "Merchandise")
    InventoryCategory.CLOTHING -> locale.text("Indumentària", "Indumentaria", "Clothing")
    InventoryCategory.TECHNICAL -> locale.text("Material tècnic", "Material técnico", "Technical equipment")
    InventoryCategory.OTHER -> locale.text("Altres enseres", "Otros enseres", "Other items")
}

fun ItemCondition.labelCa(): String = label(PreferredLocale.CA)

fun ItemCondition.label(locale: PreferredLocale): String = when (this) {
    ItemCondition.NEW -> locale.text("Nou", "Nuevo", "New")
    ItemCondition.GOOD -> locale.text("Bon estat", "Buen estado", "Good condition")
    ItemCondition.WORN -> locale.text("Gastat", "Desgastado", "Worn")
    ItemCondition.BROKEN -> locale.text("Trencat", "Roto", "Broken")
    ItemCondition.LOST -> locale.text("Perdut", "Perdido", "Lost")
}

fun FigureStatus.labelCa(): String = label(PreferredLocale.CA)

fun FigureStatus.label(locale: PreferredLocale): String = when (this) {
    FigureStatus.LEARNING -> locale.text("En assaig", "En ensayo", "In rehearsal")
    FigureStatus.CONSOLIDATED -> locale.text("Consolidada", "Consolidada", "Established")
    FigureStatus.RETIRED -> locale.text("Retirada", "Retirada", "Retired")
}

fun DocumentKind.labelCa(): String = label(PreferredLocale.CA)

fun DocumentKind.label(locale: PreferredLocale): String = when (this) {
    DocumentKind.MINUTES -> locale.text("Acta", "Acta", "Minutes")
    DocumentKind.INVOICE -> locale.text("Factura", "Factura", "Invoice")
    DocumentKind.CONTRACT -> locale.text("Contracte", "Contrato", "Contract")
    DocumentKind.GRANT -> locale.text("Subvenció", "Subvención", "Grant")
    DocumentKind.STATUTES -> locale.text("Estatuts", "Estatutos", "Statutes")
    DocumentKind.INSURANCE -> locale.text("Assegurança", "Seguro", "Insurance")
    DocumentKind.CONSENT -> locale.text("Consentiment", "Consentimiento", "Consent")
    DocumentKind.OTHER -> locale.text("Altre", "Otro", "Other")
}

fun AttendanceStatus.labelCa(): String = label(PreferredLocale.CA)

fun AttendanceStatus.label(locale: PreferredLocale): String = when (this) {
    AttendanceStatus.YES -> locale.text("Hi vaig", "Voy", "Going")
    AttendanceStatus.NO -> locale.text("No hi vaig", "No voy", "Not going")
    AttendanceStatus.MAYBE -> locale.text("Potser", "Quizá", "Maybe")
    AttendanceStatus.ATTENDED -> locale.text("Hi va anar", "Asistió", "Attended")
    AttendanceStatus.ABSENT -> locale.text("No hi va anar", "No asistió", "Absent")
}
