package com.bitdesal.tabala.feature.contracts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.feature.members.MemberChoice
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.Contract
import com.bitdesal.tabala.model.ContractBilling
import com.bitdesal.tabala.model.ContractClient
import com.bitdesal.tabala.model.ContractContact
import com.bitdesal.tabala.model.ContractCreate
import com.bitdesal.tabala.model.ContractGrant
import com.bitdesal.tabala.model.enums.ContractStatus
import com.bitdesal.tabala.model.enums.ContractType
import com.bitdesal.tabala.model.enums.PaymentMethod
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.ui.components.CenteredFormModal
import com.bitdesal.tabala.ui.components.RightSideSheet
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.validation.CONTRACT_NEXT_ACTION_MAX_LENGTH
import com.bitdesal.tabala.validation.CONTRACT_TITLE_MAX_LENGTH
import com.bitdesal.tabala.validation.ContractValidator
import com.bitdesal.tabala.validation.FieldValidators
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.action_cancel
import tabala.app.shared.generated.resources.action_create
import tabala.app.shared.generated.resources.action_save
import tabala.app.shared.generated.resources.cd_close
import tabala.app.shared.generated.resources.contracts_archive
import tabala.app.shared.generated.resources.contracts_billing_optional
import tabala.app.shared.generated.resources.contracts_create_event
import tabala.app.shared.generated.resources.contracts_create_kicker
import tabala.app.shared.generated.resources.contracts_create_title
import tabala.app.shared.generated.resources.contracts_date_confirm
import tabala.app.shared.generated.resources.contracts_date_hint
import tabala.app.shared.generated.resources.contracts_dipu_body
import tabala.app.shared.generated.resources.contracts_dipu_confirm
import tabala.app.shared.generated.resources.contracts_dipu_title
import tabala.app.shared.generated.resources.contracts_edit_title
import tabala.app.shared.generated.resources.contracts_error_date
import tabala.app.shared.generated.resources.contracts_error_discard
import tabala.app.shared.generated.resources.contracts_error_email
import tabala.app.shared.generated.resources.contracts_error_length
import tabala.app.shared.generated.resources.contracts_error_money
import tabala.app.shared.generated.resources.contracts_error_phone
import tabala.app.shared.generated.resources.contracts_event_all_day
import tabala.app.shared.generated.resources.contracts_event_create
import tabala.app.shared.generated.resources.contracts_event_date_body
import tabala.app.shared.generated.resources.contracts_event_date_title
import tabala.app.shared.generated.resources.contracts_event_end
import tabala.app.shared.generated.resources.contracts_field_address
import tabala.app.shared.generated.resources.contracts_field_amount
import tabala.app.shared.generated.resources.contracts_field_client
import tabala.app.shared.generated.resources.contracts_field_contact
import tabala.app.shared.generated.resources.contracts_field_discard
import tabala.app.shared.generated.resources.contracts_field_email
import tabala.app.shared.generated.resources.contracts_field_grant_application
import tabala.app.shared.generated.resources.contracts_field_grant_body
import tabala.app.shared.generated.resources.contracts_field_grant_call
import tabala.app.shared.generated.resources.contracts_field_grant_granted
import tabala.app.shared.generated.resources.contracts_field_grant_justification
import tabala.app.shared.generated.resources.contracts_field_grant_requested
import tabala.app.shared.generated.resources.contracts_field_invoice
import tabala.app.shared.generated.resources.contracts_field_invoiced_at
import tabala.app.shared.generated.resources.contracts_field_municipality
import tabala.app.shared.generated.resources.contracts_field_next_action
import tabala.app.shared.generated.resources.contracts_field_next_action_at
import tabala.app.shared.generated.resources.contracts_field_notes
import tabala.app.shared.generated.resources.contracts_field_paid_at
import tabala.app.shared.generated.resources.contracts_field_payment
import tabala.app.shared.generated.resources.contracts_field_performance
import tabala.app.shared.generated.resources.contracts_field_phone
import tabala.app.shared.generated.resources.contracts_field_position
import tabala.app.shared.generated.resources.contracts_field_status
import tabala.app.shared.generated.resources.contracts_field_tax_id
import tabala.app.shared.generated.resources.contracts_field_title
import tabala.app.shared.generated.resources.contracts_field_type
import tabala.app.shared.generated.resources.contracts_field_vat
import tabala.app.shared.generated.resources.contracts_hard_delete
import tabala.app.shared.generated.resources.contracts_hard_delete_body
import tabala.app.shared.generated.resources.contracts_hard_delete_title
import tabala.app.shared.generated.resources.contracts_open_event
import tabala.app.shared.generated.resources.contracts_payment_none
import tabala.app.shared.generated.resources.contracts_section_billing
import tabala.app.shared.generated.resources.contracts_section_client
import tabala.app.shared.generated.resources.contracts_section_contact
import tabala.app.shared.generated.resources.contracts_section_grant
import kotlin.time.Instant

