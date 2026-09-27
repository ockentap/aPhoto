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
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * aPhoto shows the photos you chose, and only those.
 *
 * Two states: nothing chosen yet (one action picks a set), or the set, full screen, swipeable.
 *
 * The fingerprint guards exactly one thing - reaching the gallery to pick. Whatever is already in
 * the app is meant to be looked at, so the app never opens locked and never re-locks; the picked
 * images are copied into private storage, so the app never holds a handle to the album either.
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

        var photos by remember { mutableStateOf(PhotoStore.files(activity)) }
        var importing by remember { mutableStateOf(false) }
        var askRemove by remember { mutableStateOf(false) }
        val canAuth = remember { Auth.available(activity) }

        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(MAX_PICKED)
        ) { uris ->
            if (uris.isNotEmpty()) {
                importing = true
                scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        runCatching { PhotoStore.import(activity, uris) }
                    }
                    importing = false
                    val picked = outcome.getOrNull()
                    if (picked.isNullOrEmpty()) {
                        // Nothing was stored, so say so - and name the cause, because these phones are
                        // nowhere near a laptop and a screenshot of the toast has to be enough.
                        val why = outcome?.exceptionOrNull()?.javaClass?.simpleName ?: "unknown"
                        Toast.makeText(activity, "Those photos could not be read (" + why + ")", Toast.LENGTH_LONG).show()
                    } else {
                        photos = picked
                    }
                }
            }
        }

        // The one gated action: the finger first, then the gallery.
        fun choosePhotos() {
            when (Gate.pickRoute(canAuth)) {
                PickRoute.AUTHENTICATE -> Auth.prompt(
                    activity,
                    Auth.SUBTITLE_PICK,
                    onOk = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onFail = { /* cancelled or not recognised: nothing opens, quietly */ }
                )

                PickRoute.SETTINGS -> runCatching { activity.startActivity(Auth.setupIntent(activity)) }
            }
        }

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (Gate.screen(photos.isNotEmpty())) {
                Screen.EMPTY -> EmptyScreen(
                    importing = importing,
                    canAuth = canAuth,
                    onPick = { choosePhotos() }
                )

                Screen.PHOTOS -> PhotoScreen(
                    photos = photos,
                    onNew = { choosePhotos() },
                    onRemove = { askRemove = true }
                )
            }
        }

        if (askRemove) {
            val many = photos.size > 1
            AlertDialog(
                onDismissRequest = { askRemove = false },
                title = { Text(if (many) "Remove these photos?" else "Remove this photo?") },
                text = {
                    Text(
                        if (many) "aPhoto forgets them - the originals stay in your gallery."
                        else "aPhoto forgets it - the original stays in your gallery."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        askRemove = false
                        scope.launch {
                            withContext(Dispatchers.IO) { PhotoStore.clear(activity) }
                            photos = emptyList()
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
    private fun Mark(size: Dp, alpha: Float) {
        Image(
            painter = painterResource(R.drawable.ic_mark),
            contentDescription = null,
            modifier = Modifier.size(size).alpha(alpha)
        )
    }

    @Composable
    private fun EmptyScreen(importing: Boolean, canAuth: Boolean, onPick: () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Mark(112.dp, 0.55f)
            Spacer(Modifier.height(28.dp))
            Text("No photos selected", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text(
                if (canAuth) "Your fingerprint, then the photos you want to show - they are the only ones aPhoto will show."
                else "aPhoto needs a fingerprint or a screen lock before it can open your gallery.",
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
                Text(
                    when {
                        importing -> "Opening"
                        canAuth -> "Choose photos"
                        else -> "Set up a fingerprint"
                    }
                )
            }
        }
    }

    // The pager is still marked experimental in Compose foundation 1.6; the API is what ships in
    // stable foundation 1.7, so this is an annotation, not a risk.
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun PhotoScreen(photos: List<File>, onNew: () -> Unit, onRemove: () -> Unit) {
        // The photos get the whole screen; the controls fade out on their own and come back on a tap,
        // so nothing sits on top of a picture while someone is looking at it. Swiping between the
        // photos keeps working either way - that is the whole point of the app.
        var chrome by remember { mutableStateOf(true) }
        // Only one gesture can own a drag: while a photo is enlarged the pan moves the photo, and the
        // pager gets the drag back as soon as it is zoomed out again.
        var zoomed by remember { mutableStateOf(false) }
        val pager = rememberPagerState(pageCount = { photos.size })

        LaunchedEffect(chrome) {
            if (chrome) {
                delay(4000)
                chrome = false
            }
        }
        LaunchedEffect(pager.currentPage) { zoomed = false }

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pager,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                ZoomablePhoto(
                    model = photos[page],
                    onTap = { chrome = !chrome },
                    onZoomChange = { if (page == pager.currentPage) zoomed = it }
                )
            }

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
                            .padding(bottom = 36.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = onNew, shape = RoundedCornerShape(50)) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(if (photos.size > 1) "Change photos" else "New photo")
                        }
                    }

                    if (photos.size > 1) {
                        Text(
                            text = (pager.currentPage + 1).toString() + " / " + photos.size,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 24.dp, bottom = 44.dp)
                        )
                    }

                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Remove photos",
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

    private companion object {
        /** The picker itself refuses to go above its own limit; this is ours for the app storage. */
        const val MAX_PICKED = 20
    }
}
