package com.example

import androidx.compose.material3.ExperimentalMaterial3Api

import android.app.ActivityManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AioMobileTheme
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
class GameWindowActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gamePath = intent.getStringExtra("EXTRA_GAME_PATH") ?: ""
        val gameTitle = intent.getStringExtra("EXTRA_GAME_TITLE") ?: "AAA Game Window"

        try {
            val thumbFile = intent.getStringExtra("EXTRA_THUMB_PATH")
            val thumbBitmap = if (!thumbFile.isNullOrEmpty()) {
                try { BitmapFactory.decodeFile(thumbFile) } catch (e: Exception) { null }
            } else null
            setTaskDescription(ActivityManager.TaskDescription(gameTitle, thumbBitmap))
        } catch (e: Exception) {}

        setContent {
            AioMobileTheme {
                var pageTitle by remember { mutableStateOf(gameTitle) }
                var isWebViewLoading by remember { mutableStateOf(true) }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(pageTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text("AIO Standalone Window", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            },
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close Window")
                                }
                            },
                            actions = {
                                IconButton(onClick = {
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(Intent.EXTRA_TEXT, "Playing $pageTitle on AIO Mobile!")
                                        type = "text/plain"
                                    }
                                    startActivity(Intent.createChooser(sendIntent, "Share Game"))
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "Share Game")
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    }
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        if (gamePath.isNotEmpty()) {
                            val targetFile = File(gamePath)
                            val loadUrl = if (targetFile.exists()) {
                                "file://${targetFile.absolutePath}"
                            } else {
                                gamePath
                            }

                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.loadWithOverviewMode = true
                                        settings.useWideViewPort = true
                                        settings.databaseEnabled = true
                                        webViewClient = object : WebViewClient() {
                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                super.onPageFinished(view, url)
                                                isWebViewLoading = false
                                                view?.title?.let { if (it.isNotBlank()) pageTitle = it }
                                            }
                                        }
                                        loadUrl(loadUrl)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No game payload specified.", color = MaterialTheme.colorScheme.onBackground)
                            }
                        }

                        if (isWebViewLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
