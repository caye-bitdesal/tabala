package com.bitdesal.tabala.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.i18n.LocalLanguage
import com.bitdesal.tabala.i18n.LocalSelectLanguage
import com.bitdesal.tabala.i18n.label
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaIcons
import org.jetbrains.compose.resources.stringResource
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.language

@Composable
internal fun LoginLanguageSelector(modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = TabalaColors.White,
                contentColor = TabalaColors.Navy,
            ),
        ) {
            LanguageLabel()
            Spacer(Modifier.width(8.dp))
            LanguageChevron(expanded)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = TabalaColors.White,
        ) {
            LanguageOptions(onDismiss = { expanded = false })
        }
    }
}

@Composable
internal fun UserLanguageSelector(onDismiss: () -> Unit) {
    // Expand inline to keep keyboard focus in the user menu or bottom sheet.
    var expanded by remember { mutableStateOf(false) }
    DropdownMenuItem(
        text = { LanguageLabel() },
        trailingIcon = { LanguageChevron(expanded) },
        modifier = Modifier.semantics {
            if (expanded) {
                collapse { expanded = false; true }
            } else {
                expand { expanded = true; true }
            }
        },
        onClick = { expanded = !expanded },
    )
    if (expanded) LanguageOptions(onDismiss)
}

@Composable
private fun LanguageLabel() {
    val language = LocalLanguage.current
    Text("${stringResource(Res.string.language)}: ${language.label(language)}")
}

@Composable
private fun LanguageChevron(expanded: Boolean) {
    Icon(
        imageVector = TabalaIcons.ChevronDown,
        contentDescription = null,
        modifier = Modifier.size(16.dp).rotate(if (expanded) 180f else 0f),
    )
}

@Composable
private fun LanguageOptions(onDismiss: () -> Unit) {
    val language = LocalLanguage.current
    val selectLanguage = LocalSelectLanguage.current
    Column(Modifier.selectableGroup()) {
        PreferredLocale.entries.forEach { option ->
            val active = option == language
            DropdownMenuItem(
                text = { Text(option.label(language)) },
                trailingIcon = { RadioButton(selected = active, onClick = null) },
                modifier = Modifier.semantics {
                    role = Role.RadioButton
                    selected = active
                },
                onClick = {
                    // Confirming the cached language at login is also an explicit choice.
                    selectLanguage(option)
                    onDismiss()
                },
            )
        }
    }
}