internal data class ContractDraft(
    val title: String = "",
    val type: ContractType = ContractType.DIRECT,
    val status: ContractStatus = ContractStatus.TO_CONTACT,
    val clientName: String = "",
    val taxId: String = "",
    val municipality: String = "",
    val address: String = "",
    val contactName: String = "",
    val position: String = "",
    val phone: String = "",
    val email: String = "",
    val amount: String = "",
    val vatIncluded: Boolean = false,
    val performanceDate: String = "",
    val nextAction: String = "",
    val nextActionAt: String = "",
    val discardReason: String = "",
    val notes: String = "",
    val grantBody: String = "",
    val grantCall: String = "",
    val applicationDeadline: String = "",
    val justificationDeadline: String = "",
    val requestedAmount: String = "",
    val grantedAmount: String = "",
    val invoiceNumber: String = "",
    val invoicedAt: String = "",
    val paidAt: String = "",
    val paymentMethod: PaymentMethod? = null,
)

internal fun Contract.toDraft(locale: PreferredLocale) = ContractDraft(
    title = title,
    type = type,
    status = status,
    clientName = client?.name.orEmpty(),
    taxId = client?.taxId.orEmpty(),
    municipality = client?.municipality.orEmpty(),
    address = client?.address.orEmpty(),
    contactName = contact?.name.orEmpty(),
    position = contact?.position.orEmpty(),
    phone = contact?.phone.orEmpty(),
    email = contact?.email.orEmpty(),
    amount = moneyField(amount),
    vatIncluded = vatIncluded,
    performanceDate = performanceDate?.let { formatMadridDate(it, locale) }.orEmpty(),
    nextAction = nextAction.orEmpty(),
    nextActionAt = nextActionAt?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty(),
    discardReason = discardReason.orEmpty(),
    notes = notes.orEmpty(),
    grantBody = grant?.body.orEmpty(),
    grantCall = grant?.call.orEmpty(),
    applicationDeadline = grant?.applicationDeadline?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty(),
    justificationDeadline = grant?.justificationDeadline?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty(),
    requestedAmount = moneyField(grant?.requestedAmount),
    grantedAmount = moneyField(grant?.grantedAmount),
    invoiceNumber = billing?.invoiceNumber.orEmpty(),
    invoicedAt = billing?.invoicedAt?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty(),
    paidAt = billing?.paidAt?.let { DateTimeFormat.formatInputDate(it, locale) }.orEmpty(),
    paymentMethod = billing?.paymentMethod,
)

internal enum class ContractFieldError {
    PHONE,
    EMAIL,
    AMOUNT,
    PERFORMANCE_DATE,
    NEXT_ACTION_AT,
    APPLICATION_DEADLINE,
    JUSTIFICATION_DEADLINE,
    REQUESTED_AMOUNT,
    GRANTED_AMOUNT,
    INVOICED_AT,
    PAID_AT,
    DISCARD_REASON,
    TITLE,
    NEXT_ACTION,
}

