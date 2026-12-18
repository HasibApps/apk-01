package com.example.ui.components

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.EmeraldBrand
import com.example.util.GoogleDriveBackup
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch

private val DrivePurple = Color(0xFF6D28D9)

/**
 * Google Drive ব্যাকআপ: ১) Connect  ২) Backup (_v1, _v2 ...)  ৩) Restore (সবচেয়ে বড় ভার্সন)
 */
@Composable
fun GoogleDriveBackupCard(
    onExportJson: () -> String,
    onImportJson: (String) -> Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appName = stringResource(R.string.app_name)

    var email by remember { mutableStateOf(GoogleDriveBackup.connectedAccount(context)?.email ?: GoogleDriveBackup.savedEmail(context)) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    val connected = GoogleDriveBackup.connectedAccount(context) != null && email != null

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    // Google অনুমতির স্ক্রিন (প্রয়োজন হলে) — শেষে আবার বাটন চাপতে হবে
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) toast("অনুমতি দেওয়া হয়েছে — এবার আবার বাটনটি চাপুন")
        else toast("অনুমতি দেওয়া হয়নি")
    }

    // অ্যাকাউন্ট বাছাই (ডিভাইসের সব Google অ্যাকাউন্ট দেখায়)
    val signInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        try {
            val acc = GoogleSignIn.getSignedInAccountFromIntent(r.data).getResult(ApiException::class.java)
            email = acc.email
            GoogleDriveBackup.saveEmail(context, acc.email)
            toast("কানেক্ট হয়েছে: ${acc.email}")
        } catch (e: ApiException) {
            if (r.resultCode == Activity.RESULT_CANCELED && e.statusCode == 12501) {
                toast("অ্যাকাউন্ট বাছাই বাতিল হয়েছে")
            } else if (e.statusCode == 10) {
                toast("কনফিগারেশন ত্রুটি (কোড ১০): Google Cloud এ এই অ্যাপের Package name ও SHA-1 সঠিকভাবে দিন")
            } else {
                toast("কানেক্ট ব্যর্থ (কোড ${e.statusCode})")
            }
        } catch (e: Exception) {
            toast("কানেক্ট ব্যর্থ: ${e.localizedMessage}")
        }
    }

    fun handleError(e: Exception) {
        when (e) {
            is GoogleDriveBackup.NeedsConsent -> consentLauncher.launch(e.intent)
            else -> toast(e.localizedMessage ?: "অজানা ত্রুটি")
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Google Drive ব্যাকআপ",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = DrivePurple
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = Color(0xFF2563EB), modifier = Modifier.size(34.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("ক্লাউড ব্যাকআপ", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        text = if (connected) "কানেক্টেড: $email" else "কানেক্ট করা নেই",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ১ম: Connect Google Drive
            OutlinedButton(
                onClick = {
                    val client = GoogleDriveBackup.signInClient(context)
                    // আগের সেশন সাইন-আউট করে নিলে প্রতিবার সব অ্যাকাউন্টের তালিকা দেখায়
                    client.signOut().addOnCompleteListener { signInLauncher.launch(client.signInIntent) }
                },
                enabled = busy == null,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, DrivePurple.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("btn_drive_connect")
            ) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = DrivePurple, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Connect Google Drive", color = DrivePurple, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }

            // ২য়: Backup to Google Drive
            Button(
                onClick = {
                    if (!connected) { toast("আগে \"Connect Google Drive\" চেপে অ্যাকাউন্ট বাছুন"); return@Button }
                    scope.launch {
                        busy = "backup"
                        try {
                            val json = onExportJson()
                            val r = GoogleDriveBackup.backup(context, appName, json)
                            toast("Drive এ সেভ হয়েছে: ${r.fileName}")
                        } catch (e: Exception) {
                            handleError(e)
                        } finally {
                            busy = null
                        }
                    }
                },
                enabled = busy == null,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = DrivePurple),
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("btn_drive_backup")
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (busy == "backup") "ব্যাকআপ হচ্ছে..." else "Backup to Google Drive",
                    color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp
                )
            }

            // ৩য়: Restore from Google Drive
            Button(
                onClick = {
                    if (!connected) { toast("আগে \"Connect Google Drive\" চেপে অ্যাকাউন্ট বাছুন"); return@Button }
                    confirmRestore = true
                },
                enabled = busy == null,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldBrand.copy(alpha = 0.2f),
                    contentColor = Color(0xFF047857)
                ),
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("btn_drive_restore")
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = Color(0xFF047857), modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (busy == "restore") "রিস্টোর হচ্ছে..." else "Restore from Google Drive",
                    color = Color(0xFF047857), fontWeight = FontWeight.SemiBold, fontSize = 13.sp
                )
            }
        }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Drive থেকে রিস্টোর করবেন?") },
            text = { Text("Drive এর সর্বশেষ ব্যাকআপ (সবচেয়ে বড় ভার্সন) নামিয়ে এনে বর্তমান সব প্রোফাইলের ডেটা প্রতিস্থাপন করা হবে।") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    scope.launch {
                        busy = "restore"
                        try {
                            val r = GoogleDriveBackup.restoreLatest(context, appName)
                            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { onImportJson(r.json) }
                            if (ok) toast("রিস্টোর সম্পন্ন: ${r.fileName}")
                            else toast("ফাইলটি বৈধ ব্যাকআপ নয়: ${r.fileName}")
                        } catch (e: Exception) {
                            handleError(e)
                        } finally {
                            busy = null
                        }
                    }
                }) { Text("রিস্টোর করুন", color = EmeraldBrand, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("বাতিল") } }
        )
    }
}
