package com.example.doitday

import android.Manifest
import android.app.TimePickerDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bun
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.Calendar

class MainActivity : ComponentActivity() {
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { MainScreen() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Store.rollover()
    }
}

@Composable
fun MainScreen() {
    var tab by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Text(
            "Do it Day",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(16.dp)
        )
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Дела") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Оформление") })
        }
        if (tab == 0) TasksTab() else LookTab()
    }
}

private fun pickTime(ctx: Context, onPicked: (Long) -> Unit) {
    val now = Calendar.getInstance()
    TimePickerDialog(ctx, { _, hour, minute ->
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        if (at > System.currentTimeMillis()) onPicked(at)
        else Toast.makeText(ctx, "Это время сегодня уже прошло", Toast.LENGTH_SHORT).show()
    }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show()
}

@Composable
fun TasksTab() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(0L) }

    Column(Modifier.padding(16.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Что сделать сегодня?") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(onClick = { if (at > 0) at = 0L else pickTime(ctx) { at = it } }) {
                Text(if (at > 0) "⏰ ${formatTime(at)}  ✕" else "⏰ Напомнить")
            }
            Button(
                enabled = text.isNotBlank(),
                onClick = {
                    Store.add(text.trim(), at)
                    text = ""
                    at = 0L
                }
            ) { Text("Добавить") }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(Store.sorted(), key = { it.id }) { task ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = task.done, onCheckedChange = { Store.setDone(task.id, it) })
                    Text(
                        task.text,
                        modifier = Modifier.weight(1f),
                        textDecoration = if (task.done) TextDecoration.LineThrough else null
                    )
                    TextButton(onClick = {
                        if (task.remindAt > 0) Store.setReminder(task.id, 0L)
                        else pickTime(ctx) { Store.setReminder(task.id, it) }
                    }) {
                        Text(if (task.remindAt > 0) formatTime(task.remindAt) else "⏰")
                    }
                    TextButton(onClick = { Store.delete(task.id) }) { Text("✕") }
                }
            }
        }
    }
}

@Composable
fun LookTab() {
    val ctx = LocalContext.current
    val look = Store.look
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    File(ctx.filesDir, "bg.img").outputStream().use { input.copyTo(it) }
                }
                Store.updateLook(
                    Store.look.copy(bg = Bg.PHOTO, photoVersion = System.currentTimeMillis())
                )
            } catch (e: Exception) {
                Toast.makeText(ctx, "Не удалось открыть фото", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Preview(Modifier.align(Alignment.CenterHorizontally))

        Button(onClick = { setWallpaper(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Text("Установить на рабочий стол")
        }

        Bg.values().groupBy { it.group }.forEach { (group, list) ->
            Text(group, style = MaterialTheme.typography.titleMedium)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                list.forEach { bg ->
                    FilterChip(
                        selected = look.bg == bg,
                        onClick = {
                            if (bg == Bg.PHOTO) {
                                photoPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            } else {
                                Store.updateLook(look.copy(bg = bg))
                            }
                        },
                        label = { Text(bg.title) }
                    )
                }
            }
        }

        Setting("Видимость текста", look.textAlpha, 0.1f..1f) {
            Store.updateLook(Store.look.copy(textAlpha = it))
        }
        Setting("Плотность подложки", look.panelAlpha, 0f..1f) {
            Store.updateLook(Store.look.copy(panelAlpha = it))
        }
        Setting("Затемнение фона", look.dim, 0f..0.8f) {
            Store.updateLook(Store.look.copy(dim = it))
        }
        Setting("Размер текста", look.textSize, 12f..30f) {
            Store.updateLook(Store.look.copy(textSize = it))
        }
        Setting("Положение по высоте", look.top, 0.05f..0.6f) {
            Store.updateLook(Store.look.copy(top = it))
        }
    }
}

@Composable
fun Setting(
    title: String, value: Float,
    range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit
) {
    Column {
        Text(title)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
fun Preview(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val dm = ctx.resources.displayMetrics
    val w = dm.widthPixels
    val h = dm.heightPixels
    val scene = remember { Scene(ctx.applicationContext) }
    var t by remember { mutableStateOf(0f) }
    val live = Store.look.bg.live

    LaunchedEffect(live) {
        while (live) withFrameMillis { t = (it % 3_600_000L) / 1000f }
    }
    Canvas(
        modifier.height(340.dp).aspectRatio(w / h.toFloat()).clip(RoundedCornerShape(20.dp))
    ) {
        val time = t
        drawIntoCanvas {
            val native = it.nativeCanvas
            native.save()
            native.scale(size.width / w, size.height / h)
            scene.draw(native, w, h, dm.density, time)
            native.restore()
        }
    }
}

private fun setWallpaper(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(ctx, TodoWallpaperService::class.java)
            )
        )
    } catch (e: Exception) {
        try {
            ctx.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        } catch (e2: Exception) {
            Toast.makeText(ctx, "Живые обои не поддерживаются", Toast.LENGTH_LONG).show()
        }
    }
}
