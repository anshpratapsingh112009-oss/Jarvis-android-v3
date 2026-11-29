package com.smilespreader05.jarvis

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

class SandboxActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lang = intent.getStringExtra("LANG") ?: "html"
        val code = intent.getStringExtra("CODE") ?: "<h1>STARK SANDBOX READY</h1>"
        setContent {
            var previewMode by remember { mutableStateOf(lang.lowercase() in listOf("html", "css", "js", "javascript")) }
            Column(Modifier.fillMaxSize().background(Color(0xFF060B14)).padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("SANDBOX [${lang.uppercase()}]", color = Color(0xFF00E5FF), maxLines = 1)
                    Row {
                        TextButton(onClick = { previewMode = !previewMode }) {
                            Text(if (previewMode) "VIEW CODE" else "RUN WEB", color = Color(0xFFFFD600))
                        }
                        TextButton(onClick = {
                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("CODE", code))
                            Toast.makeText(this@SandboxActivity, "Copied!", Toast.LENGTH_SHORT).show()
                        }) { Text("COPY", color = Color(0xFF00E676), maxLines = 1) }
                        TextButton(onClick = { finish() }) { Text("EXIT", color = Color(0xFFFF1744), maxLines = 1) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (previewMode) {
                    val htmlDoc = if (code.contains("<html", true)) code else """
                        <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                        <style>body{background:#09111E;color:#E0F7FA;font-family:sans-serif;padding:16px;}</style>
                        </head><body>$code</body></html>
                    """.trimIndent()
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true; settings.useWideViewPort = true; settings.loadWithOverviewMode = true
                                loadDataWithBaseURL(null, htmlDoc, "text/html", "UTF-8", null)
                            }
                        }
                    )
                } else {
                    Text(
                        text = code,
                        color = Color(0xFFB2EBF2),
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    )
                }
            }
        }
    }
}
