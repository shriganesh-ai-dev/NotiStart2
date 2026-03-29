@file:OptIn(ExperimentalMaterial3Api::class)

package com.shri.notistart2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.shri.notistart2.ui.theme.NotiStart2Theme
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.InputStreamReader
import java.io.OutputStreamWriter

// --- Core Data Models ---
data class AppItem(
    val isFolder: Boolean = false,
    val packageName: String = "",
    val folderName: String = "",
    val apps: List<String> = emptyList()
)

data class AppPreferences(
    val bgColor: Int = android.graphics.Color.TRANSPARENT,
    val textColor: Int = android.graphics.Color.WHITE,
    val divColor: Int = android.graphics.Color.parseColor("#666666"),
    val textSize: Float = 10f
)

data class BackupData(
    val rows: List<List<AppItem>>,
    val bgColor: Int,
    val textColor: Int,
    val divColor: Int,
    val textSize: Float = 10f
)

class MainActivity : ComponentActivity() {

    private val pendingEditSlot = MutableStateFlow<Pair<Int, Int>?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkIntentForEdit(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkIntentForEdit(intent)

        setContent {
            NotiStart2Theme {
                val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                var rows by remember { mutableStateOf(loadSettings(this)) }
                var prefs by remember { mutableStateOf(loadPreferences(this)) }

                // Dialog States
                var showSlotActionPicker by remember { mutableStateOf<Pair<Int, Int>?>(null) }
                var showAppPickerForSlot by remember { mutableStateOf<Pair<Int, Int>?>(null) }
                var showFolderPickerForSlot by remember { mutableStateOf<Pair<Int, Int>?>(null) }
                var menuExpanded by remember { mutableStateOf(false) }
                var showCustomizeDialog by remember { mutableStateOf(false) }

                val editSlot by pendingEditSlot.collectAsState()
                LaunchedEffect(editSlot) {
                    if (editSlot != null) {
                        showFolderPickerForSlot = editSlot
                        pendingEditSlot.value = null
                    }
                }

                LaunchedEffect(rows) { saveSettings(this@MainActivity, rows) }
                LaunchedEffect(prefs) { savePreferences(this@MainActivity, prefs) }

                val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                    uri?.let {
                        try {
                            contentResolver.openOutputStream(it)?.use { out ->
                                val writer = OutputStreamWriter(out)
                                writer.write(Gson().toJson(BackupData(rows, prefs.bgColor, prefs.textColor, prefs.divColor, prefs.textSize)))
                                writer.flush()
                                Toast.makeText(this@MainActivity, "Exported successfully", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) { e.printStackTrace() }
                    }
                }

                val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let {
                        try {
                            contentResolver.openInputStream(it)?.use { input ->
                                val json = InputStreamReader(input).readText()
                                try {
                                    val backup = Gson().fromJson(json, BackupData::class.java)
                                    rows = backup.rows
                                    // Handle legacy backups where textSize wasn't saved (Gson defaults missing floats to 0f)
                                    val parsedTextSize = if (backup.textSize == 0f) 10f else backup.textSize
                                    prefs = AppPreferences(backup.bgColor, backup.textColor, backup.divColor, parsedTextSize)
                                } catch (e: Exception) {
                                    val type = object : TypeToken<List<List<String>>>() {}.type
                                    val old: List<List<String>> = Gson().fromJson(json, type)
                                    rows = old.map { r -> r.map { pkg -> AppItem(isFolder = false, packageName = pkg) } }
                                }
                                Toast.makeText(this@MainActivity, "Imported successfully", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(this@MainActivity, "Failed to import", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("NotiStart2") },
                            navigationIcon = {
                                Box {
                                    IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.Menu, "Menu") }
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Add to notification") },
                                            onClick = {
                                                saveSettings(this@MainActivity, rows)
                                                savePreferences(this@MainActivity, prefs)
                                                NotificationHelper.startNotificationService(this@MainActivity)
                                                menuExpanded = false
                                                Toast.makeText(this@MainActivity, "Added to notification", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Remove from notification") },
                                            onClick = {
                                                NotificationHelper.stopNotificationService(this@MainActivity)
                                                menuExpanded = false
                                                Toast.makeText(this@MainActivity, "Removed from notification", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Customize") },
                                            onClick = { showCustomizeDialog = true; menuExpanded = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Export settings") },
                                            onClick = { exportLauncher.launch("notistart_backup.json"); menuExpanded = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Import settings") },
                                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")); menuExpanded = false }
                                        )
                                    }
                                }
                            }
                        )
                    },
                    floatingActionButtonPosition = FabPosition.Center,
                    floatingActionButton = {
                        FloatingActionButton(onClick = {
                            if (rows.size < 5) rows = rows + listOf(MutableList(6) { AppItem() })
                            else Toast.makeText(this@MainActivity, "Maximum 5 rows allowed", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.Add, "Add Row")
                        }
                    }
                ) { padding ->
                    Column(modifier = Modifier.padding(padding).fillMaxSize().padding(16.dp)) {
                        rows.forEachIndexed { rowIndex, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().height(80.dp).padding(bottom = 8.dp).border(1.dp, Color.Gray),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                row.forEachIndexed { colIndex, item ->
                                    Box(
                                        modifier = Modifier.weight(1f).fillMaxHeight().clickable {
                                            showSlotActionPicker = Pair(rowIndex, colIndex)
                                        },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (item.isFolder) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Icon(
                                                    painterResource(id = R.drawable.ic_folder),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(36.dp),
                                                    tint = Color.Unspecified
                                                )
                                                Text(item.folderName, fontSize = prefs.textSize.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        } else if (item.packageName.isNotEmpty()) {
                                            AppIconView(pkg = item.packageName, context = this@MainActivity, textSize = prefs.textSize)
                                        } else {
                                            Text("+", fontSize = 24.sp, color = Color.Gray)
                                        }
                                    }
                                    if (colIndex < 5) {
                                        Spacer(modifier = Modifier.width(2.dp).fillMaxHeight().background(Color.Gray))
                                    }
                                }
                            }
                        }
                    }
                }

                if (showSlotActionPicker != null) {
                    val r = showSlotActionPicker!!.first
                    val c = showSlotActionPicker!!.second
                    val isFolder = rows[r][c].isFolder

                    AlertDialog(
                        onDismissRequest = { showSlotActionPicker = null },
                        title = { Text("Choose Action") },
                        text = {
                            Column {
                                Button(onClick = { showAppPickerForSlot = showSlotActionPicker; showSlotActionPicker = null }, modifier = Modifier.fillMaxWidth()) { Text("Select App") }
                                Button(onClick = { showFolderPickerForSlot = showSlotActionPicker; showSlotActionPicker = null }, modifier = Modifier.fillMaxWidth()) { Text(if (isFolder) "Edit Folder" else "Create Folder") }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        val newRows = rows.map { it.toMutableList() }.toMutableList()
                                        newRows[r][c] = AppItem()
                                        rows = newRows
                                        saveSettings(this@MainActivity, rows)
                                        NotificationHelper.startNotificationService(this@MainActivity)
                                        showSlotActionPicker = null
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Clear Slot", color = Color.Red) }
                            }
                        },
                        confirmButton = { TextButton(onClick = { showSlotActionPicker = null }) { Text("Cancel") } }
                    )
                }

                if (showAppPickerForSlot != null) {
                    AppPickerDialog(
                        context = this,
                        onDismiss = { showAppPickerForSlot = null },
                        onAppSelected = { pkg ->
                            val r = showAppPickerForSlot!!.first
                            val c = showAppPickerForSlot!!.second
                            val newRows = rows.map { it.toMutableList() }.toMutableList()
                            newRows[r][c] = AppItem(isFolder = false, packageName = pkg)
                            rows = newRows
                            saveSettings(this@MainActivity, rows)
                            NotificationHelper.startNotificationService(this@MainActivity)
                            showAppPickerForSlot = null
                        }
                    )
                }

                if (showFolderPickerForSlot != null) {
                    val r = showFolderPickerForSlot!!.first
                    val c = showFolderPickerForSlot!!.second
                    val currentItem = rows[r][c]

                    FolderSetupDialog(
                        context = this,
                        initialName = currentItem.folderName,
                        initialApps = currentItem.apps,
                        onDismiss = { showFolderPickerForSlot = null },
                        onSave = { name, apps ->
                            val newRows = rows.map { it.toMutableList() }.toMutableList()
                            newRows[r][c] = AppItem(isFolder = true, folderName = name, apps = apps)
                            rows = newRows
                            saveSettings(this@MainActivity, rows)
                            NotificationHelper.startNotificationService(this@MainActivity)
                            showFolderPickerForSlot = null
                        }
                    )
                }

                if (showCustomizeDialog) {
                    CustomizeDialog(
                        initialPrefs = prefs,
                        onDismiss = { showCustomizeDialog = false },
                        onSave = { updatedPrefs ->
                            prefs = updatedPrefs
                            showCustomizeDialog = false
                            savePreferences(this@MainActivity, updatedPrefs)
                            NotificationHelper.startNotificationService(this@MainActivity)
                        }
                    )
                }
            }
        }
    }

    private fun checkIntentForEdit(intent: Intent?) {
        val r = intent?.getIntExtra("edit_folder_row", -1) ?: -1
        val c = intent?.getIntExtra("edit_folder_col", -1) ?: -1
        if (r != -1 && c != -1) {
            pendingEditSlot.value = Pair(r, c)
            intent?.removeExtra("edit_folder_row")
            intent?.removeExtra("edit_folder_col")
        }
    }

    private fun saveSettings(context: Context, rows: List<List<AppItem>>) {
        context.getSharedPreferences("NotiStartPrefs", Context.MODE_PRIVATE).edit().putString("rows", Gson().toJson(rows)).apply()
    }

    private fun loadSettings(context: Context): List<List<AppItem>> {
        val json = context.getSharedPreferences("NotiStartPrefs", Context.MODE_PRIVATE).getString("rows", null) ?: return listOf(MutableList(6) { AppItem() })
        return try {
            val type = object : TypeToken<List<List<AppItem>>>() {}.type
            Gson().fromJson(json, type)
        } catch (e: Exception) {
            try {
                val type = object : TypeToken<List<List<String>>>() {}.type
                val old: List<List<String>> = Gson().fromJson(json, type)
                old.map { r -> r.map { pkg -> AppItem(isFolder = false, packageName = pkg) } }
            } catch (e2: Exception) { listOf(MutableList(6) { AppItem() }) }
        }
    }

    private fun savePreferences(c: Context, prefs: AppPreferences) {
        c.getSharedPreferences("NotiStartPrefs", Context.MODE_PRIVATE).edit()
            .putInt("bgColor", prefs.bgColor)
            .putInt("textColor", prefs.textColor)
            .putInt("divColor", prefs.divColor)
            .putFloat("textSize", prefs.textSize)
            .apply()
    }

    private fun loadPreferences(c: Context): AppPreferences {
        val p = c.getSharedPreferences("NotiStartPrefs", Context.MODE_PRIVATE)
        return AppPreferences(
            bgColor = p.getInt("bgColor", android.graphics.Color.TRANSPARENT),
            textColor = p.getInt("textColor", android.graphics.Color.WHITE),
            divColor = p.getInt("divColor", android.graphics.Color.parseColor("#666666")),
            textSize = p.getFloat("textSize", 10f)
        )
    }
}

// -------------------------------------------------------------------
// COMPOSE COMPONENTS
// -------------------------------------------------------------------

@Composable
fun FolderSetupDialog(
    context: Context,
    initialName: String,
    initialApps: List<String>,
    onDismiss: () -> Unit,
    onSave: (String, List<String>) -> Unit
) {
    var folderName by remember { mutableStateOf(if (initialName.isEmpty()) "New Folder" else initialName) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedApps by remember { mutableStateOf(initialApps.toSet()) }
    val pm = context.packageManager

    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        r.sortedWith(
            compareBy<android.content.pm.ResolveInfo> { !initialApps.contains(it.activityInfo.packageName) }
                .thenBy { it.loadLabel(pm).toString().lowercase() }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { OutlinedTextField(value = folderName, onValueChange = { folderName = it }, label = { Text("Folder Name") }) },
        text = {
            Column {
                Text("Selected: ${selectedApps.size} / 16", color = if (selectedApps.size == 16) Color.Red else Color.Gray)
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search apps...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                    val filtered = apps.filter { it.loadLabel(pm).toString().contains(searchQuery, ignoreCase = true) }

                    items(
                        count = filtered.size,
                        itemContent = { index ->
                            val resolveInfo = filtered[index]
                            val pkg = resolveInfo.activityInfo.packageName
                            val isChecked = selectedApps.contains(pkg)

                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (isChecked) selectedApps = selectedApps - pkg
                                    else if (selectedApps.size < 16) selectedApps = selectedApps + pkg
                                }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = isChecked, onCheckedChange = null)
                                Spacer(modifier = Modifier.width(8.dp))

                                val iconBitmap = remember(resolveInfo) {
                                    try {
                                        resolveInfo.loadIcon(pm).toBitmap().asImageBitmap()
                                    } catch (e: Exception) { null }
                                }

                                if (iconBitmap != null) {
                                    Image(bitmap = iconBitmap, contentDescription = null, modifier = Modifier.size(32.dp))
                                }

                                Spacer(modifier = Modifier.width(16.dp))
                                Text(resolveInfo.loadLabel(pm).toString(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(folderName, selectedApps.toList()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AppPickerDialog(context: Context, onDismiss: () -> Unit, onAppSelected: (String) -> Unit) {
    var searchQuery by remember { mutableStateOf("") }
    val pm = context.packageManager

    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        r.sortedBy { it.loadLabel(pm).toString().lowercase() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Application") },
        text = {
            Column {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search apps...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    val filteredApps = apps.filter { it.loadLabel(pm).toString().contains(searchQuery, ignoreCase = true) }

                    items(
                        count = filteredApps.size,
                        itemContent = { index ->
                            val resolveInfo = filteredApps[index]
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onAppSelected(resolveInfo.activityInfo.packageName)
                                }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val iconBitmap = remember(resolveInfo) {
                                    try {
                                        resolveInfo.loadIcon(pm).toBitmap().asImageBitmap()
                                    } catch (e: Exception) { null }
                                }

                                if (iconBitmap != null) {
                                    Image(bitmap = iconBitmap, contentDescription = null, modifier = Modifier.size(40.dp))
                                } else {
                                    Box(modifier = Modifier.size(40.dp).background(Color.LightGray))
                                }

                                Spacer(modifier = Modifier.width(16.dp))
                                Text(resolveInfo.loadLabel(pm).toString())
                            }
                        }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AppIconView(pkg: String, context: Context, textSize: Float) {
    val pm = context.packageManager
    val appData = remember(pkg) {
        try {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            Pair(pm.getApplicationLabel(appInfo).toString(), pm.getApplicationIcon(appInfo).toBitmap().asImageBitmap())
        } catch (e: Exception) { null }
    }

    if (appData != null) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(2.dp)) {
            Image(bitmap = appData.second, contentDescription = appData.first, modifier = Modifier.size(36.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = appData.first, fontSize = textSize.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    } else {
        Text("Missing", fontSize = textSize.sp, color = Color.Red, textAlign = TextAlign.Center)
    }
}

@Composable
fun CustomizeDialog(
    initialPrefs: AppPreferences,
    onDismiss: () -> Unit,
    onSave: (AppPreferences) -> Unit
) {
    var prefs by remember { mutableStateOf(initialPrefs) }
    var pickingColorFor by remember { mutableStateOf<String?>(null) } // "bg", "text", "div"

    // Render Color Picker on top if active
    if (pickingColorFor != null) {
        val initialColor = when (pickingColorFor) {
            "bg" -> prefs.bgColor
            "text" -> prefs.textColor
            else -> prefs.divColor
        }
        val title = when (pickingColorFor) {
            "bg" -> "Background Color"
            "text" -> "Text Color"
            else -> "Divider Color"
        }

        ColorPickerDialog(
            title = title,
            initialColor = initialColor,
            onDismiss = { pickingColorFor = null },
            onColorSelected = { selectedColor ->
                prefs = when (pickingColorFor) {
                    "bg" -> prefs.copy(bgColor = selectedColor)
                    "text" -> prefs.copy(textColor = selectedColor)
                    else -> prefs.copy(divColor = selectedColor)
                }
                pickingColorFor = null
            }
        )
    }

    // Main Customize View
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize Notification") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("Live Preview", fontSize = 12.sp, color = Color.Gray)
                Box(modifier = Modifier.fillMaxWidth().height(64.dp).background(Color(prefs.bgColor)).border(1.dp, Color.LightGray)) {
                    Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = Color(prefs.textColor), modifier = Modifier.size(40.dp))
                            Text("App 1", color = Color(prefs.textColor), fontSize = prefs.textSize.sp)
                        }
                        Box(modifier = Modifier.width(2.dp).fillMaxHeight().background(Color(prefs.divColor)))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = Color(prefs.textColor), modifier = Modifier.size(40.dp))
                            Text("App 2", color = Color(prefs.textColor), fontSize = prefs.textSize.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))

                Text("Text Size: ${prefs.textSize.toInt()} sp", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Slider(
                    value = prefs.textSize,
                    onValueChange = { prefs = prefs.copy(textSize = it) },
                    valueRange = 6f..20f,
                    steps = 13 // Allows stepping cleanly through integers
                )

                Spacer(modifier = Modifier.height(16.dp))
                Text("Colors (Tap to edit)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(8.dp))

                ColorRow("Background Color", prefs.bgColor) { pickingColorFor = "bg" }
                ColorRow("Text Color", prefs.textColor) { pickingColorFor = "text" }
                ColorRow("Divider Color", prefs.divColor) { pickingColorFor = "div" }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(prefs) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ColorRow(label: String, colorInt: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 14.sp)
        Box(
            modifier = Modifier.size(40.dp).background(Color(colorInt)).border(1.dp, Color.LightGray)
        )
    }
}

// Custom HSV + Transparency Color Picker Screen
@Composable
fun ColorPickerDialog(
    title: String,
    initialColor: Int,
    onDismiss: () -> Unit,
    onColorSelected: (Int) -> Unit
) {
    // Extract HSV arrays from initial Android int color
    val hsv = remember { FloatArray(3).apply { android.graphics.Color.colorToHSV(initialColor, this) } }

    // Sliders state
    var alpha by remember { mutableStateOf(android.graphics.Color.alpha(initialColor) / 255f) }
    var hue by remember { mutableStateOf(hsv[0]) }
    var sat by remember { mutableStateOf(hsv[1]) }
    var value by remember { mutableStateOf(hsv[2]) }

    // Reconstruct color live
    val liveColor = remember(alpha, hue, sat, value) {
        android.graphics.Color.HSVToColor((alpha * 255).toInt(), floatArrayOf(hue, sat, value))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                // Color Preview Box
                Box(modifier = Modifier.fillMaxWidth().height(60.dp).background(Color(liveColor)).border(1.dp, Color.Gray))
                Spacer(modifier = Modifier.height(16.dp))

                Text("Transparency", fontSize = 12.sp)
                Slider(value = alpha, onValueChange = { alpha = it }, valueRange = 0f..1f)

                Text("Hue (Color)", fontSize = 12.sp)
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)

                Text("Saturation (Intensity)", fontSize = 12.sp)
                Slider(value = sat, onValueChange = { sat = it }, valueRange = 0f..1f)

                Text("Lightness (Brightness)", fontSize = 12.sp)
                Slider(value = value, onValueChange = { value = it }, valueRange = 0f..1f)
            }
        },
        confirmButton = { TextButton(onClick = { onColorSelected(liveColor) }) { Text("Select") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
