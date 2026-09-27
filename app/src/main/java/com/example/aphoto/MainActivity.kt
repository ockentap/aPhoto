package com.example.aphoto

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * aPhoto shows exactly one photo.
 *
 * Three states, in this order of precedence:
 *   locked  — a photo is stored and the finger has not been given yet
 *   empty   — nothing chosen yet; the only action selects one
 *   viewing — the photo, full screen, with two small controls that fade away
 *
 * The gallery is only ever reachable through the biometric prompt, and what comes back is copied
 * into the app's private storage: the app never holds a handle to the album.
 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // A crash on a phone far from a laptop has to be readable by the person holding the phone.
        CrashLog.pending(this)?.let { stored ->
            showCrashScreen(stored)
            return
        }

        try {
            setContent {
                APhotoTheme { Root() }
            }
        } catch (t: Throwable) {
            CrashLog.record(this, t)
            showCrashScreen(CrashLog.pending(this) ?: t.toString())
        }
    }

    @Composable
    private fun Root() {
        val activity = this
        val scope = rememberCoroutineScope()
        val lifecycleOwner = LocalLifecycleOwner.current

        var photo by remember { mutableStateOf(PhotoStore.file(activity)) }
        var unlocked by remember { mutableStateOf(!Gate.startLocked(photo != null)) }
        // Seeded from the live state: the first composition usually happens *after* ON_RESUME has
        // already fired, so waiting for the event would mean no prompt on a cold start.
        var atResume by remember {
            mutableStateOf(lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED)
        }
        // True while one of our own screens (biometric prompt, system photo picker) is in front of
        // the app, so that stepping aside for it does not re-lock what the user just unlocked.
        var flowInFlight by remember { mutableStateOf(false) }
        var importing by remember { mutableStateOf(false) }
        var askRemove by remember { mutableStateOf(false) }
        val canAuth = remember { Auth.available(activity) }

        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            flowInFlight = false
            if (uri != null) {
                importing = true
                scope.launch {
                    val copy = withContext(Dispatchers.IO) {
                        runCatching { PhotoStore.import(activity, uri) }.getOrNull()
                    }
                    importing = false
                    if (copy == null) {
                        Toast.makeText(activity, "That photo could not be read", Toast.LENGTH_LONG).show()
                    } else {
                        photo = copy
                    }
                }
            }
        }

        fun pickNew() {
            flowInFlight = true
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        fun runAuth(subtitle: String, after: () -> Unit) {
            flowInFlight = true
            Auth.prompt(
                activity,
                subtitle,
                onOk = {
                    flowInFlight = false
                    after()
                },
                onFail = { flowInFlight = false } // cancelled or not recognised: stays locked, quietly
            )
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> atResume = true
                    Lifecycle.Event.ON_STOP -> {
                        atResume = false
                        if (Gate.lockOnStop(photo != null, flowInFlight)) unlocked = false
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        // Ask for the finger as soon as the lock is up and the app is actually in front. Keyed on
        // the state, so cancelling does not loop the prompt back.
        LaunchedEffect(unlocked, atResume) {
            if (!unlocked && atResume && photo != null && canAuth) {
                runAuth(Auth.SUBTITLE_OPEN) { unlocked = true }
            }
        }

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val stored = photo
            when {
                Gate.showLockScreen(stored != null, unlocked) -> LockScreen(
                    canAuth = canAuth,
                    onUnlock = { runAuth(Auth.SUBTITLE_OPEN) { unlocked = true } },
                    onSetup = { runCatching { activity.startActivity(Auth.setupIntent(activity)) } }
                )

                stored == null -> EmptyScreen(
                    importing = importing,
                    onPick = {
                        if (canAuth) runAuth(Auth.SUBTITLE_PICK) { pickNew() }
                        else runCatching { activity.startActivity(Auth.setupIntent(activity)) }
                    }
                )

                else -> PhotoScreen(
                    file = stored,
                    onNew = { runAuth(Auth.SUBTITLE_PICK) { pickNew() } },
                    onRemove = { askRemove = true }
                )
            }
        }

        if (askRemove) {
            AlertDialog(
                onDismissRequest = { askRemove = false },
                title = { Text("Remove this photo?") },
                text = { Text("aPhoto forgets it — the original stays in your gallery.") },
                confirmButton = {
                    TextButton(onClick = {
                        askRemove = false
                        scope.launch {
                            withContext(Dispatchers.IO) { PhotoStore.clear(activity) }
                            photo = null
                        }
                    }) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = { askRemove = false }) { Text("Keep") }
                }
            )
        }
    }

    // ---------------------------------------------------------------- screens

    @Composable
    private fun Mark(size: androidx.compose.ui.unit.Dp, alpha: Float) {
        Image(
            painter = painterResource(R.drawable.ic_mark),
            contentDescription = null,
            modifier = Modifier.size(size).alpha(alpha)
        )
    }

    @Composable
    private fun LockScreen(canAuth: Boolean, onUnlock: () -> Unit, onSetup: () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Mark(112.dp, 0.95f)
            Spacer(Modifier.height(28.dp))
            Text("Locked", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text(
                if (canAuth) "One photo. Yours."
                else "aPhoto needs a fingerprint or a screen lock before it will open.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(32.dp))
            if (canAuth) {
                Button(onClick = onUnlock, shape = RoundedCornerShape(50)) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Unlock")
                }
            } else {
                Button(onClick = onSetup, shape = RoundedCornerShape(50)) {
                    Text("Open security settings")
                }
            }
        }
    }

    @Composable
    private fun EmptyScreen(importing: Boolean, onPick: () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Mark(112.dp, 0.55f)
            Spacer(Modifier.height(28.dp))
            Text("No photo selected", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text(
                "Your fingerprint, then one photo from the gallery — it is the only one aPhoto will show.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(32.dp))
            Button(onClick = onPick, enabled = !importing, shape = RoundedCornerShape(50)) {
                if (importing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(if (importing) "Opening" else "Choose photo")
            }
        }
    }

    @Composable
    private fun PhotoScreen(file: File, onNew: () -> Unit, onRemove: () -> Unit) {
        // The photo gets the whole screen; the two controls fade out on their own and come back on a
        // tap, so nothing sits on top of the picture while someone is looking at it.
        var chrome by remember { mutableStateOf(true) }
        LaunchedEffect(chrome) {
            if (chrome) {
                delay(4000)
                chrome = false
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            ZoomablePhoto(model = file, onTap = { chrome = !chrome })

            AnimatedVisibility(
                visible = chrome,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 36.dp)
                    ) {
                        Button(onClick = onNew, shape = RoundedCornerShape(50)) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("New photo")
                        }
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Remove photo",
                            tint = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- crash report

    @SuppressLint("SetTextI18n")
    private fun showCrashScreen(report: String) {
        val pad = (resources.displayMetrics.density * 16).toInt()
        val body = TextView(this).apply {
            text = report
            setTextIsSelectable(true)
            textSize = 11f
            setPadding(pad, pad, pad, pad)
        }
        val scroller = ScrollView(this).apply {
            setBackgroundColor(0xFF07090C.toInt())
            addView(body)
        }
        val copy = Button(this).apply {
            text = "Copy log"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("aPhoto crash", report))
                Toast.makeText(this@MainActivity, "Copied - paste it into Telegram", Toast.LENGTH_LONG).show()
            }
        }
        val clear = Button(this).apply {
            text = "Dismiss"
            setOnClickListener {
                CrashLog.clear(this@MainActivity)
                recreate()
            }
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, 0, pad, pad)
            addView(copy)
            addView(clear)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF07090C.toInt())
            addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(buttons)
        }
        setContentView(root)
    }
}
