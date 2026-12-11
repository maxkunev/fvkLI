package io.github.maxkunev.fvkli.ui.player

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.view.TextureView
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import io.github.maxkunev.fvkli.core.util.CoverGlowPalette
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun PlayerSmokeLayer(
    trackId: String,
    palette: CoverGlowPalette,
    prevPalette: CoverGlowPalette? = null,
    nextPalette: CoverGlowPalette? = null,
    isPlaying: Boolean,
    playbackSpeed: Float = 1f,
    verticalSwipe: Boolean = false,
    showMesh: Boolean = true,
    showParticles: Boolean = true,
    coverCenterProvider: () -> Offset,
    coverHalfSizeProvider: () -> Float,
    beatProvider: () -> Float,
    swipeProgressProvider: () -> Float = { 0f },
    visibilityProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val state = remember { LiquidMeshRenderState() }

    SideEffect {
        state.trackId = trackId
        state.palette = palette
        state.prevPalette = prevPalette
        state.nextPalette = nextPalette
        state.isPlaying = isPlaying
        state.playbackSpeed = playbackSpeed
        state.verticalSwipe = verticalSwipe
        state.showMesh = showMesh
        state.showParticles = showParticles
        state.coverCenterProvider = coverCenterProvider
        state.coverHalfSizeProvider = coverHalfSizeProvider
        state.beatProvider = beatProvider
        state.swipeProgressProvider = swipeProgressProvider
        state.visibilityProvider = visibilityProvider
    }

    val controller = remember { LiquidMeshTextureController(state) }

    DisposableEffect(controller) {
        onDispose {
            controller.stop()
        }
    }

    AndroidView(
        factory = { context ->
            object : TextureView(context) {
                override fun onWindowVisibilityChanged(visibility: Int) {
                    super.onWindowVisibilityChanged(visibility)
                    state.windowVisible = (visibility == View.VISIBLE)
                }
            }.apply {
                isOpaque = false
                surfaceTextureListener = controller
            }
        },
        modifier = modifier
    )
}

private class LiquidMeshRenderState {
    @Volatile var trackId: String = ""
    @Volatile var palette: CoverGlowPalette = CoverGlowPalette.NeutralWhite
    @Volatile var prevPalette: CoverGlowPalette? = null
    @Volatile var nextPalette: CoverGlowPalette? = null
    @Volatile var isPlaying: Boolean = false
    @Volatile var playbackSpeed: Float = 1f
    @Volatile var verticalSwipe: Boolean = false
    @Volatile var showMesh: Boolean = true
    @Volatile var showParticles: Boolean = true
    @Volatile var windowVisible: Boolean = true
    @Volatile var coverCenterProvider: () -> Offset = { Offset.Zero }
    @Volatile var coverHalfSizeProvider: () -> Float = { 0f }
    @Volatile var beatProvider: () -> Float = { 0f }
    @Volatile var swipeProgressProvider: () -> Float = { 0f }
    @Volatile var visibilityProvider: () -> Float = { 1f }
}

private class LiquidMeshTextureController(
    private val state: LiquidMeshRenderState
) : TextureView.SurfaceTextureListener {

    private var thread: LiquidMeshRenderThread? = null

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stop()
        thread = LiquidMeshRenderThread(surface, width, height, state).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        thread?.requestResize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stop()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    fun stop() {
        val current = thread ?: return
        thread = null
        current.requestStop()
        current.interrupt()
        runCatching { current.join(400L) }
    }
}

private class DustParticle(
    val colIndex: Int,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var sizeNorm: Float,
    var baseAlpha: Float,
    var tint: Float,
    var phase: Float,
    var depth: Float
)

