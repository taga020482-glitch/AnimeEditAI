package animeedit.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("ru", "RU"))
            ttsReady = (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    web.post { web.evaluateJavascript("window.onLineFinished && window.onLineFinished()", null) }
                }
                override fun onError(utteranceId: String?) {
                    web.post { web.evaluateJavascript("window.onLineFinished && window.onLineFinished()", null) }
                }
            })
        }
    }

    override fun onDestroy() {
        try { mediaPlayer?.release() } catch (e: Exception) {}
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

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
inner class AnimeBridge {
        @JavascriptInterface
        fun fetchFishAudio(reqId: String, text: String, roleId: Int) {
            Thread {
                try {
                    val refId = when (roleId) {
                        1 -> "b807eb02968e44258356a019b9a491e8"
                        2 -> "859e5ea22c9b4ef19f09ef55a69a5e44"
                        3 -> "4fc46239da68494c9caf50466b28e320"
                        else -> "7312c38557eb4fb384e3874e8e9cea67"
                    }
                    val apiKey = "sk-fish-MSSY1rCVCfOq3brCj4QYqO0TAgtv0I3aXH6eEOvWlNi1QG11N"
                    val fishUrl = String(Base64.decode("aHR0cHM6Ly9hcGkuZmlzaC5hdWRpby92MS90dHM=", Base64.DEFAULT))
                    val json = JSONObject().apply {
                        put("text", text)
                        put("reference_id", refId)
                        put("format", "mp3")
                        put("mp3_bitrate", 128)
                        put("latency", "normal")
                    }
                    val conn = (URL(fishUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("Authorization", "Bearer $apiKey")
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("model", "speech-1.5")
                        doOutput = true
                        connectTimeout = 15000
                        readTimeout = 20000
                    }
                    conn.outputStream.use { it.write(json.toString().toByteArray()) }
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val audioBytes = conn.inputStream.readBytes()
                        val file = File(cacheDir, "$reqId.mp3")
                        file.writeBytes(audioBytes)
                        web.post {
                            web.evaluateJavascript("window.onFishReady && window.onFishReady('$reqId', '${file.absolutePath}')", null)
                        }
                    } else {
                        val err = try { conn.errorStream?.bufferedReader()?.readText()?.take(40) ?: "" } catch (e: Exception) { "" }
                        web.post {
                            web.evaluateJavascript("window.onFishError && window.onFishError('Fish $code: $err')", null)
                            web.evaluateJavascript("window.onFishReady && window.onFishReady('$reqId', '')", null)
                        }
                    }
                } catch (e: Exception) {
                    web.post {
                        web.evaluateJavascript("window.onFishError && window.onFishError('Net: ${e.message?.take(30)}')", null)
                        web.evaluateJavascript("window.onFishReady && window.onFishReady('$reqId', '')", null)
                    }
                }
            }.start()
        }

        @JavascriptInterface
        fun playNativeAudio(filePath: String, fallbackText: String, roleType: Int) {
            runOnUiThread {
                try {
                    mediaPlayer?.release()
                    mediaPlayer = MediaPlayer().apply {
                        setDataSource(filePath)
                        setOnPreparedListener { it.start() }
                        setOnCompletionListener {
                            File(filePath).delete()
                            web.post { web.evaluateJavascript("window.onLineFinished && window.onLineFinished()", null) }
                        }
                        setOnErrorListener { _, _, _ ->
                            speakFallback(fallbackText, roleType)
                            true
                        }
                        prepareAsync()
                    }
                } catch (e: Exception) {
                    speakFallback(fallbackText, roleType)
                }
            }
        }

        @JavascriptInterface
        fun speakFallback(text: String, roleType: Int) {
            if (ttsReady && text.isNotBlank()) {
                when (roleType) {
                    1 -> { tts?.setPitch(0.84f); tts?.setSpeechRate(1.0f) }
                    2 -> { tts?.setPitch(0.75f); tts?.setSpeechRate(0.92f) }
                    3 -> { tts?.setPitch(0.90f); tts?.setSpeechRate(1.05f) }
                    else -> { tts?.setPitch(0.95f); tts?.setSpeechRate(0.98f) }
                }
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "line_end")
            } else {
                web.postDelayed({
                    web.evaluateJavascript("window.onLineFinished && window.onLineFinished()", null)
                }, 3500)
            }
        }

        @JavascriptInterface
        fun stopSpeak() {
            try { mediaPlayer?.stop() } catch (e: Exception) {}
            tts?.stop()
        }

        @JavascriptInterface
        fun pickAudio() {
            runOnUiThread {
                val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "audio/*" }
                @Suppress("DEPRECATION")
                startActivityForResult(Intent.createChooser(i, "Выбери фоновый саундтрек"), 777)
            }
        }

        @JavascriptInterface
        fun saveVideo(base64Data: String) {
            Thread {
                try {
                    val clean = base64Data.substringAfter(",")
                    val bytes = Base64.decode(clean, Base64.DEFAULT)
                    val fileName = "AnimeEpisode_${System.currentTimeMillis()}.webm"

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
                        Toast.makeText(this@MainActivity, "Серия сохранена в Загрузки: $fileName", Toast.LENGTH_LONG).show()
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
        tts = TextToSpeech(this, this)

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
        web.addJavascriptInterface(AnimeBridge(), "AndroidAnime")
        web.webViewClient = WebViewClient()
        web.webChromeClient = WebChromeClient()

        val htmlCode = """<!DOCTYPE html>
<html lang="ru">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
  <style>
    * { margin: 0; padding: 0; box-sizing: border-box; font-family: -apple-system, sans-serif; }
    body { background: #08080d; color: #fff; display: flex; flex-direction: column; height: 100vh; overflow: hidden; }
    .setup { padding: 8px 12px; background: #10101a; border-bottom: 1px solid #222236; display: flex; flex-direction: column; gap: 6px; }
    .row { display: flex; gap: 6px; }
    textarea, input, select { background: #191928; border: 1px solid #32324d; border-radius: 10px; padding: 7px 10px; color: #fff; font-size: 12px; outline: none; }
    textarea { width: 100%; height: 50px; resize: none; line-height: 1.3; }
    input { flex: 1; }
    select { width: 92px; font-weight: 700; color: #00f0ff; }
    button { background: linear-gradient(135deg, #ff2a55, #7928ca); border: none; border-radius: 10px; color: #fff; font-weight: 700; padding: 8px 12px; font-size: 12px; cursor: pointer; }
    button.sec { background: #1f1f30; border: 1px solid #353550; }
    button.rec { background: #00c853; color: #000; }
    .stage-wrap { flex: 1; display: flex; justify-content: center; align-items: center; position: relative; padding: 6px; }
    canvas { height: 100%; max-width: 100%; aspect-ratio: 9/16; background: #050508; border-radius: 16px; border: 1.5px solid #2c2c44; }
    #hudTop { position: absolute; top: 14px; left: 16px; right: 16px; display: flex; justify-content: space-between; pointer-events: none; font-size: 11px; }
    .badge { background: rgba(0,0,0,0.78); padding: 4px 10px; border-radius: 14px; color: #00f0ff; border: 1px solid rgba(0,240,255,0.3); }
    .controls { padding: 8px 12px 14px; background: #10101a; border-top: 1px solid #222236; display: flex; gap: 6px; justify-content: space-between; }
  </style>
</head>
<body>
  <div class="setup">
    <textarea id="castBible" placeholder="Персонажи (Имя: внешность):&#10;Аслан: атлетичный парень, тёмный wolf cut, шрам, чёрный плащ&#10;Старец: седой мастер, борода, тёмное кимоно, посох&#10;Враг: высокий соперник, белые волосы, белый плащ с золотом"></textarea>
    <div class="row">
      <input id="storyPlot" placeholder="Сюжет серии (главы и события)..." />
      <select id="durSelect">
        <option value="60">1 мин</option>
        <option value="300">5 мин</option>
        <option value="900">15 мин</option>
        <option value="1800">30 мин</option>
        <option value="3600">1 час</option>
      </select>
      <button id="btnStart">Пуск</button>
    </div>
  </div>

  <div class="stage-wrap">
    <div id="hudTop">
      <span class="badge" id="status">Fish Audio Native Ready</span>
      <span class="badge" id="timerBadge">00:00 / 01:00</span>
    </div>
    <canvas id="cv" width="540" height="960"></canvas>
  </div>

  <div class="controls">
    <button class="sec" id="btnFx">Эффект: Ветер</button>
    <button class="sec" id="btnVoice">Fish TTS: ВКЛ</button>
    <button class="sec" id="btnMusic">OST</button>
    <button class="rec" id="btnSave">Запись</button>
  </div>
  <audio id="bgm" loop></audio><script>
    const cv = document.getElementById('cv');
    const ctx = cv.getContext('2d');
    const W = cv.width, H = cv.height;
    const statusEl = document.getElementById('status');
    const timerEl = document.getElementById('timerBadge');
    const bgm = document.getElementById('bgm');

    const API_URL = atob("aHR0cHM6Ly9nZW4ucG9sbGluYXRpb25zLmFpL3YxL2NoYXQvY29tcGxldGlvbnM=");
    const IMG_BASE = atob("aHR0cHM6Ly9nZW4ucG9sbGluYXRpb25zLmFpL2ltYWdlLw==");
    const KEY = "sk_qwKV6FlQMuxpw187l4w9dZsXyCjCezyA";

    let queue = new Array();
    let currentScene = null;
    let isPlaying = false;
    let totalDuration = 60;
    let elapsedTotal = 0;
    let sceneElapsed = 0;
    let canAdvanceScene = true;
    let episodeAct = 1;
    let fixedSeed = 42771;
    let voiceOn = true;
    let fxMode = 'wind';
    let storyMemory = new Array();
    const pendingFish = {};

    const particles = Array.from({ length: 75 }, () => ({
      x: Math.random() * W, y: Math.random() * H,
      vy: 4 + Math.random() * 8, vx: -1 + Math.random() * 2,
      r: 1.5 + Math.random() * 2.5
    }));

    function fmtTime(sec) {
      const s = Math.floor(sec);
      const m = Math.floor(s / 60);
      const rem = s % 60;
      return String(m).padStart(2, '0') + ':' + String(rem).padStart(2, '0');
    }

    document.getElementById('durSelect').onchange = (e) => {
      totalDuration = parseInt(e.target.value, 10);
      timerEl.textContent = "00:00 / " + fmtTime(totalDuration);
    };

    document.getElementById('btnFx').onclick = () => {
      fxMode = fxMode === 'wind' ? 'aura' : (fxMode === 'aura' ? 'rain' : 'wind');
      const names = { wind: 'Ветер', aura: 'Аура', rain: 'Дождь' };
      document.getElementById('btnFx').textContent = 'Эффект: ' + names[fxMode];
    };

    document.getElementById('btnVoice').onclick = () => {
      voiceOn = !voiceOn;
      document.getElementById('btnVoice').textContent = 'Fish TTS: ' + (voiceOn ? 'ВКЛ' : 'ВЫКЛ');
      if (!voiceOn) {
        window.AndroidAnime?.stopSpeak();
        canAdvanceScene = true;
      }
    };

    document.getElementById('btnMusic').onclick = () => window.AndroidAnime?.pickAudio();
    window.setMusicBase64 = (b64) => {
      bgm.src = "data:audio/mp3;base64," + b64;
      bgm.volume = 0.28;
      bgm.play().catch(() => {});
      statusEl.textContent = "Саундтрек подключён";
    };

    window.onLineFinished = () => {
      setTimeout(() => { canAdvanceScene = true; }, 450);
    };

    window.onFishError = (msg) => {
      statusEl.textContent = msg;
    };

    window.onFishReady = (reqId, filePath) => {
      if (pendingFish[reqId]) {
        pendingFish[reqId](filePath);
        delete pendingFish[reqId];
      }
    };

    function getFishVoice(text, roleId) {
      return new Promise((resolve) => {
        if (!text || !window.AndroidAnime) { resolve(""); return; }
        const reqId = "f_" + Date.now() + "_" + Math.floor(Math.random() * 9999);
        const timer = setTimeout(() => {
          delete pendingFish[reqId];
          resolve("");
        }, 16000);
        pendingFish[reqId] = (path) => {
          clearTimeout(timer);
          resolve(path || "");
        };
        window.AndroidAnime.fetchFishAudio(reqId, text, roleId);
      });
    }

    function loadImage(url) {
      return new Promise((resolve) => {
        const img = new Image();
        img.onload = () => resolve(img);
        img.onerror = () => resolve(null);
        img.src = url;
      });
    }

    async function generateNextBatch() {
      if (!isPlaying) return;
      const castRaw = document.getElementById('castBible').value.trim() || "Аслан: атлетичный парень, тёмный wolf cut, шрам, чёрный плащ";
      const plotRaw = document.getElementById('storyPlot').value.trim() || "путь героя через горные вершины";

      try {
        statusEl.textContent = "Пишу Акт " + episodeAct + "...";
        const sys = "Ты режиссёр 2D-аниме (стиль MAPPA / Ufotable). " +
          "Утверждённый реестр персонажей (СТРОГО СОБЛЮДАЙ ВНЕШНОСТЬ КАЖДОГО ИЗ НИХ): \n" + castRaw + "\n" +
          "Общий сюжет: '" + plotRaw + "'. " +
          "УЖЕ ПРОИЗОШЕДШИЕ СОБЫТИЯ (КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО ПОВТОРЯТЬ ИЛИ ПЕРЕСКАЗЫВАТЬ ИХ, ДВИГАЙ СЮЖЕТ ТОЛЬКО ВПЕРЁД): " + JSON.stringify(storyMemory.slice(-10)) + ". " +
          "Напиши следующие 3 НОВЫЕ последовательные сцены (Акт " + episodeAct + "). " +
          "Верни ТОЛЬКО JSON-массив из 3 объектов без markdown: " +
          "[{\"chars_en\":\"точное описание внешности персонажей в кадре на английском (сохраняй причёску, одежду, шрамы)\",\"action_en\":\"действие, ракурс и фон на английском (избегай сплетения рук)\",\"speaker\":\"Имя говорящего\",\"role\":1,\"line\":\"новая реплика на русском без повторов (1-2 предложения)\"}] " +
          "(где role: 1=Аслан/главный герой, 2=Старец/наставник, 3=Враг/соперник, 0=Рассказчик/Автор).";

        const res = await fetch(API_URL, {
          method: "POST",
          headers: { "Authorization": "Bearer " + KEY, "Content-Type": "application/json" },
          body: JSON.stringify({
            model: "openai-fast",
            reasoning_effort: "none",
            messages: [
              { role: "system", content: sys },
              { role: "user", content: "Напиши 3 новых шага развития сюжета вперёд." }
            ]
          })
        });
        const data = await res.json();
        const raw = data.choices[0].message.content.replace(/```json|```/g, "").trim();
        const scenesPlan = JSON.parse(raw);
        episodeAct++;

        for (let i = 0; i < scenesPlan.length; i++) {
          if (!isPlaying) break;
          const item = scenesPlan[i];
          const spk = item.speaker ? (item.speaker + ": ") : "";
          const fullSub = spk + (item.line || "");
          storyMemory.push(fullSub);

          const fullPrompt = "2d japanese anime screenshot, MAPPA studio style, cel shaded, sharp ink lineart, anatomically correct, two arms, five fingers per hand, clean hands, well-proportioned body, no extra limbs, no mutated hands: " +
            (item.chars_en || "") + ", " + (item.action_en || "") + ", no 3d, no photorealism";
          const url = IMG_BASE + encodeURIComponent(fullPrompt) + "?model=flux&width=540&height=960&seed=" + fixedSeed + "&nologo=true&key=" + KEY;

          const [img, fishPath] = await Promise.all([
            loadImage(url),
            getFishVoice(item.line || "", item.role ?? 0)
          ]);

          if (img) {
            queue.push({ img, sub: fullSub, speakText: item.line || "", role: item.role ?? 0, audioPath: fishPath });
            statusEl.textContent = "В буфере сцен: " + queue.length;
          }
        }
      } catch (e) {
        statusEl.textContent = "Подгрузка следующей сцены...";
      }
    }
    document.getElementById('btnStart').onclick = async () => {
      if (isPlaying) {
        isPlaying = false;
        window.AndroidAnime?.stopSpeak();
        document.getElementById('btnStart').textContent = "Пуск";
        statusEl.textContent = "Серия остановлена";
        return;
      }
      totalDuration = parseInt(document.getElementById('durSelect').value, 10);
      elapsedTotal = 0;
      sceneElapsed = 0;
      canAdvanceScene = true;
      episodeAct = 1;
      queue = new Array();
      storyMemory = new Array();
      fixedSeed = 10000 + Math.floor(Math.random() * 80000);
      isPlaying = true;
      document.getElementById('btnStart').textContent = "Стоп";
      if (bgm.src) bgm.play().catch(() => {});
      await generateNextBatch();
    };

    document.getElementById('btnSave').onclick = () => {
      if (!currentScene) return;
      statusEl.textContent = "Запись фрагмента (10 сек)...";
      const stream = cv.captureStream(60);
      const rec = new MediaRecorder(stream, { mimeType: 'video/webm;codecs=vp8' });
      const chunks = new Array();
      rec.ondataavailable = (e) => { if (e.data.size > 0) chunks.push(e.data); };
      rec.onstop = () => {
        const blob = new Blob(chunks, { type: 'video/webm' });
        const reader = new FileReader();
        reader.onloadend = () => {
          window.AndroidAnime?.saveVideo(reader.result);
          statusEl.textContent = "Фрагмент сохранён!";
        };
        reader.readAsDataURL(blob);
      };
      rec.start();
      setTimeout(() => rec.stop(), 10000);
    };

    function drawWrappedSubtitles(text) {
      if (!text) return;
      ctx.font = "bold 19px sans-serif";
      ctx.textAlign = "center";
      const words = text.split(" ");
      const lines = new Array();
      let cur = "";
      for (let w of words) {
        if ((cur + w).length > 35) { lines.push(cur.trim()); cur = w + " "; }
        else cur += w + " ";
      }
      if (cur.trim()) lines.push(cur.trim());

      const boxH = lines.length * 25 + 18;
      const boxY = H - boxH - 26;
      ctx.fillStyle = "rgba(5, 5, 12, 0.80)";
      ctx.beginPath();
      ctx.roundRect(20, boxY, W - 40, boxH, 14);
      ctx.fill();

      ctx.fillStyle = "#ffffff";
      lines.forEach((ln, idx) => {
        ctx.fillText(ln, W * 0.5, boxY + 25 + idx * 24);
      });
    }

    let last = performance.now();
    let fetchingMore = false;

    function render(now) {
      requestAnimationFrame(render);
      const dt = Math.min((now - last) / 1000, 0.05);
      last = now;
      const t = now * 0.001;

      ctx.fillStyle = "#050508";
      ctx.fillRect(0, 0, W, H);

      if (isPlaying) {
        elapsedTotal += dt;
        timerEl.textContent = fmtTime(elapsedTotal) + " / " + fmtTime(totalDuration);

        if (elapsedTotal >= totalDuration) {
          isPlaying = false;
          window.AndroidAnime?.stopSpeak();
          document.getElementById('btnStart').textContent = "Пуск";
          statusEl.textContent = "Серия завершена!";
        }

        sceneElapsed += dt;
        if ((canAdvanceScene || sceneElapsed >= 14.0) && queue.length > 0) {
          currentScene = queue.shift();
          sceneElapsed = 0;
          canAdvanceScene = false;

          if (voiceOn && currentScene.speakText) {
            if (currentScene.audioPath && currentScene.audioPath.length > 5) {
              window.AndroidAnime?.playNativeAudio(currentScene.audioPath, currentScene.speakText, currentScene.role);
            } else {
              window.AndroidAnime?.speakFallback(currentScene.speakText, currentScene.role);
            }
          } else {
            setTimeout(() => { canAdvanceScene = true; }, 3500);
          }
        }

        if (queue.length <= 2 && !fetchingMore && isPlaying) {
          fetchingMore = true;
          generateNextBatch().finally(() => { fetchingMore = false; });
        }
      }

      if (currentScene && currentScene.img) {
        const progress = Math.min(1, sceneElapsed / 7.0);
        const zoom = 1.03 + progress * 0.11;
        const panX = Math.sin(progress * Math.PI) * 14;

        const strips = 36;
        const stripH = H / strips;
        for (let i = 0; i < strips; i++) {
          const normY = i / strips;
          const windAmp = (1.0 - normY) * 4.5;
          const waveX = Math.sin(t * 3.4 + normY * 7.0) * windAmp;

          ctx.save();
          ctx.beginPath();
          ctx.rect(0, i * stripH, W, stripH + 1);
          ctx.clip();

          ctx.translate(W * 0.5 + panX + waveX, H * 0.5);
          ctx.scale(zoom, zoom);
          ctx.drawImage(currentScene.img, -W * 0.5, -H * 0.5, W, H);
          ctx.restore();
        }

        ctx.fillStyle = "#000000";
        ctx.fillRect(0, 0, W, 52);
        ctx.fillRect(0, H - 18, W, 18);

        drawWrappedSubtitles(currentScene.sub);
      }

      for (let p of particles) {
        if (fxMode === 'rain') {
          p.y += p.vy * 2.2 * dt * 60;
          p.x -= 2.0 * dt * 60;
          if (p.y > H) { p.y = -15; p.x = Math.random() * W; }
          ctx.strokeStyle = "rgba(180, 220, 255, 0.4)";
          ctx.lineWidth = 1.4;
          ctx.beginPath(); ctx.moveTo(p.x, p.y); ctx.lineTo(p.x - 3, p.y + 12); ctx.stroke();
        } else if (fxMode === 'aura') {
          p.y -= p.vy * 0.45 * dt * 60;
          p.x += Math.sin(t * 3 + p.y * 0.02) * 1.2 * dt * 60;
          if (p.y < -15) { p.y = H + 15; p.x = Math.random() * W; }
          ctx.fillStyle = "rgba(0, 240, 255, 0.65)";
          ctx.beginPath(); ctx.arc(p.x, p.y, p.r, 0, Math.PI * 2); ctx.fill();
        } else {
          p.x += (1.8 + p.vx) * dt * 60;
          p.y += Math.sin(t * 2 + p.x * 0.02) * 0.8 * dt * 60;
          if (p.x > W + 15) { p.x = -15; p.y = Math.random() * H; }
          ctx.fillStyle = "rgba(255, 235, 190, 0.45)";
          ctx.beginPath(); ctx.arc(p.x, p.y, p.r * 0.8, 0, Math.PI * 2); ctx.fill();
        }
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
