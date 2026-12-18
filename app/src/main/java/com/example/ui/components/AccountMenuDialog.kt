package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.Profile
import com.example.data.StudyRepository
import com.example.ui.theme.EmeraldBrand

/**
 * অ্যাকাউন্ট আইকনে ক্লিক করলে খোলা ছোট পেজ:
 *  - উপর থেকে নিচে বাটন: Main, FRB'24, FRB'25, FRB'26 (+ নিজের যোগ করা বাটন)
 *  - ⚙ সেটিংস (পাসওয়ার্ড hasib99): নাম পরিবর্তন, ডিলিট, নতুন বাটন যোগ
 */
@Composable
fun AccountMenuDialog(
    profiles: List<Profile>,
    activeProfileId: String,
    onSelect: (String) -> Unit,
    onRename: (id: String, newName: String) -> Unit,
    onDelete: (id: String) -> Unit,
    onAdd: (name: String) -> Unit,
    onDismiss: () -> Unit,
    adminHidden: Boolean = false,
    onToggleAdminHidden: () -> Unit = {}
) {
    var askAdminToggle by remember { mutableStateOf(false) }
    var askPassword by remember { mutableStateOf(false) }
    var manageMode by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Profile?>(null) }
    var deleteTarget by remember { mutableStateOf<Profile?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (manageMode) "বাটন সেটিংস" else "অ্যাকাউন্ট",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (manageMode) "নাম পরিবর্তন, ডিলিট বা নতুন বাটন যোগ করুন"
                            else "একটি বাটন বেছে নিন",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            if (manageMode) manageMode = false else askPassword = true
                        }
                    ) {
                        Icon(
                            imageVector = if (manageMode) Icons.Default.Check else Icons.Default.Settings,
                            contentDescription = "Account settings",
                            tint = EmeraldBrand
                        )
                    }
                    // Edit Admin: পাসওয়ার্ড দিলে সব অ্যাডমিন বাটন hide / আবার show
                    IconButton(
                        onClick = { askAdminToggle = true },
                        modifier = Modifier.testTag("btn_edit_admin")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = "Edit Admin",
                            tint = if (adminHidden) Color(0xFFF59E0B) else EmeraldBrand
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    profiles.forEach { p ->
                        val selected = p.id == activeProfileId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) EmeraldBrand.copy(alpha = 0.18f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    1.dp,
                                    if (selected) EmeraldBrand else Color.Transparent,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = !manageMode) {
                                    onSelect(p.id)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = p.name,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (selected) EmeraldBrand else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (manageMode) {
                                IconButton(onClick = { renameTarget = p }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = "Rename", tint = Color(0xFF38BDF8), modifier = Modifier.size(19.dp))
                                }
                                if (p.id != StudyRepository.MAIN_PROFILE_ID) {
                                    IconButton(onClick = { deleteTarget = p }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(19.dp))
                                    }
                                }
                            } else if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = EmeraldBrand, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (manageMode) {
                        Button(
                            onClick = { showAdd = true },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldBrand),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("নতুন বাটন যোগ করুন", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (askAdminToggle) {
        AdminPasswordDialog(
            actionName = "Edit Admin",
            onDismiss = { askAdminToggle = false },
            onUnlocked = { askAdminToggle = false; onToggleAdminHidden() }
        )
    }

    if (askPassword) {
        AdminPasswordDialog(
            actionName = "অ্যাকাউন্ট বাটন সেটিংস",
            onDismiss = { askPassword = false },
            onUnlocked = { askPassword = false; manageMode = true }
        )
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = "বাটনের নাম পরিবর্তন",
            initial = target.name,
            confirmLabel = "সেভ",
            onDismiss = { renameTarget = null },
            onConfirm = { onRename(target.id, it); renameTarget = null }
        )
    }

    if (showAdd) {
        NameInputDialog(
            title = "নতুন বাটন",
            initial = "",
            confirmLabel = "যোগ করুন",
            onDismiss = { showAdd = false },
            onConfirm = { onAdd(it); showAdd = false }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("\"${target.name}\" মুছবেন?") },
            text = { Text("এই বাটনের সব বিষয়, লিংক ও নোট স্থায়ীভাবে মুছে যাবে।") },
            confirmButton = {
                TextButton(onClick = { onDelete(target.id); deleteTarget = null }) {
                    Text("ডিলিট", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("বাতিল") } }
        )
    }
}

@Composable
private fun NameInputDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("বাটনের নাম") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }, enabled = text.isNotBlank()) {
                Text(confirmLabel, color = EmeraldBrand, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল") } }
    )
}
