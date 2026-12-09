package com.neurobot

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The brain loop: screenshot -> AI -> JSON action -> TapService -> repeat.
 * Runs on its own thread. stop() ends it.
 */
class AiAgent(
    private val ctx: Context,
    private val log: (String) -> Unit,
    private val hideUi: (Boolean) -> Unit,
    private val onFinished: () -> Unit
) {
    @Volatile
    private var active = false
    private var worker: Thread? = null

    val isActive: Boolean get() = active

    fun start() {
        if (active) return
        active = true
        val t = Thread { runLoop() }
        t.isDaemon = true
        worker = t
        t.start()
    }

    fun stop() {
        active = false
        worker?.interrupt()
    }

    private fun runLoop() {
        try {
            loop()
        } catch (_: InterruptedException) {
        } catch (e: Exception) {
            log("> ERR " + e.javaClass.simpleName)
        } finally {
            active = false
            hideUi(false)
            log("> AI stopped")
            onFinished()
        }
    }

    private fun loop() {
        val key = Prefs.apiKey(ctx)
        if (key.isBlank()) {
            log("> ERR set API key in the app")
            return
        }
        if (TapService.instance == null) {
            log("> ERR enable Tap Service")
            return
        }
        val goal = Prefs.goal(ctx)
        val recent = ArrayDeque<String>()
        var fails = 0
        var step = 0

        while (active && step < Config.MAX_STEPS) {
            step++
            val shot = capture()
            if (shot == null) {
                log("> ERR screenshot failed (Android 11+ needed)")
                return
            }
            val scale = maxOf(shot.width, shot.height).toFloat() / Config.IMG_MAX
            val w = (shot.width / scale).toInt().coerceAtLeast(1)
            val h = (shot.height / scale).toInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(shot, w, h, true)
            if (small !== shot) shot.recycle()
            val b64 = toBase64(small)
            small.recycle()

            val reply = try {
                ask(key, goal, b64, w, h, recent)
            } catch (e: Exception) {
                fails++
                log("> ERR " + (e.message ?: "request").take(40))
                if (fails >= 3) {
                    log("> too many errors")
                    return
                }
                Thread.sleep(3000)
                continue
            }

            val act = parse(reply)
            if (act == null) {
                fails++
                log("> bad AI reply")
                if (fails >= 3) return
                continue
            }
            fails = 0

            val kind = act.optString("action")
            val why = act.optString("why").take(36)
            when (kind) {
                "tap" -> {
                    val x = act.optDouble("x", Double.NaN)
                    val y = act.optDouble("y", Double.NaN)
                    if (x.isNaN() || y.isNaN()) {
                        log("> bad tap")
                    } else {
                        val px = (x * scale).toFloat()
                        val py = (y * scale).toFloat()
                        log("> tap ${px.toInt()},${py.toInt()} $why")
                        perform { TapService.tap(px, py) }
                    }
                }
                "swipe" -> {
                    val x1 = (act.optDouble("x1", 0.0) * scale).toFloat()
                    val y1 = (act.optDouble("y1", 0.0) * scale).toFloat()
                    val x2 = (act.optDouble("x2", 0.0) * scale).toFloat()
                    val y2 = (act.optDouble("y2", 0.0) * scale).toFloat()
                    log("> swipe $why")
                    perform { TapService.swipe(x1, y1, x2, y2, 450L) }
                }
                "wait" -> {
                    val ms = act.optLong("ms", 1500L).coerceIn(500L, 8000L)
                    log("> wait ${ms}ms $why")
                    Thread.sleep(ms)
                }
                "done" -> {
                    log("> done: $why")
                    return
                }
                else -> log("> unknown action")
            }

            recent.addLast("$kind ${why}".trim())
            while (recent.size > 6) recent.removeFirst()
            Thread.sleep(Config.STEP_DELAY_MS)
        }
        if (step >= Config.MAX_STEPS) log("> max steps reached")
    }

    /** Hide our own overlay so the AI (and the tap) never hits it. */
    private fun perform(block: () -> Unit) {
        hideUi(true)
        Thread.sleep(120)
        block()
        Thread.sleep(350)
        hideUi(false)
    }

    private fun capture(): Bitmap? {
        hideUi(true)
        Thread.sleep(200)
        var out: Bitmap? = null
        val latch = CountDownLatch(1)
        TapService.screenshot { b ->
            out = b
            latch.countDown()
        }
        latch.await(5, TimeUnit.SECONDS)
        hideUi(false)
        return out
    }

    private fun toBase64(bmp: Bitmap): String {
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, bos)
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    private fun ask(key: String, goal: String, b64: String, w: Int, h: Int, recent: List<String>): String {
        val system =
            "You are the brain of a bot playing Clash of Clans on an Android phone. " +
                "You see one screenshot and answer with exactly ONE action as a JSON object, nothing else.\n" +
                "Actions:\n" +
                "{\"action\":\"tap\",\"x\":int,\"y\":int,\"why\":\"short reason\"}\n" +
                "{\"action\":\"swipe\",\"x1\":int,\"y1\":int,\"x2\":int,\"y2\":int,\"why\":\"...\"}\n" +
                "{\"action\":\"wait\",\"ms\":1500,\"why\":\"...\"}\n" +
                "{\"action\":\"done\",\"why\":\"...\"}\n" +
                "Coordinates are pixels in the screenshot you receive (top-left is 0,0). " +
                "Tap the center of the target. If a loading screen or animation is showing, use wait. " +
                "Never press buy/shop/gem/real-money buttons and never confirm purchases. " +
                "If the game is not on screen or the goal is finished, use done."

        val text = "Screenshot size: ${w}x${h} px.\nGoal: $goal\n" +
            "Your recent actions (oldest first): " +
            (if (recent.isEmpty()) "none" else recent.joinToString(" | ")) +
            "\nIf the same action is not changing the screen, try something different.\nReply with ONE JSON action."

        val image = JSONObject()
            .put("type", "image")
            .put(
                "source",
                JSONObject()
                    .put("type", "base64")
                    .put("media_type", "image/jpeg")
                    .put("data", b64)
            )
        val content = JSONArray()
            .put(image)
            .put(JSONObject().put("type", "text").put("text", text))
        val body = JSONObject()
            .put("model", Config.MODEL)
            .put("max_tokens", 300)
            .put("system", system)
            .put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", content))
            )

        val conn = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-api-key", key)
            conn.setRequestProperty("anthropic-version", "2023-06-01")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val hint = when (code) {
                    401 -> "bad API key"
                    429 -> "rate limited"
                    else -> ""
                }
                throw RuntimeException("HTTP $code $hint".trim())
            }
            val arr = JSONObject(resp).getJSONArray("content")
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("type") == "text") sb.append(o.optString("text"))
            }
            return sb.toString()
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(s: String): JSONObject? {
        val a = s.indexOf('{')
        val b = s.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return try {
            JSONObject(s.substring(a, b + 1))
        } catch (e: Exception) {
            null
        }
    }
}