internal fun ContractDraft.problems(locale: PreferredLocale): Set<ContractFieldError> = buildSet {
    if (title.trim().length > CONTRACT_TITLE_MAX_LENGTH) add(ContractFieldError.TITLE)
    if (nextAction.trim().length > CONTRACT_NEXT_ACTION_MAX_LENGTH) add(ContractFieldError.NEXT_ACTION)
    if (phone.isNotBlank() && normalizeContractPhone(phone) == null) add(ContractFieldError.PHONE)
    val mail = email.trim().lowercase()
    if (mail.isNotEmpty() && !FieldValidators.isValidEmail(mail)) add(ContractFieldError.EMAIL)
    if (readMoney(amount).rejected()) add(ContractFieldError.AMOUNT)
    if (!readDate(performanceDate, locale).ok) add(ContractFieldError.PERFORMANCE_DATE)
    if (!readDate(nextActionAt, locale).ok) add(ContractFieldError.NEXT_ACTION_AT)
    if (!readDate(invoicedAt, locale).ok) add(ContractFieldError.INVOICED_AT)
    if (!readDate(paidAt, locale).ok) add(ContractFieldError.PAID_AT)
    if (type == ContractType.GRANT) {
        if (!readDate(applicationDeadline, locale).ok) add(ContractFieldError.APPLICATION_DEADLINE)
        if (!readDate(justificationDeadline, locale).ok) add(ContractFieldError.JUSTIFICATION_DEADLINE)
        if (readMoney(requestedAmount).rejected()) add(ContractFieldError.REQUESTED_AMOUNT)
        if (readMoney(grantedAmount).rejected()) add(ContractFieldError.GRANTED_AMOUNT)
    }
    if (status == ContractStatus.DISCARDED && discardReason.isBlank()) add(ContractFieldError.DISCARD_REASON)
}

internal fun normalizeContractPhone(raw: String): String? {
    val cleaned = raw.trim().filter { !it.isWhitespace() && it != '-' && it != '(' && it != ')' && it != '.' }
    if (cleaned.isEmpty()) return null
    val international = when {
        cleaned.startsWith("+") -> cleaned
        cleaned.startsWith("00") && cleaned.length > 2 -> "+" + cleaned.drop(2)
        cleaned.length == 11 && cleaned.startsWith("34") -> "+$cleaned"
        else -> cleaned
    }
    return FieldValidators.normalizeEsPhone(international)
}

internal fun ContractDraft.toCreate(locale: PreferredLocale, original: Contract?): ContractCreate? {
    if (title.isBlank() || problems(locale).isNotEmpty()) return null
    val amount = readMoney(amount)
    val requested = if (type == ContractType.GRANT) readMoney(requestedAmount) else Parsed(true, null)
    val granted = if (type == ContractType.GRANT) readMoney(grantedAmount) else Parsed(true, null)
    val performance = readInstant(performanceDate, locale, original?.performanceDate)
    val nextAt = readDate(nextActionAt, locale)
    val application = if (type == ContractType.GRANT) readDate(applicationDeadline, locale) else Parsed(true, null)
    val justification = if (type == ContractType.GRANT) readDate(justificationDeadline, locale) else Parsed(true, null)
    val invoiced = readDate(invoicedAt, locale)
    val paid = readDate(paidAt, locale)
    val parsed = listOf(amount, requested, granted, performance, nextAt, application, justification, invoiced, paid)
    if (parsed.any { !it.ok }) return null
    val grant = if (type != ContractType.GRANT) {
        null
    } else {
        ContractGrant(
            body = grantBody.blankToNull(),
            call = grantCall.blankToNull(),
            applicationDeadline = application.value,
            justificationDeadline = justification.value,
            requestedAmount = requested.value,
            grantedAmount = granted.value,
        ).takeUnless { it == ContractGrant() }
    }
    val normalizedPhone = if (phone.isBlank()) null else normalizeContractPhone(phone) ?: return null
    val input = ContractCreate(
        title = title.trim(),
        type = type,
        status = status,
        client = ContractClient(
            name = clientName.blankToNull(),
            taxId = taxId.blankToNull(),
            municipality = municipality.blankToNull(),
            address = address.blankToNull(),
        ).takeUnless { it == ContractClient() },
        contact = ContractContact(
            name = contactName.blankToNull(),
            position = position.blankToNull(),
            phone = normalizedPhone,
            email = email.trim().lowercase().blankToNull(),
            verifiedAt = original?.contact?.verifiedAt,
        ).takeUnless { it == ContractContact() },
        amount = amount.value,
        vatIncluded = vatIncluded,
        performanceDate = performance.value,
        nextAction = nextAction.blankToNull(),
        nextActionAt = nextAt.value,
        ownerId = original?.ownerId,
        grant = grant,
        billing = ContractBilling(
            invoiceNumber = invoiceNumber.blankToNull(),
            invoicedAt = invoiced.value,
            paidAt = paid.value,
            paymentMethod = paymentMethod,
        ).takeUnless { it == ContractBilling() },
        discardReason = if (status == ContractStatus.DISCARDED) discardReason.blankToNull() else null,
        notes = notes.blankToNull(),
    )
    return input.takeIf { ContractValidator.validateCreate(it).isValid }
}

