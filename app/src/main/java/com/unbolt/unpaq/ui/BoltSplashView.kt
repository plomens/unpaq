// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.View
import java.util.Locale

/**
 * Unbolt launch animation — the family startup lockup (shared splash design,
 * `bolt-splash.css`, the 1400 ms one Hub and PolyQon ship).
 *
 * The bolt in a thin accent ring, the UNBOLT wordmark, the product name, the
 * accent rule, the suite caption and the progress bar, centred as one column.
 * Every length is a dp of the web design's px, so the lockup keeps its
 * proportions at any density. The timeline is the design's, exactly, 1400 ms:
 *
 *   0     bloom and bolt (220 ms pop with overshoot)
 *   180   ring traces on (160 ms) and fades in (110 ms); it stays
 *   440   UNBOLT letters, 18 ms apart, 160 ms each
 *   640   product name (260 ms)
 *   720   accent rule, drawn out from the centre (220 ms)
 *   780   caption (180 ms)
 *   860   progress track (160 ms)
 *   900   progress fill (320 ms, done at 1220)
 *   1220  fade out (180 ms, gone at 1400)
 *
 * Tap to skip. The timeline starts on the first drawn frame, so it is never
 * spent while the process is still starting. Reduced motion shows the finished
 * lockup and hard-cuts after 200 ms. No per-frame allocation: geometry, shaders
 * and glyph widths are built in onSizeChanged; onDraw only mutates them.
 */
class BoltSplashView(context: Context) : View(context) {

