package com.openpos.app.ui.staff

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.openpos.app.data.RecoveryCode
import com.openpos.app.data.entity.StaffUser
import com.openpos.app.data.isActiveAdmin
import com.openpos.app.data.pinTakenBy

/**
 * Shows a brand-new recovery code. This is the only time it's ever shown —
 * just a hash is kept — so the dialog can't be closed until the owner says
 * they've written it down.
 */
@Composable
fun NewRecoveryCodeDialog(code: String, onDone: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("Write down your recovery code") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "If every admin PIN is ever forgotten, tap \"Forgot admin PIN?\" on the lock " +
                        "screen and type this code to set a new one. Nothing is deleted."
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    code,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "This is the only time it's shown. Keep it on paper, away from the shop " +
                        "counter: anyone with it can make themselves an admin on this phone.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { confirmed = !confirmed },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
                    Text("I've written it down")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = confirmed, onClick = onDone) { Text("Done") }
        }
    )
}

/**
 * "Forgot admin PIN?" on the lock screen: the recovery code, then a new PIN
 * for one admin account, then straight in as that admin.
 */
@Composable
fun ForgotAdminPinDialog(
    allStaff: List<StaffUser>,
    onDismiss: () -> Unit,
    onReset: (StaffUser) -> Unit
) {
    val context = LocalContext.current
    val hasCode = remember { RecoveryCode.isSetUp(context) }
    var verified by remember { mutableStateOf(false) }
    var codeText by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf<String?>(null) }
    val admins = allStaff.filter { it.isActiveAdmin() }
    var chosenId by remember { mutableStateOf<Long?>(null) }
    val chosen = admins.firstOrNull { it.id == chosenId } ?: admins.firstOrNull()
    var newPin by remember { mutableStateOf("") }
    val pinOwner = if (chosen != null && newPin.length >= 4) pinTakenBy(allStaff, newPin, chosen.id) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (verified) "Set a new admin PIN" else "Forgot admin PIN?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    !hasCode -> Text(
                        "No recovery code was made on this phone, so an admin PIN can't be " +
                            "reset from here. If another admin knows their PIN, they can set a " +
                            "new one for you in Settings > Manage staff."
                    )
                    !verified -> {
                        Text("Type the recovery code you wrote down when the PIN lock was turned on.")
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = codeText,
                            onValueChange = { codeText = it.take(20); codeError = null },
                            label = { Text("Recovery code") },
                            placeholder = { Text("XXXX-XXXX-XXXX") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                keyboardType = KeyboardType.Ascii
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        codeError?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    chosen == null -> Text(
                        "There's no active admin account. Close this and restart the app: the " +
                            "PIN lock switches itself off when no admin can open it."
                    )
                    else -> {
                        if (admins.size > 1) {
                            Text("Which admin account?", style = MaterialTheme.typography.labelLarge)
                            admins.forEach { admin ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { chosenId = admin.id },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = admin.id == chosen.id, onClick = { chosenId = admin.id })
                                    Text(admin.name)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        } else {
                            Text("New PIN for ${chosen.name}, the admin account.")
                            Spacer(Modifier.height(10.dp))
                        }
                        OutlinedTextField(
                            value = newPin,
                            onValueChange = { newPin = it.filter { c -> c.isDigit() }.take(8) },
                            label = { Text("New PIN (4+ digits)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                        pinOwner?.let {
                            Spacer(Modifier.height(6.dp))
                            Text("$it already uses this PIN. Pick another.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                !hasCode -> TextButton(onClick = onDismiss) { Text("OK") }
                !verified -> TextButton(
                    enabled = codeText.isNotBlank(),
                    onClick = {
                        if (RecoveryCode.matches(context, codeText)) verified = true
                        else codeError = "That isn't this phone's recovery code."
                    }
                ) { Text("Next") }
                chosen == null -> TextButton(onClick = onDismiss) { Text("OK") }
                else -> TextButton(
                    enabled = newPin.length >= 4 && pinOwner == null,
                    onClick = { onReset(chosen.copy(pin = newPin)) }
                ) { Text("Save and log in") }
            }
        },
        dismissButton = {
            if (hasCode) TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