internal fun moneyField(money: MoneyCents?): String {
    if (money == null) return ""
    val negative = money.cents < 0L
    val digits = money.cents.toString().removePrefix("-").padStart(3, '0')
    val text = digits.dropLast(2) + "." + digits.takeLast(2)
    return if (negative) "-$text" else text
}

internal fun instantFromDateField(text: String, locale: PreferredLocale): Instant? =
    readInstant(text, locale, null).value

@Composable
internal fun ContractEditDrawer(
    contract: Contract,
    busy: Boolean,
    canEdit: Boolean,
    canHardDelete: Boolean,
    error: @Composable () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ContractCreate) -> Unit,
    onCreateEvent: () -> Unit,
    onOpenEvent: (String) -> Unit,
    onArchive: () -> Unit,
    onHardDelete: () -> Unit,
) {
    val locale = LocalLanguage.current
    var draft by remember(contract.id, contract.version, locale) { mutableStateOf(contract.toDraft(locale)) }
    var issues by remember(contract.id, contract.version) { mutableStateOf(emptySet<ContractFieldError>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    RightSideSheet(
        title = stringResource(Res.string.contracts_edit_title),
        onDismiss = { if (!busy) onDismiss() },
        onSave = {
            val found = draft.problems(locale)
            val created = if (found.isEmpty()) draft.toCreate(locale, contract) else null
            if (created == null) issues = found else onSave(created)
        },
        saveLabel = if (canEdit) stringResource(Res.string.action_save) else null,
        saveEnabled = draft.title.isNotBlank(),
        isSaving = busy,
    ) {
        error()
        if (canEdit && contract.eventId == null) {
            TextButton(onClick = onCreateEvent, enabled = !busy) {
                Text(stringResource(Res.string.contracts_create_event))
            }
        }
        contract.eventId?.let { eventId ->
            TextButton(onClick = { onOpenEvent(eventId) }, enabled = !busy) {
                Text(stringResource(Res.string.contracts_open_event))
            }
        }
        ContractFields(draft, canEdit, issues) { next ->
            draft = next
            if (issues.isNotEmpty()) issues = next.problems(locale)
        }
        if (canEdit) {
            TextButton(onClick = onArchive, enabled = !busy) { Text(stringResource(Res.string.contracts_archive)) }
        }
        if (canHardDelete) {
            TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                Text(stringResource(Res.string.contracts_hard_delete), color = TabalaColors.Red)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = TabalaColors.White,
            title = { Text(stringResource(Res.string.contracts_hard_delete_title)) },
            text = { Text(stringResource(Res.string.contracts_hard_delete_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onHardDelete() }) {
                    Text(stringResource(Res.string.contracts_hard_delete), color = TabalaColors.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.action_cancel)) }
            },
        )
    }
}

@Composable
internal fun NewContractModal(
    busy: Boolean,
    error: @Composable () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ContractCreate) -> Unit,
) {
    val locale = LocalLanguage.current
    var draft by remember(locale) { mutableStateOf(ContractDraft()) }
    var issues by remember { mutableStateOf(emptySet<ContractFieldError>()) }
    CenteredFormModal(
        title = stringResource(Res.string.contracts_create_title),
        subtitle = stringResource(Res.string.contracts_create_kicker),
        onDismiss = { if (!busy) onDismiss() },
        onConfirm = {
            val found = draft.problems(locale)
            val created = if (found.isEmpty()) draft.toCreate(locale, null) else null
            if (created == null) issues = found else onSave(created)
        },
        confirmLabel = stringResource(Res.string.action_create),
        confirmEnabled = draft.title.isNotBlank(),
        isSubmitting = busy,
    ) {
        error()
        ContractFields(draft, editable = true, issues) { next ->
            draft = next
            if (issues.isNotEmpty()) issues = next.problems(locale)
        }
    }
}

