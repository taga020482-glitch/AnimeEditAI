package animeedit.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 777 && resultCode == RESULT_OK && data?.data != null) {
            val uri: Uri = data.data!!
            Thread {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.readBytes()
                    if (bytes != null) {
                        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        web.post {
                            web.evaluateJavascript("window.setMusicBase64 && window.setMusicBase64('$b64')", null)
                        }
                    }
                } catch (e: Exception) {}
            }.start()
        }
    }

    inner class EditBridge {
        @JavascriptInterface
        fun pickAudio() {
            runOnUiThread {
                val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "audio/*" }
                @Suppress("DEPRECATION")
                startActivityForResult(Intent.createChooser(i, "Выбери трек для эдита"), 777)
            }
        }

        @JavascriptInterface
        fun saveVideo(base64Data: String) {
            Thread {
                try {
                    val clean = base64Data.substringAfter(",")
                    val bytes = Base64.decode(clean, Base64.DEFAULT)
                    val fileName = "AnimeEdit_${System.currentTimeMillis()}.webm"

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val cv = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, "video/webm")
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        }
                        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                        if (uri != null) {
                            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        }
                    } else {
                        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        FileOutputStream(File(dir, fileName)).use { it.write(bytes) }
                    }
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Эдит сохранён в Загрузки: $fileName", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Ошибка сохранения: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                @Suppress("DEPRECATION")
                val maxMode = windowManager.defaultDisplay?.supportedModes?.maxByOrNull { it.refreshRate }
                if (maxMode != null) {
                    window.attributes = window.attributes.apply { preferredDisplayModeId = maxMode.modeId }
                }
            } catch (e: Exception) {}
        }

        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#08080D"))
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.addJavascriptInterface(EditBridge(), "AndroidEdit")
        web.webViewClient = WebViewClient()
        web.webChromeClient = WebChromeClient()

        val htmlCode = """
<!DOCTYPE html>
<html lang="ru">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
  <style>
    * { margin: 0; padding: 0; box-sizing: border-box; font-family: -apple-system, sans-serif; }
    body { background: #08080d; color: #fff; display: flex; flex-direction: column; height: 100vh; overflow: hidden; }
    .top-bar { padding: 12px 14px; background: #10101a; border-bottom: 1px solid #222236; display: flex; gap: 8px; }
    input { flex: 1; background: #191928; border: 1px solid #32324d; border-radius: 12px; padding: 10px 12px; color: #fff; font-size: 13px; outline: none; }
    button { background: linear-gradient(135deg, #ff2a55, #7928ca); border: none; border-radius: 12px; color: #fff; font-weight: 700; padding: 10px 14px; font-size: 12px; cursor: pointer; }
    button.sec { background: #1f1f30; border: 1px solid #353550; }
    button.rec { background: #00c853; color: #000; }
    .stage-wrap { flex: 1; display: flex; justify-content: center; align-items: center; position: relative; padding: 10px; }
    canvas { height: 100%; max-width: 100%; aspect-ratio: 9/16; background: #050508; border-radius: 18px; border: 1.5px solid #2c2c44; box-shadow: 0 10px 30px rgba(0,0,0,0.7); }
    #status { position: absolute; top: 22px; background: rgba(0,0,0,0.75); padding: 6px 14px; border-radius: 20px; font-size: 11px; color: #00f0ff; border: 1px solid rgba(0,240,255,0.3); pointer-events: none; }
    .controls { padding: 10px 14px 18px; background: #10101a; border-top: 1px solid #222236; display: flex; gap: 8px; justify-content: space-between; }
  </style>
</head>
<body>
  <div class="top-bar">
    <input id="prompt" placeholder="Опиши 2D аниме-эдит (напр: Воин на скале в грозу)..." />
    <button id="btnGen">Создать</button>
  </div>
  <div class="stage-wrap">
    <div id="status">Готов: впиши идею и нажми «Создать»</div>
    <canvas id="cv" width="540" height="960"></canvas>
  </div>
  <div class="controls">
    <button class="sec" id="btnWeather">Погода: Дождь</button>
    <button class="sec" id="btnMusic">Музыка</button>
    <button class="rec" id="btnSave">Сохранить</button>
  </div>
  <audio id="bgm" loop></audio><script>
    const cv = document.getElementById('cv');
    const ctx = cv.getContext('2d');
    const W = cv.width, H = cv.height;
    const statusEl = document.getElementById('status');
    const bgm = document.getElementById('bgm');

    const API_URL = atob("aHR0cHM6Ly9nZW4ucG9sbGluYXRpb25zLmFpL3YxL2NoYXQvY29tcGxldGlvbnM=");
    const IMG_BASE = atob("aHR0cHM6Ly9nZW4ucG9sbGluYXRpb25zLmFpL2ltYWdlLw==");
    const KEY = "sk_qwKV6FlQMuxpw187l4w9dZsXyCjCezyA";

    let scenes = [];
    let weatherMode = 'rain';
    let curIdx = 0, sceneTime = 0, flash = 0, shake = 0;

    const particles = Array.from({ length: 90 }, () => ({
      x: Math.random() * W, y: Math.random() * H,
      vy: 6 + Math.random() * 10, vx: -1.5 + Math.random() * 3,
      len: 10 + Math.random() * 14
    }));

    document.getElementById('btnWeather').onclick = () => {
      weatherMode = weatherMode === 'rain' ? 'sparks' : (weatherMode === 'sparks' ? 'none' : 'rain');
      const names = { rain: 'Дождь', sparks: 'Искры', none: 'Чисто' };
      document.getElementById('btnWeather').textContent = 'Погода: ' + names[weatherMode];
    };

    document.getElementById('btnMusic').onclick = () => window.AndroidEdit?.pickAudio();
    window.setMusicBase64 = (b64) => {
      bgm.src = "data:audio/mp3;base64," + b64;
      bgm.play().catch(() => {});
      statusEl.textContent = "Трек подключён!";
    };

    function loadImage(url) {
      return new Promise((resolve) => {
        const img = new Image();
        img.onload = () => resolve(img);
        img.onerror = () => resolve(null);
        img.src = url;
      });
    }

    document.getElementById('btnGen').onclick = async () => {
      const userIdea = document.getElementById('prompt').value.trim();
      if (!userIdea) return;
      statusEl.textContent = "1/5 Пишу сценарий 2D-эдита...";

      try {
        const sys = "Ты режиссёр 2D аниме-эдитов (стиль студий MAPPA и Ufotable). Разбей идею на 4 динамичные сцены. " +
          "Верни ТОЛЬКО JSON-массив из 4 объектов без markdown: " +
          "[{\"en\":\"2d anime key visual, cel shaded, flat anime coloring, sharp lineart, MAPPA anime style, dramatic lighting, описание сцены на английском\",\"sub\":\"короткая фраза максимум 3 слова на русском\"}]";

        const res = await fetch(API_URL, {
          method: "POST",
          headers: { "Authorization": "Bearer " + KEY, "Content-Type": "application/json" },
          body: JSON.stringify({
            model: "openai-fast",
            reasoning_effort: "none",
            messages: [
              { role: "system", content: sys },
              { role: "user", content: userIdea }
            ]
          })
        });
        const data = await res.json();
        const raw = data.choices[0].message.content.replace(/```json|```/g, "").trim();
        const plan = JSON.parse(raw);

        const loaded = [];
        for (let i = 0; i < plan.length; i++) {
          statusEl.textContent = "Рисую 2D сцену " + (i + 2) + "/5...";
          const seed = Math.floor(Math.random() * 99999);
          const animePrompt = "2d japanese anime screenshot, cel shading, hand drawn anime lineart, ufotable style, no 3d, no realism, " + plan[i].en;
          const url = IMG_BASE + encodeURIComponent(animePrompt) + "?model=flux&width=540&height=960&seed=" + seed + "&nologo=true&key=" + KEY;
          const img = await loadImage(url);
          if (img) loaded.push({ img, sub: plan[i].sub || "" });
        }

        if (loaded.length > 0) {
          scenes = loaded;
          curIdx = 0; sceneTime = 0; flash = 1.0; shake = 1.0;
          if (bgm.src) bgm.play().catch(() => {});
          statusEl.textContent = "2D-эдит готов! Жми «Сохранить»";
        } else {
          statusEl.textContent = "Не удалось загрузить кадры, попробуй ещё раз";
        }
      } catch (e) {
        statusEl.textContent = "Ошибка генерации, проверь сеть";
      }
    };

    document.getElementById('btnSave').onclick = () => {
      if (scenes.length === 0) return;
      statusEl.textContent = "Идёт запись видео (8 сек)...";
      curIdx = 0; sceneTime = 0; flash = 1.0;
      const stream = cv.captureStream(60);
      const rec = new MediaRecorder(stream, { mimeType: 'video/webm;codecs=vp8' });
      const chunks = [];
      rec.ondataavailable = (e) => { if (e.data.size > 0) chunks.push(e.data); };
      rec.onstop = () => {
        const blob = new Blob(chunks, { type: 'video/webm' });
        const reader = new FileReader();
        reader.onloadend = () => {
          window.AndroidEdit?.saveVideo(reader.result);
          statusEl.textContent = "Видео отправлено в Загрузки!";
        };
        reader.readAsDataURL(blob);
      };
      rec.start();
      setTimeout(() => rec.stop(), 8000);
    };

    let last = performance.now();
    function render(now) {
      requestAnimationFrame(render);
      const dt = Math.min((now - last) / 1000, 0.05);
      last = now;

      ctx.fillStyle = "#050508";
      ctx.fillRect(0, 0, W, H);

      if (scenes.length > 0) {
        sceneTime += dt;
        if (sceneTime >= 2.0) {
          sceneTime = 0;
          curIdx = (curIdx + 1) % scenes.length;
          flash = 0.85;
          shake = 1.0;
        }

        const sc = scenes[curIdx];
        const zoom = 1.0 + (sceneTime / 2.0) * 0.16;
        const sx = shake > 0 ? (Math.random() - 0.5) * 22 * shake : 0;
        const sy = shake > 0 ? (Math.random() - 0.5) * 22 * shake : 0;
        shake = Math.max(0, shake - dt * 3.5);

        ctx.save();
        ctx.translate(W * 0.5 + sx, H * 0.5 + sy);
        ctx.scale(zoom, zoom);
        ctx.drawImage(sc.img, -W * 0.5, -H * 0.5, W, H);
        ctx.restore();

        const grad = ctx.createLinearGradient(0, 0, 0, H);
        grad.addColorStop(0, "rgba(0,0,0,0.65)");
        grad.addColorStop(0.25, "rgba(0,0,0,0)");
        grad.addColorStop(0.75, "rgba(0,0,0,0)");
        grad.addColorStop(1, "rgba(0,0,0,0.85)");
        ctx.fillStyle = grad;
        ctx.fillRect(0, 0, W, H);

        if (sc.sub) {
          ctx.font = "900 22px sans-serif";
          ctx.textAlign = "center";
          const txt = sc.sub.toUpperCase();
          ctx.fillStyle = "rgba(0,0,0,0.85)";
          ctx.fillText(txt, W * 0.5 + 2, H - 118, W - 44);
          ctx.fillStyle = "#ffffff";
          ctx.fillText(txt, W * 0.5, H - 120, W - 44);
        }
      }

      if (weatherMode !== 'none') {
        for (let p of particles) {
          p.y += (weatherMode === 'rain' ? p.vy * 1.8 : -p.vy * 0.6) * dt * 60;
          p.x += (weatherMode === 'rain' ? -2.2 : p.vx) * dt * 60;
          if (p.y > H) { p.y = -20; p.x = Math.random() * W; }
          if (p.y < -20) { p.y = H + 20; p.x = Math.random() * W; }

          if (weatherMode === 'rain') {
            ctx.strokeStyle = "rgba(180, 220, 255, 0.45)";
            ctx.lineWidth = 1.5;
            ctx.beginPath(); ctx.moveTo(p.x, p.y); ctx.lineTo(p.x - 3, p.y + p.len); ctx.stroke();
          } else {
            ctx.fillStyle = "rgba(255, 110, 40, 0.85)";
            ctx.beginPath(); ctx.arc(p.x, p.y, 2.5, 0, Math.PI * 2); ctx.fill();
          }
        }
      }

      if (flash > 0) {
        ctx.fillStyle = "rgba(255, 255, 255, " + flash + ")";
        ctx.fillRect(0, 0, W, H);
        flash = Math.max(0, flash - dt * 2.8);
      }
    }
    requestAnimationFrame(render);
  </script>
</body>
</html>
        """.trimIndent()

        web.loadDataWithBaseURL("https://localhost/", htmlCode, "text/html", "UTF-8", null)
        setContentView(web)
    }
}
