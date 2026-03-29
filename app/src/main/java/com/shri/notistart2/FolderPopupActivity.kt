package com.shri.notistart2

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.shri.notistart2.ui.theme.NotiStart2Theme

class FolderPopupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val folderName = intent.getStringExtra("folder_name") ?: "Folder"
        val apps = intent.getStringArrayListExtra("folder_apps") ?: arrayListOf()
        val rowIndex = intent.getIntExtra("row_index", -1)
        val colIndex = intent.getIntExtra("col_index", -1)

        setContent {
            NotiStart2Theme {
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text(folderName, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    text = {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(apps.size + 1) { index ->
                                if (index < apps.size) {
                                    PopupAppIcon(pkg = apps[index], context = this@FolderPopupActivity) {
                                        finish()
                                    }
                                } else {
                                    // Add the Edit Button to the end of the folder grid
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.clickable {
                                            val editIntent = Intent(this@FolderPopupActivity, MainActivity::class.java).apply {
                                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                                putExtra("edit_folder_row", rowIndex)
                                                putExtra("edit_folder_col", colIndex)
                                            }
                                            startActivity(editIntent)
                                            finish() // Close folder popup
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit Folder",
                                            modifier = Modifier.size(48.dp).padding(12.dp)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Edit", fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { finish() }) { Text("Close") } }
                )
            }
        }
    }
}

@Composable
fun PopupAppIcon(pkg: String, context: Context, onClick: () -> Unit) {
    val pm = context.packageManager

    val appData = remember(pkg) {
        try {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            Pair(
                pm.getApplicationLabel(appInfo).toString(),
                pm.getApplicationIcon(appInfo).toBitmap().asImageBitmap()
            )
        } catch (e: Exception) {
            null
        }
    }

    if (appData != null) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable {
                val intent = pm.getLaunchIntentForPackage(pkg)
                if (intent != null) { context.startActivity(intent) }
                onClick()
            }
        ) {
            Image(
                bitmap = appData.second,
                contentDescription = appData.first,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = appData.first,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
        Text("Missing", fontSize = 10.sp, color = Color.Red)
    }
}
