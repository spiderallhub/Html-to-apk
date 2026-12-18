export const STARTER_HTML = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <title>Focus Timer</title>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: #0b0f17;
      color: #f1f5f9;
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      padding: 24px;
    }
    .card {
      width: 100%;
      max-width: 360px;
      background: #131b2b;
      border: 1px solid #1e293b;
      border-radius: 16px;
      padding: 28px 24px;
      text-align: center;
    }
    h1 { font-size: 18px; font-weight: 600; color: #cbd5e1; margin-bottom: 6px; }
    p { font-size: 13px; color: #64748b; margin-bottom: 24px; }
    .timer {
      font-variant-numeric: tabular-nums;
      font-size: 54px;
      font-weight: 700;
      letter-spacing: -0.02em;
      color: #10b981;
      margin-bottom: 24px;
    }
    .actions { display: flex; gap: 10px; }
    button {
      flex: 1;
      padding: 13px 16px;
      border-radius: 10px;
      font-size: 14px;
      font-weight: 600;
      cursor: pointer;
      border: none;
    }
    .primary { background: #10b981; color: #052e16; }
    .secondary { background: #1e293b; color: #e2e8f0; }
  </style>
</head>
<body>
  <div class="card">
    <h1>Focus Sprint</h1>
    <p>Offline-ready Android WebView App</p>
    <div class="timer" id="display">25:00</div>
    <div class="actions">
      <button class="primary" id="toggleBtn">Start</button>
      <button class="secondary" id="resetBtn">Reset</button>
    </div>
  </div>
  <script>
    let seconds = 25 * 60;
    let timer = null;
    const display = document.getElementById('display');
    const toggleBtn = document.getElementById('toggleBtn');
    const resetBtn = document.getElementById('resetBtn');

    function render() {
      const m = String(Math.floor(seconds / 60)).padStart(2, '0');
      const s = String(seconds % 60).padStart(2, '0');
      display.textContent = m + ':' + s;
    }

    toggleBtn.addEventListener('click', () => {
      if (timer) {
        clearInterval(timer);
        timer = null;
        toggleBtn.textContent = 'Start';
      } else {
        toggleBtn.textContent = 'Pause';
        timer = setInterval(() => {
          if (seconds > 0) { seconds--; render(); }
          else { clearInterval(timer); timer = null; toggleBtn.textContent = 'Done'; }
        }, 1000);
      }
    });

    resetBtn.addEventListener('click', () => {
      clearInterval(timer);
      timer = null;
      seconds = 25 * 60;
      toggleBtn.textContent = 'Start';
      render();
    });
  </script>
</body>
</html>`;

export const STARTER_KOTLIN = `package com.example.cloudapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CounterScreen()
                }
            }
        }
    }
}

@Composable
fun CounterScreen() {
    var count by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Jetpack Compose App",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "$count",
            fontSize = 64.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { count = 0 }) {
                Text("Reset")
            }
            Button(onClick = { count++ }) {
                Text("Increment")
            }
        }
    }
}
`;

export const FILE_STUDIO_HTML = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Universal File Studio</title>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: linear-gradient(160deg, #070b14, #0f172a);
      color: #f8fafc;
      min-height: 100vh;
      padding: 20px;
    }
    .glass {
      max-width: 420px;
      margin: 24px auto;
      background: rgba(255, 255, 255, 0.07);
      border: 1px solid rgba(255, 255, 255, 0.16);
      border-radius: 20px;
      padding: 20px;
    }
    h1 { font-size: 18px; font-weight: 700; margin-bottom: 6px; }
    p { font-size: 13px; color: #94a3b8; margin-bottom: 16px; line-height: 1.5; }
    .btn {
      display: block;
      width: 100%;
      padding: 13px;
      border-radius: 12px;
      border: none;
      font-size: 14px;
      font-weight: 600;
      cursor: pointer;
      text-align: center;
      margin-bottom: 10px;
    }
    .btn-primary { background: #10b981; color: #052e16; }
    .btn-secondary { background: rgba(255,255,255,0.1); color: #f1f5f9; }
    input[type="file"] { display: none; }
    .list { margin-top: 14px; display: grid; gap: 8px; }
    .item {
      background: rgba(0,0,0,0.3);
      border: 1px solid rgba(255,255,255,0.08);
      border-radius: 12px;
      padding: 10px 12px;
      font-size: 12px;
    }
    .item strong { display: block; color: #fff; margin-bottom: 2px; word-break: break-all; }
    .item span { color: #94a3b8; }
    img.thumb { width: 100%; max-height: 180px; object-fit: cover; border-radius: 10px; margin-top: 8px; }
  </style>
</head>
<body>
  <div class="glass">
    <h1>All-File Upload & Export</h1>
    <p>Upload any file type (Images, PDFs, Audio, Video, ZIP, Docs) or export files directly to Android Downloads.</p>

    <label class="btn btn-primary" for="anyFile">Select Any Files (Multi-Upload)</label>
    <input id="anyFile" type="file" multiple accept="*/*" />

    <button class="btn btn-secondary" id="exportBtn">Save Sample Report (.txt)</button>
    <div class="list" id="fileList"></div>
  </div>
  <script>
    const picker = document.getElementById('anyFile');
    const list = document.getElementById('fileList');
    picker.addEventListener('change', () => {
      list.innerHTML = '';
      for (const file of picker.files) {
        const card = document.createElement('div');
        card.className = 'item';
        const kb = (file.size / 1024).toFixed(1);
        card.innerHTML = '<strong>' + file.name + '</strong><span>' + (file.type || 'application/octet-stream') + ' · ' + kb + ' KB</span>';
        if (file.type.startsWith('image/')) {
          const img = document.createElement('img');
          img.className = 'thumb';
          img.src = URL.createObjectURL(file);
          card.appendChild(img);
        }
        list.appendChild(card);
      }
    });

    document.getElementById('exportBtn').addEventListener('click', () => {
      const blob = new Blob(['Cloud APK Builder Export\\nTimestamp: ' + new Date().toISOString()], { type: 'text/plain' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'app-export.txt';
      document.body.appendChild(a);
      a.click();
      a.remove();
    });
  </script>
</body>
</html>`;

