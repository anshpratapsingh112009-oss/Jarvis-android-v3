package com.smilespreader05.jarvis

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

object JarvisNeuralVoice {
    private var player: MediaPlayer? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    fun stop() {
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {}
        player = null
    }

    fun speakJarvis(ctx: Context, rawText: String, onDone: (() -> Unit)? = null, onFallback: () -> Unit) {
        val clean = rawText.replace(Regex("[*#`\\[\\]]"), "").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) { onDone?.invoke(); return }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reqId = UUID.randomUUID().toString().replace("-", "")
                val url = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1?TrustedClientToken=6A5AA1D4EAFF4E9FB37E23D68491D6F4"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36 Edg/126.0.0.0")
                    .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
                    .build()

                val audioBuf = ByteArrayOutputStream()
                var finished = false

                val ws = client.newWebSocket(req, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        val cfg = "Content-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" +
                            """{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}"""
                        webSocket.send(cfg)

                        val escaped = clean.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-GB'>" +
                            "<voice name='en-GB-RyanNeural'><prosody pitch='-7Hz' rate='+5%'>$escaped</prosody></voice></speak>"
                        val msg = "X-RequestId:$reqId\r\nContent-Type:application/ssml+xml\r\nPath:ssml\r\n\r\n$ssml"
                        webSocket.send(msg)
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        val arr = bytes.toByteArray()
                        if (arr.size > 2) {
                            val headerLen = ((arr[0].toInt() and 0xFF) shl 8) or (arr[1].toInt() and 0xFF)
                            val dataStart = headerLen + 2
                            if (dataStart < arr.size) {
                                audioBuf.write(arr, dataStart, arr.size - dataStart)
                            }
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (text.contains("Path:turn.end")) {
                            finished = true
                            webSocket.close(1000, "Done")
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        finished = true
                    }
                })

                var waited = 0
                while (!finished && waited < 7000) {
                    Thread.sleep(50)
                    waited += 50
                }
                ws.cancel()

                val mp3Bytes = audioBuf.toByteArray()
                if (mp3Bytes.size > 500) {
                    val tmpFile = File(ctx.cacheDir, "jarvis_reply.mp3")
                    tmpFile.writeBytes(mp3Bytes)
                    CoroutineScope(Dispatchers.Main).launch {
                        try {
                            stop()
                            player = MediaPlayer().apply {
                                setDataSource(tmpFile.absolutePath)
                                prepare()
                                setOnCompletionListener {
                                    stop()
                                    onDone?.invoke()
                                }
                                start()
                            }
                        } catch (_: Exception) {
                            onFallback()
                        }
                    }
                } else {
                    CoroutineScope(Dispatchers.Main).launch { onFallback() }
                }
            } catch (_: Exception) {
                CoroutineScope(Dispatchers.Main).launch { onFallback() }
            }
        }
    }
}
