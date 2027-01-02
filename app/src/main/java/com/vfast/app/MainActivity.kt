package com.vfast.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppState.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            NekoTheme { NekoApp() }
        }
    }
}

@Composable
private fun NekoApp() {
    val c = LocalNekoColors.current
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view by AppState.view.collectAsState()
    val s by AppState.state.collectAsState()
    val dlg by AppState.dialog.collectAsState()
    val pic by AppState.picture.collectAsState()
    val veilPreview by AppState.veilPreview.collectAsState()
    val toast by AppState.toast.collectAsState()
    val consent by AppState.consent.collectAsState()

    val background = remember(pic) {
        pic?.let { raw -> runCatching { BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap() }.getOrNull() }
    }

    // Coming to the front syncs an old account and auto-connects when asked, like Neko's focus event.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    AppState.visible = true
                    AppState.scope.launch { AppState.onForeground() }
                }
                Lifecycle.Event.ON_PAUSE -> AppState.visible = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        AppState.consentResult(result.resultCode == android.app.Activity.RESULT_OK)
    }
    LaunchedEffect(consent) {
        val intent = consent
        if (intent != null) {
            try {
                consentLauncher.launch(intent)
            } catch (_: Throwable) {
                AppState.consentResult(false)
            }
        }
    }

    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    // The update offer opens by itself once per version, as soon as no other dialog is in the way.
    var offered by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(s.update?.version, dlg) {
        val up = s.update
        if (up != null && up.version != offered && dlg == null) {
            offered = up.version
            AppState.openDialog(Dlg.Update(up))
        }
    }

    // The guide comes up 900 ms after the home screen is in front, Neko's tour.js timing.
    LaunchedEffect(view, dlg) {
        if (view != "home" || dlg != null || !AppState.guideDue.value) return@LaunchedEffect
        delay(900)
        if (AppState.view.value == "home" && AppState.dialog.value == null && AppState.guideDue.value) {
            val due = Guide.due()
            if (due != null) {
                AppState.guideDue.value = false
                Guide.open(due.first, due.second)
            }
        }
    }

    BackHandler(enabled = view != "home") { AppState.go("home") }

    Box(Modifier.fillMaxSize().background(c.page)) {
        if (background != null) {
            Image(
                bitmap = background,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val veil = (veilPreview ?: s.settings.veil).coerceIn(0, 90)
            Box(Modifier.fillMaxSize().background(c.page.copy(alpha = veil / 100f)))
        }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            TopBar(view)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (view) {
                    "settings" -> NekoSettings()
                    "log" -> NekoLogScreen()
                    else -> NekoHome()
                }
            }
        }
        ToastHost(toast)
    }
    NekoDialogHost()
}

@Composable
private fun TopBar(view: String) {
    val c = LocalNekoColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.card)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.neko_logo), contentDescription = null, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            "NEKO V2RAY",
            color = c.accent,
            fontFamily = NekoFont,
            fontSize = 28.sp,
            lineHeight = 32.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        NekoChip("Máy chủ", view == "home") { AppState.go("home") }
        Spacer(Modifier.width(8.dp))
        NekoChip("Cài đặt", view == "settings") { AppState.go("settings") }
        Spacer(Modifier.width(8.dp))
        NekoChip("?", false) { Guide.startMain() }
    }
    Box(Modifier.fillMaxWidth().height(3.dp).background(c.ink))
}

@Composable
private fun ToastHost(current: Toast) {
    var shown by remember { mutableStateOf(Toast()) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(current.id) {
        if (current.id > 0 && current.text.isNotEmpty()) {
            shown = current
            visible = true
            delay(4_000)
            visible = false
        }
    }
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 24.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(280)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
        ) {
            val c = LocalNekoColors.current
            Text(
                shown.text,
                color = Color(0xFFFFF7E3),
                fontFamily = NekoFont,
                fontSize = 20.sp,
                lineHeight = 23.sp,
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .background(c.ink)
                    .border(3.dp, c.gold)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}