private class LiquidMeshRenderThread(
    private val surfaceTexture: SurfaceTexture,
    initialWidth: Int,
    initialHeight: Int,
    private val state: LiquidMeshRenderState
) : Thread("FvkLiquidMeshThread") {

    @Volatile private var running = true
    @Volatile private var pendingWidth = initialWidth
    @Volatile private var pendingHeight = initialHeight
    @Volatile private var sizeDirty = false

    private var viewWidth = initialWidth
    private var viewHeight = initialHeight

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private lateinit var meshProgram: GlProgram
    private lateinit var particleProgram: GlProgram

    private var quadVbo = 0
    private var quadEbo = 0
    private var particleVbo = 0

    private val particleFloats = FloatArray(PARTICLE_COUNT * FLOATS_PER_PARTICLE)
    private val particleBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(PARTICLE_COUNT * FLOATS_PER_PARTICLE * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val random = Random(System.nanoTime())
    private val particles = Array(PARTICLE_COUNT) { idx -> spawnParticle(idx) }

    private val curColors = Array(4) { i ->
        val c = CoverGlowPalette.NeutralWhite.meshColors[i]
        floatArrayOf(c.red, c.green, c.blue)
    }
    private var curIsWhite = 1f

    private var activeTrackId = ""
    private var targetSeed = 0f
    private var curSeed = 0f

    private var curSwipeShiftX = 0f
    private var curSwipeShiftY = 0f

    private var meshPhase = 0f
    private var particleClock = 0f
    private var smoothBeat = 0f
    private var beatSurge = 0f
    private var prevBeat = 0f
    private var playEnergy = 0f
    private var clearedHiddenFrame = false

    fun requestResize(width: Int, height: Int) {
        pendingWidth = width
        pendingHeight = height
        sizeDirty = true
    }

    fun requestStop() {
        running = false
    }

    override fun run() {
        if (!initEgl()) return
        try {
            if (!initGl()) return
            loop()
        } catch (_: Throwable) {
            // Защита от нестандартных GPU-драйверов
        } finally {
            releaseGl()
            releaseEgl()
        }
    }

    private fun loop() {
        var lastNanos = System.nanoTime()
        while (running) {
            val frameStartNs = System.nanoTime()
            val dt = ((frameStartNs - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.04f)
            lastNanos = frameStartNs

            if (!state.windowVisible) {
                sleepQuietly(60L)
                lastNanos = System.nanoTime()
                continue
            }

            if (sizeDirty) {
                sizeDirty = false
                val w = pendingWidth
                val h = pendingHeight
                if (w > 0 && h > 0) {
                    viewWidth = w
                    viewHeight = h
                }
            }

            val vis = state.visibilityProvider().coerceIn(0f, 1f)
            val drawMesh = state.showMesh
            val drawParticles = state.showParticles

            if (vis <= 0.002f || (!drawMesh && !drawParticles)) {
                if (!clearedHiddenFrame) {
                    clearSurfaceTransparent()
                    EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                    clearedHiddenFrame = true
                }
                sleepQuietly(40L)
                lastNanos = System.nanoTime()
                continue
            }
            clearedHiddenFrame = false

            updateTrackSeed()
            updateState(dt)
            if (drawParticles) {
                updateParticles(dt)
            }
            renderFrame(vis, drawMesh, drawParticles)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)

            val elapsedMs = (System.nanoTime() - frameStartNs) / 1_000_000L
            val sleepMs = 16L - elapsedMs
            if (sleepMs > 1L) {
                sleepQuietly(sleepMs)
            }
        }
    }

    private fun updateTrackSeed() {
        val incoming = state.trackId
        if (incoming == activeTrackId) return
        val firstInit = activeTrackId.isEmpty()
        activeTrackId = incoming

        var h = incoming.hashCode()
        h = h xor (h ushr 16)
        h *= 0x45d9f3b
        h = h xor (h ushr 16)
        val norm = ((h and 0xFFFF) / 65535f) * (2f * PI.toFloat())
        targetSeed = norm
        if (firstInit) {
            curSeed = norm
        }
    }

    private fun updateState(dt: Float) {
        val pal = state.palette
        val rawSwipe = state.swipeProgressProvider().coerceIn(-1f, 1f)
        val neighborPal = when {
            rawSwipe < -0.001f -> state.nextPalette
            rawSwipe > 0.001f -> state.prevPalette
            else -> null
        }
        val swipeBlend = if (neighborPal != null) {
            smoothstep(0f, 1f, abs(rawSwipe))
        } else {
            0f
        }

        val colorRate = if (swipeBlend > 0.005f) 18f else 2.8f
        val colorK = (dt * colorRate).coerceIn(0f, 1f)

        val baseColors = pal.meshColors
        val nextColors = neighborPal?.meshColors
        for (i in 0 until 4) {
            val baseC: Color = baseColors.getOrElse(i) { pal.color }
            val tR: Float
            val tG: Float
            val tB: Float
            if (neighborPal != null && nextColors != null && swipeBlend > 0.001f) {
                val nextC: Color = nextColors.getOrElse(i) { neighborPal.color }
                tR = baseC.red + (nextC.red - baseC.red) * swipeBlend
                tG = baseC.green + (nextC.green - baseC.green) * swipeBlend
                tB = baseC.blue + (nextC.blue - baseC.blue) * swipeBlend
            } else {
                tR = baseC.red
                tG = baseC.green
                tB = baseC.blue
            }
            curColors[i][0] += (tR - curColors[i][0]) * colorK
            curColors[i][1] += (tG - curColors[i][1]) * colorK
            curColors[i][2] += (tB - curColors[i][2]) * colorK
        }

        val baseWhite = if (pal.isNeutralWhite) 1f else 0f
        val targetWhite = if (neighborPal != null && swipeBlend > 0.001f) {
            val nextWhite = if (neighborPal.isNeutralWhite) 1f else 0f
            baseWhite + (nextWhite - baseWhite) * swipeBlend
        } else {
            baseWhite
        }
        curIsWhite += (targetWhite - curIsWhite) * colorK
        curSeed += (targetSeed - curSeed) * (dt * 0.9f).coerceIn(0f, 1f)

        val targetShiftX = if (!state.verticalSwipe) rawSwipe * 0.16f else 0f
        val targetShiftY = if (state.verticalSwipe) -rawSwipe * 0.16f else 0f
        val shiftRate = if (abs(rawSwipe) > 0.005f) 14f else 3.2f
        val shiftK = (dt * shiftRate).coerceIn(0f, 1f)
        curSwipeShiftX += (targetShiftX - curSwipeShiftX) * shiftK
        curSwipeShiftY += (targetShiftY - curSwipeShiftY) * shiftK

        val playing = state.isPlaying
        val targetPlay = if (playing) 1f else 0f
        playEnergy += (targetPlay - playEnergy) * (dt * if (playing) 3.2f else 2.2f).coerceIn(0f, 1f)

        if (playing) {
            val rawBeat = state.beatProvider().coerceIn(0f, 1f)
            val rise = (rawBeat - prevBeat).coerceAtLeast(0f)
            prevBeat = rawBeat

            val beatRate = if (rawBeat > smoothBeat) 9.0f else 3.4f
            smoothBeat += (rawBeat - smoothBeat) * (dt * beatRate).coerceIn(0f, 1f)

            if (rise > 0.045f) {
                beatSurge = min(1f, beatSurge + rise * 2.4f)
            }
            beatSurge *= (1f - dt * 4.2f).coerceIn(0.75f, 0.99f)
        } else {
            smoothBeat *= (1f - dt * 3.5f).coerceIn(0.80f, 0.99f)
            beatSurge *= (1f - dt * 4.5f).coerceIn(0.75f, 0.99f)
            prevBeat = 0f
        }

        val speedScale = state.playbackSpeed.coerceIn(0.60f, 1.55f)
        val idleFlow = 0.08f
        val activeFlow = (0.34f + 0.56f * smoothBeat + 0.34f * beatSurge) * (0.75f + 0.25f * speedScale)
        meshPhase += dt * (idleFlow + (activeFlow - idleFlow) * playEnergy)
        particleClock += dt * (0.35f + 0.65f * playEnergy)
    }

    private fun spawnParticle(index: Int): DustParticle {
        val col = index % GRID_COLS
        val row = index / GRID_COLS
        val cellW = 2f / GRID_COLS
        val cellH = 2f / GRID_ROWS

        val x = (-1f + (col + 0.12f + random.nextFloat() * 0.76f) * cellW).coerceIn(-0.98f, 0.98f)
        val y = (-1f + (row + 0.12f + random.nextFloat() * 0.76f) * cellH).coerceIn(-0.98f, 0.98f)

        val tier = random.nextFloat()
        val depth = 0.35f + random.nextFloat() * 0.65f
        val sizeNorm: Float
        val baseAlpha: Float
        when {
            tier < 0.56f -> {
                sizeNorm = 0.0046f + random.nextFloat() * 0.0034f
                baseAlpha = 0.30f + random.nextFloat() * 0.32f
            }
            tier < 0.84f -> {
                sizeNorm = 0.0082f + random.nextFloat() * 0.0045f
                baseAlpha = 0.22f + random.nextFloat() * 0.24f
            }
            else -> {
                sizeNorm = 0.015f + random.nextFloat() * 0.010f
                baseAlpha = 0.11f + random.nextFloat() * 0.13f
            }
        }

        return DustParticle(
            colIndex = col,
            x = x,
            y = y,
            vx = (random.nextFloat() - 0.5f) * 0.036f * depth,
            vy = (0.038f + random.nextFloat() * 0.068f) * depth,
            sizeNorm = sizeNorm,
            baseAlpha = baseAlpha,
            tint = random.nextFloat(),
            phase = random.nextFloat() * (2f * PI.toFloat()),
            depth = depth
        )
    }

    private fun updateParticles(dt: Float) {
        val minDim = min(max(viewWidth, 1), max(viewHeight, 1)).toFloat()
        val cellW = 2f / GRID_COLS
        val motionScale = 0.16f + 0.84f * playEnergy
        val surgeBoost = 1f + beatSurge * 2.3f + smoothBeat * 0.60f
        val visibilityScale = 0.36f + 0.64f * playEnergy

        var idx = 0
        for (p in particles) {
            val driftX = sin(particleClock * 0.72f + p.phase) * 0.020f * p.depth
            p.x += (p.vx + driftX) * dt * motionScale * (1f + beatSurge * 0.75f)
            p.y += p.vy * dt * motionScale * surgeBoost

            if (p.y > 1.08f) {
                p.y = -1.06f - random.nextFloat() * 0.08f
                p.x = (-1f + (p.colIndex + 0.08f + random.nextFloat() * 0.84f) * cellW)
                    .coerceIn(-0.98f, 0.98f)
            }
            if (p.x < -1.06f) p.x = 1.04f
            if (p.x > 1.06f) p.x = -1.04f

            val fadeY = smoothstep(-1.05f, -0.78f, p.y) * (1f - smoothstep(0.78f, 1.05f, p.y))
            val fadeX = smoothstep(-1.05f, -0.88f, p.x) * (1f - smoothstep(0.88f, 1.05f, p.x))
            val twinkle = 0.68f + 0.32f * sin(particleClock * 1.55f + p.phase)
            val beatSparkle = 1f + (beatSurge * 0.55f + smoothBeat * 0.22f) * p.depth
            val alpha = (p.baseAlpha * fadeX * fadeY * twinkle * beatSparkle * visibilityScale)
                .coerceIn(0f, 0.82f)

            val sizePx = (p.sizeNorm * minDim * (1f + beatSurge * 0.22f * p.depth))
                .coerceIn(3.5f, 32f)

            particleFloats[idx++] = p.x
            particleFloats[idx++] = p.y
            particleFloats[idx++] = sizePx
            particleFloats[idx++] = alpha
            particleFloats[idx++] = p.tint
        }

        particleBuffer.clear()
        particleBuffer.put(particleFloats)
        particleBuffer.flip()
    }

    private fun renderFrame(vis: Float, drawMesh: Boolean, drawParticles: Boolean) {
        val w = max(viewWidth, 1)
        val h = max(viewHeight, 1)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        // 1. Живой свет Liquid Mesh
        if (drawMesh) {
            val rawCenter = state.coverCenterProvider()
            val cx = if (rawCenter != Offset.Zero) rawCenter.x else w * 0.5f
            val cy = if (rawCenter != Offset.Zero) rawCenter.y else h * 0.36f
            val rawHalf = state.coverHalfSizeProvider()
            val halfPx = if (rawHalf > 1f) rawHalf else w * 0.42f

            val centerU = cx / w.toFloat()
            val centerV = 1f - (cy / h.toFloat())
            val halfU = halfPx / w.toFloat()
            val halfV = halfPx / h.toFloat()
            val beatEnergy = (smoothBeat * 0.72f + beatSurge * 0.28f).coerceIn(0f, 1f)

            meshProgram.bind()
            GLES30.glUniform2f(meshProgram.uniform("uResolution"), w.toFloat(), h.toFloat())
            GLES30.glUniform2f(meshProgram.uniform("uCoverCenter"), centerU, centerV)
            GLES30.glUniform2f(meshProgram.uniform("uCoverHalfUv"), halfU, halfV)
            GLES30.glUniform2f(meshProgram.uniform("uSwipeShift"), curSwipeShiftX, curSwipeShiftY)
            GLES30.glUniform1f(meshProgram.uniform("uPhase"), meshPhase)
            GLES30.glUniform1f(meshProgram.uniform("uSeed"), curSeed)
            GLES30.glUniform1f(meshProgram.uniform("uBeat"), beatEnergy)
            GLES30.glUniform1f(meshProgram.uniform("uPlayEnergy"), playEnergy)
            GLES30.glUniform1f(meshProgram.uniform("uVis"), vis)
            GLES30.glUniform1f(meshProgram.uniform("uIsWhite"), curIsWhite)
            GLES30.glUniform3f(meshProgram.uniform("uColor0"), curColors[0][0], curColors[0][1], curColors[0][2])
            GLES30.glUniform3f(meshProgram.uniform("uColor1"), curColors[1][0], curColors[1][1], curColors[1][2])
            GLES30.glUniform3f(meshProgram.uniform("uColor2"), curColors[2][0], curColors[2][1], curColors[2][2])
            GLES30.glUniform3f(meshProgram.uniform("uColor3"), curColors[3][0], curColors[3][1], curColors[3][2])

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, quadEbo)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, 6, GLES30.GL_UNSIGNED_SHORT, 0)
        }

        // 2. Микрочастицы (рисуются только при включённом showParticles)
        if (drawParticles) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

            particleProgram.bind()
            GLES30.glUniform3f(particleProgram.uniform("uColorA"), curColors[0][0], curColors[0][1], curColors[0][2])
            GLES30.glUniform3f(particleProgram.uniform("uColorB"), curColors[3][0], curColors[3][1], curColors[3][2])
            GLES30.glUniform1f(particleProgram.uniform("uVis"), vis)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVbo)
            GLES30.glBufferSubData(
                GLES30.GL_ARRAY_BUFFER,
                0,
                PARTICLE_COUNT * FLOATS_PER_PARTICLE * 4,
                particleBuffer
            )

            val stride = FLOATS_PER_PARTICLE * 4
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, stride, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 8)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 12)
            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, 16)

            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, PARTICLE_COUNT)

            GLES30.glDisableVertexAttribArray(1)
            GLES30.glDisableVertexAttribArray(2)
            GLES30.glDisableVertexAttribArray(3)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    private fun clearSurfaceTransparent() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, max(viewWidth, 1), max(viewHeight, 1))
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    private fun initEgl(): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

        val configAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
            numConfigs[0] <= 0 || configs[0] == null
        ) {
            return false
        }

        val ctxAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surfaceTexture, surfaceAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false

        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false
        EGL14.eglSwapInterval(eglDisplay, 1)
        return true
    }

    private fun initGl(): Boolean {
        meshProgram = GlProgram.create(MESH_VERTEX_SHADER, MESH_FRAGMENT_SHADER) ?: return false
        particleProgram = GlProgram.create(PARTICLE_VERTEX_SHADER, PARTICLE_FRAGMENT_SHADER) ?: return false

        val quadVertices = floatArrayOf(-1f, -1f, -1f, 1f, 1f, 1f, 1f, -1f)
        val quadIndices = shortArrayOf(0, 1, 2, 0, 2, 3)

        val vBuf: FloatBuffer = ByteBuffer.allocateDirect(quadVertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(quadVertices)
            .apply { position(0) }

        val iBuf: ShortBuffer = ByteBuffer.allocateDirect(quadIndices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .put(quadIndices)
            .apply { position(0) }

        val buffers = IntArray(3)
        GLES30.glGenBuffers(3, buffers, 0)
        quadVbo = buffers[0]
        quadEbo = buffers[1]
        particleVbo = buffers[2]

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadVertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, quadEbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, quadIndices.size * 2, iBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            PARTICLE_COUNT * FLOATS_PER_PARTICLE * 4,
            null,
            GLES30.GL_DYNAMIC_DRAW
        )
        return true
    }

    private fun releaseGl() {
        if (quadVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
        if (quadEbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(quadEbo), 0)
        if (particleVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(particleVbo), 0)
        quadVbo = 0
        quadEbo = 0
        particleVbo = 0
        if (::meshProgram.isInitialized) meshProgram.release()
        if (::particleProgram.isInitialized) particleProgram.release()
    }

    private fun releaseEgl() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                eglDisplay,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT
            )
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
            }
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun sleepQuietly(ms: Long) {
        try {
            sleep(ms)
        } catch (_: InterruptedException) {
            // ignore
        }
    }

    private class GlProgram(val id: Int) {
        private val cache = HashMap<String, Int>()

        fun bind() = GLES30.glUseProgram(id)

        fun uniform(name: String): Int = cache.getOrPut(name) {
            GLES30.glGetUniformLocation(id, name)
        }

        fun release() = GLES30.glDeleteProgram(id)

        companion object {
            fun create(vertexSource: String, fragmentSource: String): GlProgram? {
                val vert = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource) ?: return null
                val frag = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
                if (frag == null) {
                    GLES30.glDeleteShader(vert)
                    return null
                }
                val program = GLES30.glCreateProgram()
                GLES30.glAttachShader(program, vert)
                GLES30.glAttachShader(program, frag)
                GLES30.glLinkProgram(program)
                GLES30.glDeleteShader(vert)
                GLES30.glDeleteShader(frag)

                val status = IntArray(1)
                GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
                if (status[0] == 0) {
                    GLES30.glDeleteProgram(program)
                    return null
                }
                return GlProgram(program)
            }
        }
    }

    companion object {
        private const val EGL_OPENGL_ES3_BIT = 0x0040
        private const val GRID_COLS = 7
        private const val GRID_ROWS = 12
        private const val PARTICLE_COUNT = GRID_COLS * GRID_ROWS
        private const val FLOATS_PER_PARTICLE = 5

        private fun compileShader(type: Int, source: String): Int? {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, source)
            GLES30.glCompileShader(shader)
            val status = IntArray(1)
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                GLES30.glDeleteShader(shader)
                return null
            }
            return shader
        }

        private const val MESH_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPosition;
