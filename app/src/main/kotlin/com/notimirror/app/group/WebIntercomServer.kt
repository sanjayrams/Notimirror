package com.notimirror.app.group

import android.util.Log
import com.notimirror.app.model.BeaconType
import com.notimirror.app.model.GroupBeaconPacket
import com.notimirror.app.model.GroupMember
import com.notimirror.app.model.GroupVoicePacket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

@Serializable
data class WebJoinRequest(
    val id: String,
    val riderName: String,
    val intercomBrand: String
)

@Serializable
data class WebBeaconRequest(
    val senderName: String,
    val intercomBrand: String,
    val beaconType: String
)

@Serializable
data class WebVoiceRequest(
    val senderName: String,
    val intercomBrand: String,
    val audioBase64: String,
    val sampleRate: Int = 16000
)

@Serializable
data class WebPollResponse(
    val serverTime: Long,
    val members: List<GroupMember>,
    val beacons: List<GroupBeaconPacket>,
    val voices: List<GroupVoicePacket>
)

class WebIntercomServer(
    private val onBeaconFromWeb: (GroupBeaconPacket) -> Unit,
    private val onVoiceFromWeb: (GroupVoicePacket) -> Unit,
    private val onMembersChanged: () -> Unit,
    private val getAllMembers: () -> List<GroupMember>,
    private val onWebRiderDropped: (GroupMember) -> Unit
) {
    companion object {
        private const val TAG = "WebIntercomServer"
        const val HTTP_PORT = 45456
        private const val WEB_TIMEOUT_MS = 18_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var reaperJob: Job? = null

    private val webClients = ConcurrentHashMap<String, GroupMember>()
    private val recentBeacons = CopyOnWriteArrayList<GroupBeaconPacket>()
    private val recentVoices = CopyOnWriteArrayList<GroupVoicePacket>()

    fun getWebMembers(): List<GroupMember> = webClients.values.toList()

    fun pushBeaconToWeb(beacon: GroupBeaconPacket) {
        recentBeacons.add(beacon)
        while (recentBeacons.size > 25) recentBeacons.removeAt(0)
    }

    fun pushVoiceToWeb(voice: GroupVoicePacket) {
        recentVoices.add(voice)
        while (recentVoices.size > 10) recentVoices.removeAt(0)
    }

    fun start() {
        stop()
        serverJob = scope.launch {
            try {
                val ss = ServerSocket(HTTP_PORT)
                serverSocket = ss
                Log.d(TAG, "Web Intercom Server started on port $HTTP_PORT")
                while (isActive) {
                    val client = ss.accept()
                    launch { handleClient(client) }
                }
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                Log.w(TAG, "Web server stopped: ${e.message}")
            }
        }

        reaperJob = scope.launch {
            while (isActive) {
                delay(5000L)
                val now = System.currentTimeMillis()
                val expired = webClients.entries.filter { now - it.value.lastSeen > WEB_TIMEOUT_MS }
                if (expired.isNotEmpty()) {
                    expired.forEach { entry ->
                        webClients.remove(entry.key)
                        onWebRiderDropped(entry.value)
                    }
                    onMembersChanged()
                }
            }
        }
    }

    fun stop() {
        serverJob?.cancel()
        reaperJob?.cancel()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        webClients.clear()
        recentBeacons.clear()
        recentVoices.clear()
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 5000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val headerBytes = readHeaders(input) ?: return
            val headerText = String(headerBytes, Charsets.UTF_8)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val fullPath = parts[1]
            val path = fullPath.substringBefore("?")
            val query = fullPath.substringAfter("?", "")

            val contentLength = lines
                .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0

            val body = if (contentLength > 0) {
                val buf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val r = input.read(buf, readTotal, contentLength - readTotal)
                    if (r <= 0) break
                    readTotal += r
                }
                String(buf, 0, readTotal, Charsets.UTF_8)
            } else ""

            when {
                method == "GET" && path == "/" -> {
                    sendResponse(output, "200 OK", "text/html; charset=utf-8", buildWebAppHtml())
                }
                method == "GET" && path == "/api/poll" -> {
                    val params = parseQuery(query)
                    val since = params["since"]?.toLongOrNull() ?: 0L
                    val id = params["id"]
                    if (!id.isNullOrBlank()) {
                        webClients[id]?.let { existing ->
                            webClients[id] = existing.copy(lastSeen = System.currentTimeMillis())
                        }
                    }
                    val resp = WebPollResponse(
                        serverTime = System.currentTimeMillis(),
                        members = getAllMembers(),
                        beacons = recentBeacons.filter { it.timestamp > since },
                        voices = recentVoices.filter { it.timestamp > since }
                    )
                    sendResponse(output, "200 OK", "application/json", json.encodeToString(resp))
                }
                method == "POST" && path == "/api/join" -> {
                    val req = json.decodeFromString<WebJoinRequest>(body)
                    val member = GroupMember(
                        id = req.id,
                        riderName = "${req.riderName.ifBlank { "iPhone Rider" }} (Web)",
                        intercomBrand = req.intercomBrand.ifBlank { "iPhone" },
                        lastSeen = System.currentTimeMillis()
                    )
                    webClients[req.id] = member
                    onMembersChanged()
                    sendResponse(output, "200 OK", "application/json", "{\"ok\":true}")
                }
                method == "POST" && path == "/api/beacon" -> {
                    val req = json.decodeFromString<WebBeaconRequest>(body)
                    val type = BeaconType.entries.firstOrNull { it.name == req.beaconType } ?: BeaconType.OK
                    val beacon = GroupBeaconPacket(
                        id = UUID.randomUUID().toString().take(8),
                        senderName = req.senderName.ifBlank { "iPhone Rider" },
                        intercomBrand = req.intercomBrand.ifBlank { "iPhone" },
                        beaconType = type
                    )
                    pushBeaconToWeb(beacon)
                    onBeaconFromWeb(beacon)
                    sendResponse(output, "200 OK", "application/json", "{\"ok\":true}")
                }
                method == "POST" && path == "/api/voice" -> {
                    val req = json.decodeFromString<WebVoiceRequest>(body)
                    val voice = GroupVoicePacket(
                        id = UUID.randomUUID().toString().take(8),
                        senderName = req.senderName.ifBlank { "iPhone Rider" },
                        intercomBrand = req.intercomBrand.ifBlank { "iPhone" },
                        audioBase64 = req.audioBase64,
                        sampleRate = req.sampleRate
                    )
                    pushVoiceToWeb(voice)
                    onVoiceFromWeb(voice)
                    sendResponse(output, "200 OK", "application/json", "{\"ok\":true}")
                }
                else -> {
                    sendResponse(output, "404 Not Found", "text/plain", "Not Found")
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Web request error: ${e.message}")
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun readHeaders(input: BufferedInputStream): ByteArray? {
        val buf = java.io.ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b == -1) return null
            buf.write(b)
            state = when {
                (state == 0 || state == 2) && b == '\r'.code -> state + 1
                state == 1 && b == '\n'.code -> 2
                state == 3 && b == '\n'.code -> return buf.toByteArray()
                else -> 0
            }
            if (buf.size() > 8192) return null
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull {
            val idx = it.indexOf('=')
            if (idx > 0) it.substring(0, idx) to it.substring(idx + 1) else null
        }.toMap()
    }

    private fun sendResponse(output: OutputStream, status: String, contentType: String, body: String) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bodyBytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        output.write(headers.toByteArray(Charsets.UTF_8))
        output.write(bodyBytes)
        output.flush()
    }

    private fun buildWebAppHtml(): String = """
<!doctype html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<meta name="apple-mobile-web-app-capable" content="yes">
<title>NotiMirror Intercom</title>
<style>
  body{margin:0;background:#000;color:#fff;font-family:-apple-system,system-ui,sans-serif;padding:16px}
  .card{background:#101318;border:1px solid #262c36;border-radius:16px;padding:14px;margin-bottom:12px}
  h2{margin:0 0 8px;font-size:16px;color:#00f0ff;letter-spacing:1px}
  input,select{width:100%;box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #262c36;background:#161920;color:#fff;font-size:15px;margin-bottom:10px}
  button{width:100%;padding:14px;border:0;border-radius:12px;font-weight:800;font-size:14px;cursor:pointer}
  .btn-main{background:#00f0ff;color:#000}
  .grid{display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:10px}
  .b-fuel{background:#161920;color:#ffb800;border:2px solid #ffb800}
  .b-stop{background:#161920;color:#ff2a4d;border:2px solid #ff2a4d}
  .b-haz{background:#161920;color:#ff6d00;border:2px solid #ff6d00}
  .b-ok{background:#161920;color:#00e676;border:2px solid #00e676}
  .ptt{background:#00f0ff;color:#000;padding:18px;font-size:16px}
  .ptt.rec{background:#ff2a4d;color:#000}
  .alert{border:2px solid #00e676;padding:12px;border-radius:12px;margin-bottom:12px;background:#0c1812}
  .muted{color:#8e95a5;font-size:12px}
</style>
</head>
<body>
  <div class="card">
    <h2>NOTIMIRROR INTERCOM (WEB)</h2>
    <div id="joinBox">
      <input id="rName" placeholder="Your Rider Name (e.g. Alex)">
      <select id="rBrand">
        <option value="Cardo">Cardo</option>
        <option value="Sena">Sena</option>
        <option value="Edyell C6">Edyell C6</option>
        <option value="AirPods / iPhone">AirPods / iPhone</option>
      </select>
      <button class="btn-main" onclick="joinGroup()">JOIN PACK & ENABLE AUDIO</button>
    </div>
    <div id="statusLine" class="muted" style="display:none">Connected to pack</div>
  </div>

  <div id="alertBox" class="alert" style="display:none"></div>

  <div id="controls" style="display:none">
    <div class="card">
      <h2>1-TAP GROUP BEACONS</h2>
      <div class="grid">
        <button class="b-fuel" onclick="sendBeacon('FUEL')">FUEL</button>
        <button class="b-stop" onclick="sendBeacon('STOP')">STOP</button>
        <button class="b-haz" onclick="sendBeacon('HAZARD')">HAZARD</button>
        <button class="b-ok" onclick="sendBeacon('OK')">ALL OK</button>
      </div>
      <button id="pttBtn" class="ptt" onclick="togglePtt()">TAP TO TALK</button>
    </div>
    <div class="card">
      <h2>RIDERS IN PACK</h2>
      <div id="roster" class="muted">Loading...</div>
    </div>
  </div>

<script>
const myId = 'w_' + Math.random().toString(36).slice(2, 10);
let myName = '', myBrand = 'iPhone', lastTs = Date.now(), audioCtx = null;
let recording = false, mediaStream = null, processor = null, pcmChunks = [];

function initAudio() {
  if (!audioCtx) {
    const Ctx = window.AudioContext || window.webkitAudioContext;
    audioCtx = new Ctx();
  }
  if (audioCtx.state === 'suspended') audioCtx.resume();
}

async function joinGroup() {
  initAudio();
  myName = document.getElementById('rName').value.trim() || 'iPhone Rider';
  myBrand = document.getElementById('rBrand').value;
  await fetch('/api/join', {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({id: myId, riderName: myName, intercomBrand: myBrand})
  });
  document.getElementById('joinBox').style.display = 'none';
  document.getElementById('statusLine').style.display = 'block';
  document.getElementById('controls').style.display = 'block';
  speakText('Connected to NotiMirror pack');
  setInterval(pollServer, 1100);
}

async function pollServer() {
  try {
    const res = await fetch('/api/poll?since=' + lastTs + '&id=' + myId);
    const data = await res.json();
    lastTs = data.serverTime;
    document.getElementById('roster').innerHTML = data.members.map(m => '• ' + m.riderName + ' [' + m.intercomBrand + ']').join('<br>');
    for (const b of data.beacons) {
      if (b.senderName === myName) continue;
      const box = document.getElementById('alertBox');
      box.style.display = 'block';
      box.innerHTML = '<b>' + b.senderName + '</b>: ' + b.message;
      speakText(b.senderName + ' ' + b.message);
    }
    for (const v of data.voices) {
      if (v.senderName === myName) continue;
      playPcm(v.audioBase64, v.sampleRate || 16000);
    }
  } catch (e) {}
}

function speakText(txt) {
  try {
    const u = new SpeechSynthesisUtterance(txt);
    window.speechSynthesis.speak(u);
  } catch (e) {}
}

async function sendBeacon(type) {
  await fetch('/api/beacon', {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({senderName: myName, intercomBrand: myBrand, beaconType: type})
  });
}

function playPcm(b64, rate) {
  if (!audioCtx) return;
  const bin = atob(b64);
  const samples = Math.floor(bin.length / 2);
  const buf = audioCtx.createBuffer(1, samples, rate);
  const ch = buf.getChannelData(0);
  for (let i = 0; i < samples; i++) {
    let s = (bin.charCodeAt(i*2) & 0xff) | (bin.charCodeAt(i*2+1) << 8);
    if (s >= 32768) s -= 65536;
    ch[i] = s / 32768.0;
  }
  const src = audioCtx.createBufferSource();
  src.buffer = buf;
  src.connect(audioCtx.destination);
  src.start();
}

async function togglePtt() {
  initAudio();
  const btn = document.getElementById('pttBtn');
  if (!recording) {
    mediaStream = await navigator.mediaDevices.getUserMedia({audio: true});
    const src = audioCtx.createMediaStreamSource(mediaStream);
    processor = audioCtx.createScriptProcessor(4096, 1, 1);
    pcmChunks = [];
    processor.onaudioprocess = e => pcmChunks.push(new Float32Array(e.inputBuffer.getChannelData(0)));
    src.connect(processor);
    processor.connect(audioCtx.destination);
    recording = true;
    btn.classList.add('rec');
    btn.textContent = 'RECORDING... TAP TO SEND';
  } else {
    recording = false;
    btn.classList.remove('rec');
    btn.textContent = 'TAP TO TALK';
    processor.disconnect();
    mediaStream.getTracks().forEach(t => t.stop());
    const b64 = downsampleTo16kBase64(pcmChunks, audioCtx.sampleRate);
    if (b64) {
      await fetch('/api/voice', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({senderName: myName, intercomBrand: myBrand, audioBase64: b64, sampleRate: 16000})
      });
    }
  }
}

function downsampleTo16kBase64(chunks, inRate) {
  let len = chunks.reduce((a, c) => a + c.length, 0);
  const merged = new Float32Array(len);
  let off = 0;
  for (const c of chunks) { merged.set(c, off); off += c.length; }
  const ratio = inRate / 16000;
  const outLen = Math.floor(len / ratio);
  if (outLen < 800) return null;
  const bytes = new Uint8Array(outLen * 2);
  for (let i = 0; i < outLen; i++) {
    const s = Math.max(-1, Math.min(1, merged[Math.floor(i * ratio)]));
    const val = s < 0 ? s * 32768 : s * 32767;
    bytes[i*2] = val & 0xff;
    bytes[i*2+1] = (val >> 8) & 0xff;
  }
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}
</script>
</body>
</html>
""".trimIndent()
}
