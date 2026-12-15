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

fun AccountRole.labelCa(): String = when (this) {
    AccountRole.MEMBER -> "Membre"
    AccountRole.TECHNICAL -> "Equip tècnic"
    AccountRole.BOARD -> "Junta"
    AccountRole.ADMIN -> "Administració"
}

fun AccountStatus.labelCa(): String = when (this) {
    AccountStatus.INVITED -> "Convidat"
    AccountStatus.ACTIVE -> "Actiu"
    AccountStatus.DISABLED -> "Desactivat"
}

fun MemberStatus.labelCa(): String = when (this) {
    MemberStatus.ACTIVE -> "Actiu"
    MemberStatus.INACTIVE -> "Inactiu"
    MemberStatus.ON_LEAVE -> "De baixa temporal"
    MemberStatus.DELETED -> "Eliminat"
}

fun MembershipType.labelCa(): String = when (this) {
    MembershipType.MEMBER -> "Soci/sòcia"
    MembershipType.COLLABORATOR -> "Col·laborador/a"
    MembershipType.HONORARY -> "D'honor"
}

fun Relationship.labelCa(): String = when (this) {
    Relationship.MOTHER -> "Mare"
    Relationship.FATHER -> "Pare"
    Relationship.LEGAL_GUARDIAN -> "Tutor/a legal"
    Relationship.PARTNER -> "Parella"
    Relationship.SIBLING -> "Germà/germana"
    Relationship.GRANDPARENT -> "Avi/àvia"
    Relationship.FRIEND -> "Amic/amiga"
    Relationship.OTHER -> "Altre"
}

fun ShirtSize.labelCa(): String = when (this) {
    ShirtSize.XS -> "XS"
    ShirtSize.S -> "S"
    ShirtSize.M -> "M"
    ShirtSize.L -> "L"
    ShirtSize.XL -> "XL"
    ShirtSize.XXL -> "XXL"
    ShirtSize.XXXL -> "XXXL"
    ShirtSize.KIDS_4 -> "Infantil 4"
    ShirtSize.KIDS_6 -> "Infantil 6"
    ShirtSize.KIDS_8 -> "Infantil 8"
    ShirtSize.KIDS_10 -> "Infantil 10"
    ShirtSize.KIDS_12 -> "Infantil 12"
    ShirtSize.KIDS_14 -> "Infantil 14"
}

fun PreferredLocale.labelCa(): String = when (this) {
    PreferredLocale.CA -> "Valencià"
    PreferredLocale.ES -> "Castellà"
    PreferredLocale.EN -> "Anglés"
}

fun AreaKind.labelCa(): String = when (this) {
    AreaKind.BOARD -> "Junta directiva"
    AreaKind.AREA -> "Àrea"
}

fun AreaStatus.labelCa(): String = when (this) {
    AreaStatus.ACTIVE -> "Activa"
    AreaStatus.DEVELOPING -> "En desenvolupament"
    AreaStatus.INACTIVE -> "Inactiva"
}

fun MeetingFrequency.labelCa(): String = when (this) {
    MeetingFrequency.WEEKLY -> "Setmanal"
    MeetingFrequency.BIWEEKLY -> "Quinzenal"
    MeetingFrequency.MONTHLY -> "Mensual"
    MeetingFrequency.AS_NEEDED -> "Segons necessitat"
}

fun EventType.labelCa(): String = when (this) {
    EventType.ASSAIG -> "Assaig"
    EventType.ACTUACIO -> "Actuació"
    EventType.ALTRE -> "Altre"
}

fun EventCategory.labelCa(): String = when (this) {
    EventCategory.ACTUACIO -> "Actuació"
    EventCategory.TALLER -> "Taller"
    EventCategory.DIADA -> "Diada"
    EventCategory.TROBADA -> "Trobada"
    EventCategory.ASSAIG -> "Assaig"
    EventCategory.REUNIO -> "Reunió"
    EventCategory.TERMINI -> "Termini"
    EventCategory.ALTRE -> "Altre"
}

fun EventStatus.labelCa(): String = when (this) {
    EventStatus.PLANNED -> "Previst"
    EventStatus.CONFIRMED -> "Confirmat"
    EventStatus.DONE -> "Realitzat"
    EventStatus.CANCELLED -> "Cancel·lat"
}

fun DressCode.labelCa(): String = when (this) {
    DressCode.FULL -> "Indumentària completa"
    DressCode.SHIRT -> "Camiseta"
    DressCode.CASUAL -> "Roba de carrer"
    DressCode.NONE -> "Sense indicar"
}

fun ContractType.labelCa(): String = when (this) {
    ContractType.DIPU_CATALOG -> "Catàleg Diputació"
    ContractType.GRANT -> "Subvenció"
    ContractType.DIRECT -> "Contractació directa"
    ContractType.EXCHANGE -> "Intercanvi"
    ContractType.NEIGHBOURHOOD_PARTY -> "Festa de barri"
    ContractType.OTHER -> "Altres"
}

fun ContractStatus.labelCa(): String = when (this) {
    ContractStatus.TO_CONTACT -> "Per contactar"
    ContractStatus.CONTACTED -> "Contactat"
    ContractStatus.PROPOSAL_SENT -> "Proposta enviada"
    ContractStatus.NEGOTIATING -> "Negociació"
    ContractStatus.CONFIRMED -> "Confirmada"
    ContractStatus.DONE -> "Realitzada"
    ContractStatus.INVOICED -> "Facturada"
    ContractStatus.PAID -> "Cobrada"
    ContractStatus.DISCARDED -> "Descartada"
}

fun PaymentMethod.labelCa(): String = when (this) {
    PaymentMethod.TRANSFER -> "Transferència"
    PaymentMethod.CASH -> "Efectiu"
    PaymentMethod.BIZUM -> "Bizum"
    PaymentMethod.OTHER -> "Altre"
}

fun InventoryCategory.labelCa(): String = when (this) {
    InventoryCategory.MERCH -> "Marxandatge"
    InventoryCategory.CLOTHING -> "Indumentària"
    InventoryCategory.TECHNICAL -> "Material tècnic"
    InventoryCategory.OTHER -> "Altres enseres"
}

fun ItemCondition.labelCa(): String = when (this) {
    ItemCondition.NEW -> "Nou"
    ItemCondition.GOOD -> "Bon estat"
    ItemCondition.WORN -> "Gastat"
    ItemCondition.BROKEN -> "Trencat"
    ItemCondition.LOST -> "Perdut"
}

fun FigureStatus.labelCa(): String = when (this) {
    FigureStatus.LEARNING -> "En assaig"
    FigureStatus.CONSOLIDATED -> "Consolidada"
    FigureStatus.RETIRED -> "Retirada"
}

fun DocumentKind.labelCa(): String = when (this) {
    DocumentKind.MINUTES -> "Acta"
    DocumentKind.INVOICE -> "Factura"
    DocumentKind.CONTRACT -> "Contracte"
    DocumentKind.GRANT -> "Subvenció"
    DocumentKind.STATUTES -> "Estatuts"
    DocumentKind.INSURANCE -> "Assegurança"
    DocumentKind.CONSENT -> "Consentiment"
    DocumentKind.OTHER -> "Altre"
}

fun AttendanceStatus.labelCa(): String = when (this) {
    AttendanceStatus.YES -> "Hi vaig"
    AttendanceStatus.NO -> "No hi vaig"
    AttendanceStatus.MAYBE -> "Potser"
    AttendanceStatus.ATTENDED -> "Hi va anar"
    AttendanceStatus.ABSENT -> "No hi va anar"
}