out vec2 vUv;
void main() {
    vUv = aPosition * 0.5 + 0.5;
    gl_Position = vec4(aPosition, 0.0, 1.0);
}
"""

        private const val MESH_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform vec2 uResolution;
uniform vec2 uCoverCenter;
uniform vec2 uCoverHalfUv;
uniform vec2 uSwipeShift;
uniform float uPhase;
uniform float uSeed;
uniform float uBeat;
uniform float uPlayEnergy;
uniform float uVis;
uniform float uIsWhite;
uniform vec3 uColor0;
uniform vec3 uColor1;
uniform vec3 uColor2;
uniform vec3 uColor3;

void main() {
    float aspectY = uResolution.y / max(uResolution.x, 1.0);
    vec2 p = (vUv - 0.5) * vec2(1.0, aspectY) - uSwipeShift;

    float t = uPhase;
    float s = uSeed;

    vec2 w = p;
    w.x += 0.17 * sin(p.y * 2.2 + t * 0.52 + s) + 0.09 * cos(p.x * 3.0 - t * 0.39 + s * 1.7);
    w.y += 0.19 * cos(p.x * 2.4 - t * 0.45 + s * 1.3) + 0.10 * sin(p.y * 2.6 + t * 0.34 - s);

    vec2 q = w;
    q.x += 0.09 * sin(w.y * 3.1 - t * 0.31 + s * 0.6);
    q.y += 0.10 * cos(w.x * 2.9 + t * 0.28 - s * 0.9);

    vec2 c0 = vec2( 0.34 * sin(t * 0.41 + s),         0.52 * cos(t * 0.33 + s * 1.2) + 0.14);
    vec2 c1 = vec2( 0.38 * cos(t * 0.36 - s * 0.8),  -0.58 * sin(t * 0.28 + s * 0.5) - 0.18);
    vec2 c2 = vec2(-0.36 * sin(t * 0.46 + s * 2.1),   0.54 * sin(t * 0.34 - s * 1.4) + 0.04);
    vec2 c3 = vec2( 0.30 * cos(t * 0.30 + s * 2.7),  -0.46 * cos(t * 0.42 + s * 0.9) + 0.26);

    float beatSpread = 1.0 + 0.16 * uBeat;
    float w0 = exp(-dot(q - c0, q - c0) / (0.34 * beatSpread));
    float w1 = exp(-dot(q - c1, q - c1) / 0.52);
    float w2 = exp(-dot(q - c2, q - c2) / (0.36 * beatSpread));
    float w3 = exp(-dot(q - c3, q - c3) / (0.28 * beatSpread));

    float wDark = 0.82;
    vec3 deepBase = uColor1 * 0.26;

    float wSum = w0 + w1 + w2 + w3 + wDark;
    vec3 col = (uColor0 * w0 + uColor1 * w1 + uColor2 * w2 + uColor3 * w3 + deepBase * wDark) / wSum;

    float ribbon = smoothstep(0.35, 0.92, (w0 + w3) / max(wSum, 0.001));
    col += uColor3 * ribbon * (0.07 + 0.13 * uBeat) * mix(1.0, 0.45, uIsWhite);

    vec2 coverDelta = (vUv - uCoverCenter) / max(uCoverHalfUv, vec2(0.001));
    float coverDist = length(coverDelta * vec2(0.84, 0.72));
    float aura = exp(-coverDist * coverDist * 0.50);
    col += mix(uColor0, uColor3, 0.36) * aura * (0.04 + 0.22 * uBeat) * mix(1.0, 0.50, uIsWhite);

    float vig = 1.0 - smoothstep(0.42, 1.32, length((vUv - vec2(0.5, 0.56)) * vec2(1.0, 0.86))) * 0.34;
    float bottomShade = mix(0.32, 1.0, smoothstep(0.0, 0.46, vUv.y));
    float topShade = mix(0.60, 1.0, smoothstep(1.0, 0.80, vUv.y));
    float playDim = mix(0.76, 1.0, uPlayEnergy);
    col *= vig * bottomShade * topShade * playDim;

    col = (col / (col + vec3(0.86))) * 1.18;

    float r1 = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    float r2 = fract(sin(dot(gl_FragCoord.xy + vec2(1.7, 3.1), vec2(39.346, 11.135))) * 43758.5453);
    col += (r1 - r2) / 255.0;
    col = clamp(col, vec3(0.0), vec3(1.0));

    float alpha = 0.96 * uVis;
    fragColor = vec4(col * alpha, alpha);
}
"""

        private const val PARTICLE_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
