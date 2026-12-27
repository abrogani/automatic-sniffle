package com.abrogani.cloudstream.settings.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.abrogani.cloudstream.repo.Repo
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddRepoSheet(adding: Boolean, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CloudStreamColors.Surface) {
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Repository link or short code") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(CloudStreamIcons.Github, contentDescription = null, modifier = Modifier.size(24.dp)) },
                trailingIcon = {
                    RoundButton(CloudStreamIcons.Paste, "Paste", { context.clipboardText()?.let { input = it } })
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (input.isNotBlank()) onAdd(input) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(CloudStreamIcons.Shield, null, Modifier.size(20.dp), tint = CloudStreamColors.Muted)
                Text(
                    text = "Plugins run code in this app. Only add repositories you trust.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CloudStreamColors.Muted,
                )
            }
            Tile(
                icon = CloudStreamIcons.Add,
                label = "Add",
                onClick = { onAdd(input) },
                selected = input.isNotBlank(),
                enabled = input.isNotBlank(),
                busy = adding,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoveRepoSheet(repo: Repo, installed: Int, onRemove: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CloudStreamColors.Surface) {
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RemoteIcon(repo.iconUrl, CloudStreamIcons.Github, 56.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(repo.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (installed > 0) {
                        Text(
                            text = if (installed == 1) "Also removes 1 plugin" else "Also removes $installed plugins",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CloudStreamColors.Muted,
                        )
                    }
                }
            }
            Tile(
                icon = CloudStreamIcons.Delete,
                label = "Remove repository",
                onClick = onRemove,
                selected = true,
                accent = CloudStreamColors.Alert,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun Context.clipboardText(): String? =
    (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
        ?.primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
