package com.smilespreader05.jarvis

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var vault: VaultManager
    private lateinit var db: JarvisDb
    private lateinit var hw: HardwareController
    private lateinit var reflex: ReflexBrain
    private lateinit var neural: NeuralBrain
    private lateinit var voice: VoiceDuplexEngine
    private lateinit var gestures: GestureEngine

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = VaultManager(this)
        db = JarvisDb(this)
        hw = HardwareController(this)
        reflex = ReflexBrain(this, hw, db)
        neural = NeuralBrain(this, vault, db, hw)

        permLauncher.launch(arrayOf(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_SMS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.POST_NOTIFICATIONS
        ))

        voice = VoiceDuplexEngine(this, vault) { cmd -> processCommand(cmd) }
        gestures = GestureEngine(
            this,
            onDoubleWave = {
                JarvisAccessibilityService.instance?.scroll(true)
                HudBus.log("Air-Gesture: Proximity Double-Wave Scroll")
            },
            onCameraWave = {
                HudBus.log("Camera Air-Gesture Detected!")
                voice.startListening(false)
            }
        )
        gestures.startProximity()

        HudBus.onVoiceCommand = { raw ->
            when {
                raw == "__MIC__" -> voice.startListening(false)
                raw.startsWith("__SPEAK__") -> voice.speak(raw.removePrefix("__SPEAK__"))
                else -> processCommand(raw)
            }
        }
        HudBus.onShutdownAll = { performFullShutdown() }

        setContent { StarkMainScreen() }
    }

    private fun processCommand(query: String) {
        HudBus.log("YOU: $query")
        val instant = reflex.tryHandle(query)
        if (instant != null) {
            HudBus.state.value = HudAlertState.ONLINE_CYAN
            HudBus.log("JARVIS [0ms]: $instant")
            voice.speak(instant)
            return
        }
        HudBus.state.value = HudAlertState.THINKING_YELLOW
        lifecycleScope.launch {
            val (reply, codePair) = neural.think(query)
            if (HudBus.state.value != HudAlertState.AEGIS_RED) {
                HudBus.state.value = HudAlertState.ONLINE_CYAN
            }
            HudBus.log("JARVIS: $reply")
            voice.speak(reply)
            if (codePair != null) {
                startActivity(Intent(this@MainActivity, SandboxActivity::class.java).apply {
                    putExtra("LANG", codePair.first)
                    putExtra("CODE", codePair.second)
                })
            }
        }
    }

    private fun performFullShutdown() {
        vault.liveDuplexEnabled = false
        vault.wakeWordEnabled = false
        vault.cameraGestureEnabled = false
        gestures.stopProximity()
        gestures.stopCameraGesture()
        voice.shutdown()
        stopService(Intent(this, JarvisHudService::class.java))
        finishAffinity()
    }

    @Composable
    fun StarkMainScreen() {
        val logs by HudBus.logs.collectAsState()
        val hudState by HudBus.state.collectAsState()
        var input by remember { mutableStateOf("") }
        var groq by remember { mutableStateOf(vault.groqKey) }
        var gemini by remember { mutableStateOf(vault.geminiKey) }
        var ghToken by remember { mutableStateOf(vault.githubToken) }
        var showVault by remember { mutableStateOf(vault.groqKey.isBlank() && vault.geminiKey.isBlank()) }
        var duplexOn by remember { mutableStateOf(vault.liveDuplexEnabled) }
        var wakeOn by remember { mutableStateOf(vault.wakeWordEnabled) }
        var camOn by remember { mutableStateOf(vault.cameraGestureEnabled) }
        var muted by remember { mutableStateOf(voice.isMuted) }

        val accent = when (hudState) {
            HudAlertState.ONLINE_CYAN -> Color(0xFF00E5FF)
            HudAlertState.THINKING_YELLOW -> Color(0xFFFFD600)
            HudAlertState.AEGIS_RED -> Color(0xFFFF1744)
        }

        Column(Modifier.fillMaxSize().background(Color(0xFF050A12)).padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("STARK OMNI-CORE V6.0", color = accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Button(
                    onClick = { performFullShutdown() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD50000)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("SHUTDOWN", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }

            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { showVault = !showVault }, modifier = Modifier.weight(1f)) {
                    Text("VAULT", color = Color(0xFF00E5FF), fontSize = 11.sp)
                }
                OutlinedButton(onClick = {
                    if (!Settings.canDrawOverlays(this@MainActivity)) {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    } else startForegroundService(Intent(this@MainActivity, JarvisHudService::class.java))
                }, modifier = Modifier.weight(1f)) { Text("HUD", color = Color(0xFF00E676), fontSize = 11.sp) }
                OutlinedButton(onClick = {
                    lifecycleScope.launch { HudBus.log(OtaSkillEngine.syncFromCloud(db, vault)) }
                }, modifier = Modifier.weight(1f)) { Text("OTA SYNC", color = Color(0xFFFFD600), fontSize = 11.sp) }
            }

            if (showVault) {
                Column(Modifier.fillMaxWidth().border(1.dp, accent, RoundedCornerShape(8.dp)).padding(8.dp)) {
                    OutlinedTextField(value = groq, onValueChange = { groq = it }, label = { Text("Groq API Key") },
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = gemini, onValueChange = { gemini = it }, label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ghToken, onValueChange = { ghToken = it }, label = { Text("GitHub Token (Private OTA)") },
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        vault.groqKey = groq; vault.geminiKey = gemini; vault.githubToken = ghToken; showVault = false
                        HudBus.log("Vault keys encrypted & saved.")
                    }, modifier = Modifier.fillMaxWidth()) { Text("SAVE ENCRYPTED KEYS") }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = duplexOn, onClick = {
                    duplexOn = !duplexOn; vault.liveDuplexEnabled = duplexOn
                    if (duplexOn) voice.startListening(false)
                }, label = { Text("Live Call", fontSize = 10.sp) })
                FilterChip(selected = wakeOn, onClick = {
                    wakeOn = !wakeOn; vault.wakeWordEnabled = wakeOn
                    if (wakeOn) voice.startListening(true)
                }, label = { Text("Wake", fontSize = 10.sp) })
                FilterChip(selected = camOn, onClick = {
                    camOn = !camOn; vault.cameraGestureEnabled = camOn
                    if (camOn) gestures.startFrontCameraGesture(this@MainActivity) else gestures.stopCameraGesture()
                }, label = { Text("CamWave", fontSize = 10.sp) })
                FilterChip(selected = muted, onClick = {
                    muted = !muted; voice.isMuted = muted
                }, label = { Text(if (muted) "Muted" else "Voice", fontSize = 10.sp) })
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                    Text("Accessibility", color = Color(0xFF80DEEA), fontSize = 11.sp)
                }
                TextButton(onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                    Text("Aegis Notif", color = Color(0xFFFF8A80), fontSize = 11.sp)
                }
                TextButton(onClick = {
                    startActivity(Intent(this@MainActivity, SandboxActivity::class.java))
                }) { Text("Sandbox", color = Color(0xFFB9F6CA), fontSize = 11.sp) }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().border(1.dp, Color(0xFF132A46), RoundedCornerShape(8.dp)).padding(8.dp)
            ) {
                items(logs.reversed()) { line ->
                    Text(line, color = Color(0xFFE0F7FA), fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp))
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    placeholder = { Text("Ask JARVIS / FRIDAY / EDITH...") },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Button(onClick = {
                    val q = input.trim()
                    if (q.isNotEmpty()) { input = ""; processCommand(q) }
                }) { Text("RUN") }
                Spacer(Modifier.width(4.dp))
                Button(onClick = { voice.startListening(false) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853))) { Text("MIC") }
            }
        }
    }

    override fun onDestroy() {
        gestures.stopProximity()
        gestures.stopCameraGesture()
        voice.shutdown()
        super.onDestroy()
    }
}