@Composable
internal fun DipuConfirmDialog(confirmed: Int, limit: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TabalaColors.White,
        title = { Text(stringResource(Res.string.contracts_dipu_title)) },
        text = { Text(stringResource(Res.string.contracts_dipu_body, confirmed, limit)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(Res.string.contracts_dipu_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        },
    )
}

@Composable
internal fun EventDateDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Instant, Instant?, Boolean) -> Unit,
) {
    val locale = LocalLanguage.current
    var dateText by remember { mutableStateOf("") }
    var endText by remember { mutableStateOf("") }
    var allDay by remember { mutableStateOf(true) }
    val start = instantFromDateField(dateText, locale)
    val end = if (endText.isBlank()) null else instantFromDateField(endText, locale)
    val endOk = endText.isBlank() || (end != null && start != null && end >= start)
    CenteredFormModal(
        title = stringResource(Res.string.contracts_event_date_title),
        subtitle = stringResource(Res.string.contracts_event_date_body),
        onDismiss = { if (!busy) onDismiss() },
        onConfirm = {
            val date = start ?: return@CenteredFormModal
            onSubmit(date, end, allDay)
        },
        confirmLabel = stringResource(Res.string.contracts_event_create),
        confirmEnabled = start != null && endOk,
        isSubmitting = busy,
    ) {
        DateField(stringResource(Res.string.contracts_field_performance), dateText, true) { dateText = it }
        DateField(stringResource(Res.string.contracts_event_end), endText, true) { endText = it }
        SwitchRow(stringResource(Res.string.contracts_event_all_day), allDay, true) { allDay = it }
    }
}