    private companion object {
        const val TAG = "BoltSplash"

        // The design's timeline, in ms (bolt-splash.css).
        const val TOTAL_MS = 1400L
        const val POP_MS = 220f
        const val BLOOM_MS = 420f
        const val RIM_AT = 180f
        const val RIM_DUR = 160f
        const val RIM_IN_MS = 110f
        const val TAG_AT = 640f
        const val TAG_DUR = 260f
        const val TEXT_AT = 440f
        const val STAGGER = 18f
        const val LETTER_POP_MS = 160f
        const val LETTER_FADE_MS = 120f
        const val RULE_AT = 720f
        const val RULE_MS = 220f
        const val CAPTION_AT = 780f
        const val CAPTION_MS = 180f
        const val TRACK_AT = 860f
        const val TRACK_MS = 160f
        const val FILL_AT = 900f
        const val FILL_MS = 320f
        const val FADE_AT = 1220f
        const val FADE_MS = 180f

        const val REDUCED_HOLD_MS = 200f

        const val CAPTION = "Unbolt One Suite"
        const val WORDMARK = "UNBOLT"

        const val BG = 0xFF010208.toInt()
        const val STAGE_CENTER = 0xFF0A101E.toInt()
        const val ACCENT = 0xFF6F8CFF.toInt()
        const val TEXT_COLOR = 0xFFF2F5FF.toInt()
        const val DIM = 0xFF9AA6C3.toInt()
        const val TRACK_COLOR = 0xFFFFFFFF.toInt()

        val BOLT_X = floatArrayOf(76f, 32f, 58f, 52f, 96f, 70f)
        val BOLT_Y = floatArrayOf(6f, 66f, 66f, 122f, 62f, 62f)

        fun expo(t: Float): Float =
            if (t >= 1f) 1f else 1f - Math.pow(2.0, (-10.0 * t)).toFloat()

        fun out(t: Float): Float = 1f - (1f - t) * (1f - t)

        /** Back-out approximation of cubic-bezier(.3, 1.72, .5, 1) — reaches ~1.09. */
        fun outBack(t: Float, overshoot: Float): Float {
            val u = t - 1f
            return 1f + (overshoot + 1f) * u * u * u + overshoot * u * u
        }

        fun withAlpha(color: Int, alpha: Float): Int =
            Color.argb((alpha * 255f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
    }

    private val boltPath = Path().apply {
        moveTo(BOLT_X[0], BOLT_Y[0])
        for (i in 1 until BOLT_X.size) lineTo(BOLT_X[i], BOLT_Y[i])
        close()
    }
    private val ringRect = RectF()

    private val stagePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val wordChars = WORDMARK.toCharArray()
    private val wordWidths = FloatArray(wordChars.size)
    private val wordX = FloatArray(wordChars.size)
    private var wordWidth = 0f

    private val productName: String

    private var stageShader: Shader? = null
    private var bloomShader: Shader? = null

    private var density = 1f
    private var cx = 0f
    private var ringCy = 0f
    private var ringR = 0f
    private var boltS = 1f

    private var wordBase = 0f
    private var nameBase = 0f
    private var ruleY = 0f
    private var ruleW = 0f
    private var ruleH = 0f
    private var captionBase = 0f
    private var progY = 0f
    private var progW = 0f
    private var progH = 0f

    private var metricsW = 0
    private var metricsH = 0

    private val startUptime = SystemClock.uptimeMillis()
    private var start = 0L
    private var onDone: (() -> Unit)? = null
    private var done = false
    private var armed = false
    private var reduced = false
    private var forceReduced = false
    private var frozenAt = -1L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (done) return
            val t = SystemClock.uptimeMillis() - start
            alpha = if (t <= FADE_AT) 1f else (1f - (t - FADE_AT) / FADE_MS).coerceIn(0f, 1f)
            invalidate()
            if (t >= TOTAL_MS) finish()
            else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        ringPaint.style = Paint.Style.STROKE
        ringPaint.strokeCap = Paint.Cap.ROUND
        ringPaint.color = ACCENT

        boltPaint.style = Paint.Style.FILL
        boltPaint.color = ACCENT

        glowPaint.style = Paint.Style.STROKE
        glowPaint.strokeJoin = Paint.Join.ROUND
        glowPaint.strokeCap = Paint.Cap.ROUND
        glowPaint.color = ACCENT

        textPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        tagPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        tagPaint.textAlign = Paint.Align.CENTER
        captionPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        captionPaint.textAlign = Paint.Align.CENTER
        rulePaint.color = ACCENT
        trackPaint.color = TRACK_COLOR
        fillPaint.color = ACCENT

        var label = ""
        try {
            val id = context.resources.getIdentifier("app_name", "string", context.packageName)
            if (id != 0) label = context.getString(id)
        } catch (ignored: RuntimeException) {
            // A missing app_name must not cost the launch; the lockup falls back to "Unpaq".
        }
        if (label.startsWith("Unbolt ")) label = label.substring("Unbolt ".length)
        if (label.trim().isEmpty()) label = "Unpaq"
        productName = label.trim().uppercase(Locale.ROOT)

        setBackgroundColor(BG)
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnClickListener { finish() }
    }

    /** Arm the intro. The timeline starts on the first visible frame. */
    fun play(onDone: (() -> Unit)?) {
        this.onDone = onDone
        forceReduced = false
        armed = true
        Log.i(TAG, "armed")
        invalidate()
    }

    /** Compatibility with call sites that pass the reduced-motion flag they resolved. */
    fun play(reduced: Boolean, onDone: (() -> Unit)?) {
        this.onDone = onDone
        forceReduced = reduced
        armed = true
        Log.i(TAG, "armed")
        invalidate()
    }

    fun playReduced(onDone: (() -> Unit)?) = play(true, onDone)

    /** Evidence hook: draw the lockup as it looks at [timelineMs] and hold it. */
    fun freezeAt(timelineMs: Long) {
        if (timelineMs < 0) return
        frozenAt = timelineMs
        armed = false
        done = true
        invalidate()
    }

    fun useReducedMotion(): Boolean {
        var scale = 1f
        try {
            scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        } catch (ignored: RuntimeException) {
            // A locked-down device can refuse the read; assume motion is allowed.
        }
        return scale <= 0f
    }

    private fun ensureStarted() {
        if (!armed || start != 0L) return
        start = SystemClock.uptimeMillis()
        Log.i(TAG, "start t=0 (${start - startUptime} ms after view creation, reduced=$reduced)")
        if (reduced) {
            postDelayed({ finish() }, REDUCED_HOLD_MS.toLong())
            return
        }
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun finish() {
        if (done) return
        done = true
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        Log.i(TAG, "end t=${if (start == 0L) 0 else SystemClock.uptimeMillis() - start}")
        onDone?.invoke()
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        done = true
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyLayoutMetrics(w, h)
    }

    fun onWindowMetricsChanged(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == metricsW && h == metricsH) return
        applyLayoutMetrics(w, h)
        invalidate()
    }

    private fun applyLayoutMetrics(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        metricsW = width
        metricsH = height
        buildLockup(width.toFloat(), height.toFloat())
        reduced = forceReduced || useReducedMotion()
    }

    /** The web design's px become dp, its font px become sp; the column is centred. */
    private fun buildLockup(fw: Float, fh: Float) {
        density = resources.displayMetrics.density
        val sd = resources.displayMetrics.scaledDensity
        val d = density
        cx = fw / 2f

        val ringD = 116f * d
        ringR = ringD * 0.475f
        boltS = 60f * d / 128f

        textPaint.textSize = 26f * sd
        textPaint.letterSpacing = 0.22f
        textPaint.getTextWidths(wordChars, 0, wordChars.size, wordWidths)
        var x = 0f
        for (i in wordChars.indices) {
            wordX[i] = x
            x += wordWidths[i]
        }
        wordWidth = x

        tagPaint.textSize = 13f * sd
        tagPaint.letterSpacing = 0.30f
        captionPaint.textSize = 10f * sd
        captionPaint.letterSpacing = 0.22f

        val wfm = textPaint.fontMetrics
        val nfm = tagPaint.fontMetrics
        val cfm = captionPaint.fontMetrics
        val wordH = wfm.descent - wfm.ascent
        val nameH = nfm.descent - nfm.ascent
        val capH = cfm.descent - cfm.ascent

        ruleW = 42f * d
        ruleH = maxOf(1.5f, 3f * d)
        progW = 120f * d
        progH = maxOf(1f, 2f * d)

        val gapBolt = 20f * d
        val gapName = 10f * d
        val gapRule = 16f * d
        val gapCaption = 12f * d
        val gapProg = 16f * d
        val lockupH = ringD + gapBolt + wordH + gapName + nameH + gapRule + ruleH +
            gapCaption + capH + gapProg + progH

        val top = (fh - lockupH) / 2f
        ringCy = top + ringD / 2f
        var y = top + ringD + gapBolt
        wordBase = y - wfm.ascent
        y += wordH + gapName
        nameBase = y - nfm.ascent
        y += nameH + gapRule
        ruleY = y + ruleH / 2f
        y += ruleH + gapCaption
        captionBase = y - cfm.ascent
        y += capH + gapProg
        progY = y + progH / 2f

        stageShader = RadialGradient(
            cx, ringCy, minOf(fw, fh) * 0.39f,
            intArrayOf(STAGE_CENTER, BG), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
        )
        bloomShader = RadialGradient(
            cx, ringCy, 140f * d,
            intArrayOf(withAlpha(ACCENT, 0.30f), withAlpha(ACCENT, 0.12f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.38f, 0.70f), Shader.TileMode.CLAMP,
        )
        fillPaint.shader = LinearGradient(
            cx - progW / 2f, 0f, cx + progW / 2f, 0f,
            intArrayOf(withAlpha(ACCENT, 0f), ACCENT, 0xFFC6D2FF.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )

        ringRect.set(cx - ringR, ringCy - ringR, cx + ringR, ringCy + ringR)
        ringPaint.strokeWidth = maxOf(1f, 1.5f * d)
        glowPaint.strokeWidth = 10f
        bloomPaint.shader = bloomShader
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        ensureStarted()
        val w = width.toFloat()
        val h = height.toFloat()
        val t = if (frozenAt >= 0) frozenAt.toFloat()
        else if (start == 0L) 0f
        else (SystemClock.uptimeMillis() - start).toFloat()

        stagePaint.shader = stageShader
        canvas.drawRect(0f, 0f, w, h, stagePaint)
        stagePaint.shader = null

        val pop: Float
        val bloomK: Float
        val ringK: Float
        val ringA: Float
        if (reduced) {
            pop = 1f
            bloomK = 1f
            ringK = 1f
            ringA = 1f
        } else {
            pop = minOf(1f, t / POP_MS)
            bloomK = minOf(1f, t / BLOOM_MS)
            if (t >= RIM_AT) {
                val k = minOf(1f, (t - RIM_AT) / RIM_DUR)
                ringK = out(k)
                ringA = minOf(1f, (t - RIM_AT) / RIM_IN_MS)
            } else {
                ringK = 0f
                ringA = 0f
            }
        }

        if (bloomK > 0f) {
            val s = 0.84f + 0.16f * out(bloomK)
            canvas.save()
            canvas.translate(cx, ringCy)
            canvas.scale(s, s)
            bloomPaint.alpha = (255 * out(bloomK)).toInt()
            canvas.drawCircle(0f, 0f, 140f * density, bloomPaint)
            canvas.restore()
        }

        // Bolt: 60dp box, pop from 18dp below at 55 % scale, flat accent fill
        // with a soft accent glow (the design's drop-shadow).
        val popK = outBack(pop, 1.1f)
        val scale = 0.55f + 0.45f * popK
        canvas.save()
        canvas.translate(cx, ringCy)
        canvas.translate(0f, 18f * density * (1f - popK))
        canvas.scale(scale, scale)
        canvas.scale(boltS, boltS)
        canvas.translate(-64f, -64f)
        glowPaint.alpha = (255 * 0.35f * pop).toInt()
        canvas.drawPath(boltPath, glowPaint)
        boltPaint.alpha = (255 * pop).toInt()
        canvas.drawPath(boltPath, boltPaint)
        canvas.restore()

        if (ringA > 0f) {
            ringPaint.alpha = (255 * ringA).toInt()
            canvas.drawArc(ringRect, -90f, 360f * ringK, false, ringPaint)
        }

        // UNBOLT letters, 18 ms apart from 440 ms.
        for (i in wordChars.indices) {
            val lt = if (reduced) Float.MAX_VALUE else t - TEXT_AT - i * STAGGER
            if (lt <= 0f) continue
            val a = minOf(1f, lt / LETTER_FADE_MS)
            val p = minOf(1f, lt / LETTER_POP_MS)
            val rise = (26f * resources.displayMetrics.scaledDensity) * 0.38f * (1f - p)
            val lScale = 0.6f + 0.4f * outBack(p, 1.7f)
            val lx = cx - wordWidth / 2f + wordX[i]
            val lw = wordWidths[i]
            val centre = lx + lw / 2f
            textPaint.color = TEXT_COLOR
            textPaint.alpha = (255 * a).toInt()
            canvas.save()
            canvas.translate(centre, wordBase + rise)
            canvas.scale(lScale, lScale)
            canvas.drawText(wordChars, i, 1, -lw / 2f, 0f, textPaint)
            canvas.restore()
        }
        textPaint.alpha = 255

        // Product name, 640 ms over 260 ms.
        val nameK = if (reduced) 1f else ((t - TAG_AT) / TAG_DUR).coerceIn(0f, 1f)
        if (nameK > 0f) {
            val e = out(nameK)
            tagPaint.color = ACCENT
            tagPaint.alpha = (255 * e).toInt()
            canvas.drawText(productName, cx, nameBase + 10f * density * (1f - e), tagPaint)
        }

        // Accent rule, 720-940 ms, out from the centre.
        val ruleK = if (reduced) 1f else ((t - RULE_AT) / RULE_MS).coerceIn(0f, 1f)
        if (ruleK > 0f) {
            val e = out(ruleK)
            rulePaint.alpha = (255 * e).toInt()
            val half = ruleW * 0.5f * e
            canvas.drawRect(cx - half, ruleY - ruleH / 2f, cx + half, ruleY + ruleH / 2f, rulePaint)
        }

        // Caption, 780-960 ms.
        val capK = if (reduced) 1f else ((t - CAPTION_AT) / CAPTION_MS).coerceIn(0f, 1f)
        if (capK > 0f) {
            val e = out(capK)
            captionPaint.color = DIM
            captionPaint.alpha = (255 * e).toInt()
            canvas.drawText(CAPTION, cx, captionBase + 6f * density * (1f - e), captionPaint)
        }

        // Progress: track at 860, fill 900-1220.
        val trackA = if (reduced) 1f else ((t - TRACK_AT) / TRACK_MS).coerceIn(0f, 1f)
        if (trackA > 0f) {
            val left = cx - progW / 2f
            trackPaint.alpha = (255 * trackA * 0.55f).toInt()
            canvas.drawRect(left, progY - progH / 2f, left + progW, progY + progH / 2f, trackPaint)
            val fillK = if (reduced) 1f else ((t - FILL_AT) / FILL_MS).coerceIn(0f, 1f)
            if (fillK > 0f) {
                fillPaint.alpha = (255 * trackA).toInt()
                canvas.drawRect(left, progY - progH / 2f, left + progW * fillK, progY + progH / 2f, fillPaint)
                fillPaint.alpha = 255
            }
        }
    }
}
