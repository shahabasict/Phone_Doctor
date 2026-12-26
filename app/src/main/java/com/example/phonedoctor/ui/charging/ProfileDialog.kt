package com.example.phonedoctor.ui.charging

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.phonedoctor.ui.theme.PdColors

/** Create or rename a charger profile. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProfileDialog(
    title: String,
    initialName: String = "",
    initialNotes: String = "",
    confirmLabel: String = "Save",
    onDismiss: () -> Unit,
    onConfirm: (name: String, notes: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var notes by remember { mutableStateOf(initialNotes) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = PdColors.Accent,
        unfocusedBorderColor = PdColors.Outline,
        cursorColor = PdColors.Accent,
        focusedLabelColor = PdColors.Accent,
    )
    AlertDialog(
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        onDismissRequest = onDismiss,
        containerColor = PdColors.SurfaceRaised,
        title = { Text(title, color = PdColors.TextPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Name, e.g. Anker 30W + braided") },
                    singleLine = true,
                    colors = colors,
                    modifier = Modifier.fillMaxWidth().testTag("profile_name"),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(120) },
                    label = { Text("Notes (optional)") },
                    colors = colors,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, notes) }, enabled = name.isNotBlank(), modifier = Modifier.testTag("profile_save")) {
                Text(confirmLabel, color = if (name.isNotBlank()) PdColors.Accent else PdColors.TextTertiary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = PdColors.TextSecondary) } },
    )
}