@Composable
private fun ContractFields(
    draft: ContractDraft,
    editable: Boolean,
    errors: Set<ContractFieldError>,
    onChange: (ContractDraft) -> Unit,
) {
    val locale = LocalLanguage.current
    val dateHint = stringResource(Res.string.contracts_date_hint)
    val phoneError = stringResource(Res.string.contracts_error_phone)
    val emailError = stringResource(Res.string.contracts_error_email)
    val moneyError = stringResource(Res.string.contracts_error_money)
    val dateError = stringResource(Res.string.contracts_error_date)
    val lengthError = stringResource(Res.string.contracts_error_length)
    val discardError = stringResource(Res.string.contracts_error_discard)
    errors.minByOrNull { it.ordinal }?.let { error ->
        val summary = error.message(phoneError, emailError, moneyError, dateError, lengthError, discardError)
        Text(summary, color = TabalaColors.Red)
    }
    Field(
        stringResource(Res.string.contracts_field_title),
        draft.title,
        editable,
        error = if (ContractFieldError.TITLE in errors) lengthError else null,
    ) { onChange(draft.copy(title = it)) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ChoiceField(
            caption = stringResource(Res.string.contracts_field_type),
            value = draft.type.label(locale),
            options = ContractType.entries.map { it.label(locale) },
            enabled = editable,
            modifier = Modifier.weight(1f),
        ) { index -> onChange(draft.copy(type = ContractType.entries[index])) }
        ChoiceField(
            caption = stringResource(Res.string.contracts_field_status),
            value = draft.status.label(locale),
            options = ContractStatus.entries.map { it.label(locale) },
            enabled = editable,
            modifier = Modifier.weight(1f),
        ) { index -> onChange(draft.copy(status = ContractStatus.entries[index])) }
    }
    if (draft.status == ContractStatus.DISCARDED) {
        Field(
            stringResource(Res.string.contracts_field_discard),
            draft.discardReason,
            editable,
            error = if (ContractFieldError.DISCARD_REASON in errors) discardError else null,
        ) { onChange(draft.copy(discardReason = it)) }
    }
    SectionLabel(stringResource(Res.string.contracts_section_client))
    Field(stringResource(Res.string.contracts_field_client), draft.clientName, editable) {
        onChange(draft.copy(clientName = it))
    }
    Field(stringResource(Res.string.contracts_field_tax_id), draft.taxId, editable) { onChange(draft.copy(taxId = it)) }
    Field(stringResource(Res.string.contracts_field_municipality), draft.municipality, editable) {
        onChange(draft.copy(municipality = it))
    }
    Field(stringResource(Res.string.contracts_field_address), draft.address, editable) {
        onChange(draft.copy(address = it))
    }
    SectionLabel(stringResource(Res.string.contracts_section_contact))
    Field(stringResource(Res.string.contracts_field_contact), draft.contactName, editable) {
        onChange(draft.copy(contactName = it))
    }
    Field(stringResource(Res.string.contracts_field_position), draft.position, editable) {
        onChange(draft.copy(position = it))
    }
    PhoneField(draft.phone, editable, if (ContractFieldError.PHONE in errors) phoneError else null) {
        onChange(draft.copy(phone = it))
    }
    Field(
        stringResource(Res.string.contracts_field_email),
        draft.email,
        editable,
        error = if (ContractFieldError.EMAIL in errors) emailError else null,
    ) { onChange(draft.copy(email = it)) }
    MoneyField(
        stringResource(Res.string.contracts_field_amount),
        draft.amount,
        editable,
        if (ContractFieldError.AMOUNT in errors) moneyError else null,
    ) { onChange(draft.copy(amount = it)) }
    SwitchRow(stringResource(Res.string.contracts_field_vat), draft.vatIncluded, editable) {
        onChange(draft.copy(vatIncluded = it))
    }
    DateField(
        stringResource(Res.string.contracts_field_performance),
        draft.performanceDate,
        editable,
        dateHint,
        if (ContractFieldError.PERFORMANCE_DATE in errors) dateError else null,
    ) { onChange(draft.copy(performanceDate = it)) }
    Field(
        stringResource(Res.string.contracts_field_next_action),
        draft.nextAction,
        editable,
        error = if (ContractFieldError.NEXT_ACTION in errors) lengthError else null,
    ) { onChange(draft.copy(nextAction = it)) }
    DateField(
        stringResource(Res.string.contracts_field_next_action_at),
        draft.nextActionAt,
        editable,
        dateHint,
        if (ContractFieldError.NEXT_ACTION_AT in errors) dateError else null,
    ) { onChange(draft.copy(nextActionAt = it)) }
    if (draft.type == ContractType.GRANT) {
        SectionLabel(stringResource(Res.string.contracts_section_grant))
        Field(stringResource(Res.string.contracts_field_grant_body), draft.grantBody, editable) {
            onChange(draft.copy(grantBody = it))
        }
        Field(stringResource(Res.string.contracts_field_grant_call), draft.grantCall, editable) {
            onChange(draft.copy(grantCall = it))
        }
        DateField(
            stringResource(Res.string.contracts_field_grant_application),
            draft.applicationDeadline,
            editable,
            dateHint,
            if (ContractFieldError.APPLICATION_DEADLINE in errors) dateError else null,
        ) { onChange(draft.copy(applicationDeadline = it)) }
        DateField(
            stringResource(Res.string.contracts_field_grant_justification),
            draft.justificationDeadline,
            editable,
            dateHint,
            if (ContractFieldError.JUSTIFICATION_DEADLINE in errors) dateError else null,
        ) { onChange(draft.copy(justificationDeadline = it)) }
        MoneyField(
            stringResource(Res.string.contracts_field_grant_requested),
            draft.requestedAmount,
            editable,
            if (ContractFieldError.REQUESTED_AMOUNT in errors) moneyError else null,
        ) { onChange(draft.copy(requestedAmount = it)) }
        MoneyField(
            stringResource(Res.string.contracts_field_grant_granted),
            draft.grantedAmount,
            editable,
            if (ContractFieldError.GRANTED_AMOUNT in errors) moneyError else null,
        ) { onChange(draft.copy(grantedAmount = it)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionLabel(stringResource(Res.string.contracts_section_billing))
        Text(
            stringResource(Res.string.contracts_billing_optional),
            color = TabalaColors.InkSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Field(stringResource(Res.string.contracts_field_invoice), draft.invoiceNumber, editable) {
        onChange(draft.copy(invoiceNumber = it))
    }
    DateField(
        stringResource(Res.string.contracts_field_invoiced_at),
        draft.invoicedAt,
        editable,
        dateHint,
        if (ContractFieldError.INVOICED_AT in errors) dateError else null,
    ) { onChange(draft.copy(invoicedAt = it)) }
    DateField(
        stringResource(Res.string.contracts_field_paid_at),
        draft.paidAt,
        editable,
        dateHint,
        if (ContractFieldError.PAID_AT in errors) dateError else null,
    ) { onChange(draft.copy(paidAt = it)) }
    val methods = listOf<PaymentMethod?>(null) + PaymentMethod.entries
    val none = stringResource(Res.string.contracts_payment_none)
    ChoiceField(
        caption = stringResource(Res.string.contracts_field_payment),
        value = draft.paymentMethod?.label(locale) ?: none,
        options = methods.map { it?.label(locale) ?: none },
        enabled = editable,
        modifier = Modifier.fillMaxWidth(),
    ) { index -> onChange(draft.copy(paymentMethod = methods[index])) }
    NotesField(draft.notes, editable) { onChange(draft.copy(notes = it)) }
}

@Composable
private fun ContractFieldError.message(
    phone: String,
    email: String,
    money: String,
    date: String,
    length: String,
    discard: String,
): String = when (this) {
    ContractFieldError.PHONE -> phone
    ContractFieldError.EMAIL -> email
    ContractFieldError.AMOUNT, ContractFieldError.REQUESTED_AMOUNT, ContractFieldError.GRANTED_AMOUNT -> money
    ContractFieldError.PERFORMANCE_DATE, ContractFieldError.NEXT_ACTION_AT, ContractFieldError.APPLICATION_DEADLINE,
    ContractFieldError.JUSTIFICATION_DEADLINE, ContractFieldError.INVOICED_AT, ContractFieldError.PAID_AT,
    -> date
    ContractFieldError.TITLE, ContractFieldError.NEXT_ACTION -> length
    ContractFieldError.DISCARD_REASON -> discard
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = TabalaColors.Navy, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun Field(
    label: String,
    value: String,
    enabled: Boolean,
    placeholder: String? = null,
    error: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    onValue: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = placeholder?.let { hint -> { Text(hint) } },
        supportingText = error?.let { message -> { Text(message) } },
    )
}

@Composable
private fun MoneyField(
    label: String,
    value: String,
    enabled: Boolean,
    error: String? = null,
    onValue: (String) -> Unit,
) {
    Field(
        label,
        value,
        enabled,
        error = error,
        keyboard = KeyboardType.Decimal,
        onValue = { onValue(filterMoneyInput(it)) },
    )
}

@Composable
private fun PhoneField(value: String, enabled: Boolean, error: String? = null, onValue: (String) -> Unit) {
    Field(
        label = stringResource(Res.string.contracts_field_phone),
        value = value,
        enabled = enabled,
        error = error,
        keyboard = KeyboardType.Phone,
        onValue = { onValue(filterPhoneInput(it)) },
    )
}

@Composable
private fun DateField(
    label: String,
    value: String,
    enabled: Boolean,
    placeholder: String? = null,
    error: String? = null,
    onValue: (String) -> Unit,
) {
    val locale = LocalLanguage.current
    var open by remember { mutableStateOf(false) }
    val hint = placeholder ?: stringResource(Res.string.contracts_date_hint)
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            readOnly = true,
            singleLine = true,
            isError = error != null,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            placeholder = { Text(hint) },
            supportingText = error?.let { message -> { Text(message) } },
            trailingIcon = {
                if (enabled && value.isNotBlank()) {
                    IconButton(onClick = { onValue("") }) {
                        Icon(TabalaIcons.Close, stringResource(Res.string.cd_close), Modifier.size(18.dp))
                    }
                } else {
                    Icon(TabalaIcons.Calendar, null, tint = TabalaColors.InkSecondary)
                }
            },
        )
        Box(
            Modifier
                .matchParentSize()
                .padding(end = if (enabled && value.isNotBlank()) 48.dp else 0.dp)
                .clickable(enabled = enabled) { open = true },
        )
    }
    if (open) {
        val initial = runCatching { DateTimeFormat.parseInputDate(value, locale) }.getOrNull()
        ContractDatePicker(
            initial = initial,
            onDismiss = { open = false },
            onConfirm = { date ->
                onValue(DateTimeFormat.formatInputDate(date, locale))
                open = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContractDatePicker(initial: LocalDate?, onDismiss: () -> Unit, onConfirm: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial?.toUtcMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.toUtcDate()?.let(onConfirm) },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(Res.string.contracts_date_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}

@Composable
private fun NotesField(value: String, enabled: Boolean, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        minLines = 3,
        label = { Text(stringResource(Res.string.contracts_field_notes)) },
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f), color = TabalaColors.Black)
        Switch(checked = checked, onCheckedChange = onChecked, enabled = enabled)
    }
}

@Composable
private fun ChoiceField(
    caption: String,
    value: String,
    options: List<String>,
    enabled: Boolean,
    modifier: Modifier,
    onSelect: (Int) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(caption, color = TabalaColors.InkSecondary, style = MaterialTheme.typography.labelLarge)
        if (enabled) {
            MemberChoice(value, options, Modifier.fillMaxWidth(), onSelect)
        } else {
            OutlinedTextField(
                value = value,
                onValueChange = {},
                modifier = Modifier.fillMaxWidth(),
                enabled = false,
                singleLine = true,
            )
        }
    }
}

private data class Parsed<T>(val ok: Boolean, val value: T?)

private fun readMoney(raw: String): Parsed<MoneyCents> {
    val text = raw.trim().trimEnd(',', '.')
    if (text.isBlank()) return Parsed(raw.isBlank(), null)
    return parseMoney(text)?.let { Parsed(true, it) } ?: Parsed(false, null)
}

private fun Parsed<MoneyCents>.rejected(): Boolean = !ok || (value != null && value.cents < 0)

private fun readDate(raw: String, locale: PreferredLocale): Parsed<LocalDate> {
    if (raw.isBlank()) return Parsed(true, null)
    val date = runCatching { DateTimeFormat.parseInputDate(raw, locale) }.getOrNull() ?: return Parsed(false, null)
    return Parsed(true, date)
}

private fun readInstant(raw: String, locale: PreferredLocale, original: Instant?): Parsed<Instant> {
    val date = readDate(raw, locale)
    if (!date.ok) return Parsed(false, null)
    val day = date.value ?: return Parsed(true, null)
    if (original != null && DateTimeFormat.toMadridLocalDateTime(original).date == day) return Parsed(true, original)
    return Parsed(true, Instant.parse("${day}T12:00:00Z"))
}

private fun formatMadridDate(instant: Instant, locale: PreferredLocale): String =
    DateTimeFormat.formatInputDate(DateTimeFormat.toMadridLocalDateTime(instant).date, locale)

internal fun parseMoney(raw: String): MoneyCents? {
    val compact = raw.trim().removePrefix("€").removeSuffix("€").trim().replace(" ", "")
    if (compact.isEmpty() || compact == "-" || compact == "+") return null
    val negative = compact.startsWith("-")
    val normalized = normalizeMoneyNumber(compact.removePrefix("-").removePrefix("+"))
    val match = MONEY_PATTERN.matchEntire(normalized) ?: return null
    val euros = match.groupValues[1].toLong()
    val fraction = match.groupValues[2].padEnd(2, '0')
    val cents = euros * 100 + fraction.toLong()
    return MoneyCents(if (negative) -cents else cents)
}

private val MONEY_PATTERN = Regex("""^(\d+)(?:\.(\d{1,2}))?$""")

private fun normalizeMoneyNumber(unsigned: String): String {
    val lastDot = unsigned.lastIndexOf('.')
    val lastComma = unsigned.lastIndexOf(',')
    return when {
        lastDot >= 0 && lastComma >= 0 -> if (lastComma > lastDot) {
            unsigned.replace(".", "").replace(',', '.')
        } else {
            unsigned.replace(",", "")
        }
        lastComma >= 0 -> stripGroupingOrDecimal(unsigned, ',')
        lastDot >= 0 -> stripGroupingOrDecimal(unsigned, '.')
        else -> unsigned
    }
}

private fun stripGroupingOrDecimal(text: String, separator: Char): String {
    val parts = text.split(separator)
    val grouped = parts.first().isNotEmpty() &&
        parts.first().all(Char::isDigit) &&
        parts.drop(1).all { it.length == 3 && it.all(Char::isDigit) }
    if (grouped) return parts.joinToString("")
    return if (separator == ',') text.replace(',', '.') else text
}

private fun String.blankToNull(): String? = trim().ifBlank { null }

internal fun filterMoneyInput(raw: String): String = buildString {
    var separator = false
    var fractionDigits = 0
    raw.forEach { char ->
        when {
            char.isDigit() && (!separator || fractionDigits < 2) -> {
                append(char)
                if (separator) fractionDigits++
            }
            (char == ',' || char == '.') && !separator && isNotEmpty() -> {
                append(char)
                separator = true
            }
        }
    }
}

internal fun filterPhoneInput(raw: String): String = buildString {
    raw.forEach { char ->
        when {
            char.isDigit() -> append(char)
            char == '+' && isEmpty() -> append('+')
        }
    }
}

private fun LocalDate.toUtcMillis(): Long = Instant.parse("${this}T00:00:00Z").toEpochMilliseconds()

private fun Long.toUtcDate(): LocalDate = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date