layout(location = 1) in float aSize;
layout(location = 2) in float aAlpha;
layout(location = 3) in float aTint;
out float vAlpha;
out float vTint;
out float vSoft;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    gl_PointSize = aSize;
    vAlpha = aAlpha;
    vTint = aTint;
    vSoft = smoothstep(7.0, 17.0, aSize);
}
"""

        private const val PARTICLE_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in float vAlpha;
in float vTint;
in float vSoft;
out vec4 fragColor;
uniform vec3 uColorA;
uniform vec3 uColorB;
uniform float uVis;
void main() {
    vec2 d = gl_PointCoord - vec2(0.5);
    float r2 = dot(d, d) * 4.0;
    if (r2 >= 1.0) discard;

    float speck = exp(-r2 * 4.8) * 0.82 + pow(1.0 - r2, 2.2) * 0.35;
    float bokeh = pow(1.0 - r2, 1.8) * 0.78;
    float falloff = clamp(mix(speck, bokeh, vSoft), 0.0, 1.0);

    vec3 tint = mix(uColorA, uColorB, vTint);
    vec3 rgb = mix(tint, vec3(1.0), mix(0.80, 0.56, vSoft));
    float a = clamp(falloff * vAlpha * uVis, 0.0, 1.0);
    fragColor = vec4(rgb * a, a);
}
"""
    }
}