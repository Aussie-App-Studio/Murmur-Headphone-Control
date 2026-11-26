package com.murmur.headphonecontrol.ui.components

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.murmur.headphonecontrol.protocol.HeadphoneFinish
import com.murmur.headphonecontrol.protocol.HeadphoneFormFactor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Frameless OpenGL ES 3.0 studio turntable rendering the procedural WH-1000XM5 3D model
 * with transparent TextureView compositing, color-matched hardware finishes, and touch spin.
 */
@Composable
fun HeadphoneStage3D(
    finish: HeadphoneFinish,
    modeAccent: Color,
    isOffline: Boolean,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    formFactor: HeadphoneFormFactor = HeadphoneFormFactor.OVER_EAR
) {
    val controller = remember { StageController() }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(finish, formFactor, modeAccent, isOffline, isDarkTheme) {
        controller.updateTargets(finish, formFactor, modeAccent, isOffline, isDarkTheme)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> controller.setPaused(false)
                Lifecycle.Event.ON_PAUSE -> controller.setPaused(true)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.stopRenderer()
        }
    }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, dragAmount ->
                    controller.addDragDelta(dragAmount)
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        // Subtle floating studio floor shadow + mode aura reflection
        Canvas(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .height(32.dp)
        ) {
            val shadowBase = if (isDarkTheme) Color.Black else Color(0xFF101318)
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        shadowBase.copy(alpha = if (isOffline) 0.16f else 0.30f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.52f),
                    radius = size.width * 0.52f
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height)
            )
            if (!isOffline) {
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            modeAccent.copy(alpha = if (isDarkTheme) 0.18f else 0.12f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        radius = size.width * 0.44f
                    ),
                    topLeft = Offset(size.width * 0.1f, size.height * 0.08f),
                    size = Size(size.width * 0.8f, size.height * 0.84f)
                )
            }
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            controller.startRenderer(surface, width, height)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            controller.resize(width, height)
                        }

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            controller.stopRenderer()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }
}

private class StageController {
    private val stateLock = ReentrantLock()
    private var rendererThread: HeadphoneGlThread? = null

    private var targetFinish = HeadphoneFinish.OBSIDIAN_BLACK
    private var targetFormFactor = HeadphoneFormFactor.OVER_EAR
    private var targetAura = Color(0xFF39D2C0)
    private var targetOffline = true
    private var targetDark = true
    private var paused = false

    fun updateTargets(
        finish: HeadphoneFinish,
        formFactor: HeadphoneFormFactor,
        aura: Color,
        offline: Boolean,
        dark: Boolean
    ) {
        stateLock.withLock {
            targetFinish = finish
            targetFormFactor = formFactor
            targetAura = aura
            targetOffline = offline
            targetDark = dark
            rendererThread?.setTargets(finish, formFactor, aura, offline, dark)
        }
    }

    fun setPaused(isPaused: Boolean) {
        stateLock.withLock {
            paused = isPaused
            rendererThread?.setPaused(isPaused)
        }
    }

    fun addDragDelta(dxPx: Float) {
        rendererThread?.addDragImpulse(dxPx)
    }

    fun resize(w: Int, h: Int) {
        rendererThread?.resize(w, h)
    }

    fun startRenderer(surface: SurfaceTexture, w: Int, h: Int) {
        stopRenderer()
        stateLock.withLock {
            val t = HeadphoneGlThread(
                surfaceTexture = surface,
                initWidth = w,
                initHeight = h,
                initFinish = targetFinish,
                initFormFactor = targetFormFactor,
                initAura = targetAura,
                initOffline = targetOffline,
                initDark = targetDark,
                initPaused = paused
            )
            rendererThread = t
            t.start()
        }
    }

    fun stopRenderer() {
        val threadToJoin: HeadphoneGlThread? = stateLock.withLock {
            rendererThread.also { rendererThread = null }
        }
        threadToJoin?.requestStopAndJoin()
    }
}

private class HeadphoneGlThread(
    private val surfaceTexture: SurfaceTexture,
    initWidth: Int,
    initHeight: Int,
    initFinish: HeadphoneFinish,
    initFormFactor: HeadphoneFormFactor,
    initAura: Color,
    initOffline: Boolean,
    initDark: Boolean,
    initPaused: Boolean
) : Thread("MurmurHeadphoneGL") {

    private val lock = ReentrantLock()
    private val wakeCondition = lock.newCondition()
    @Volatile
    private var shouldStop = false
    private var paused = initPaused
    private var width = initWidth.coerceAtLeast(1)
    private var height = initHeight.coerceAtLeast(1)
    private var sizeChanged = true

    // Target colors (linear floats [r, g, b])
    private val targetShell = rgbLongToLinear(initFinish.shellRgb)
    private val targetCushion = rgbLongToLinear(initFinish.cushionRgb)
    private val targetMetal = rgbLongToLinear(initFinish.metalRgb)
    private val targetAura = colorToLinear(initAura)
    private var targetDim = if (initOffline) 0.56f else 1.0f
    private var targetSpinDegPerSec = if (initOffline) 4.5f else 16.0f
    private var targetDarkBg = if (initDark) 1.0f else 0.0f
    private var pendingDragImpulseDeg = 0f

    // Smoothed live colors & kinematics
    private val curShell = targetShell.copyOf()
    private val curCushion = targetCushion.copyOf()
    private val curMetal = targetMetal.copyOf()
    private val curAura = targetAura.copyOf()
    private var curDim = targetDim
    private var curSpin = targetSpinDegPerSec
    private var curDarkBg = targetDarkBg
    private var yawDeg = 28f
    private var dragVelocityDeg = 0f
    private var bobPhase = 0f
    private var activeFormFactor = initFormFactor
    private var pendingFormFactor = initFormFactor

    // EGL / GL handles
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var programId = 0
    private var vaoId = 0
    private var vboId = 0
    private var iboId = 0
    private var indexCount = 0

    // Uniform locations
    private var uMvp = -1
    private var uModel = -1
    private var uNormalMat = -1
    private var uShellColor = -1
    private var uCushionColor = -1
    private var uMetalColor = -1
    private var uAuraColor = -1
    private var uCamPos = -1
    private var uDim = -1
    private var uIsDark = -1

    fun setTargets(
        finish: HeadphoneFinish,
        formFactor: HeadphoneFormFactor,
        aura: Color,
        offline: Boolean,
        dark: Boolean
    ) {
        lock.withLock {
            pendingFormFactor = formFactor
            writeLinear(targetShell, finish.shellRgb)
            writeLinear(targetCushion, finish.cushionRgb)
            writeLinear(targetMetal, finish.metalRgb)
            val lAura = colorToLinear(aura)
            targetAura[0] = lAura[0]; targetAura[1] = lAura[1]; targetAura[2] = lAura[2]
            targetDim = if (offline) 0.56f else 1.0f
            targetSpinDegPerSec = if (offline) 4.5f else 16.0f
            targetDarkBg = if (dark) 1.0f else 0.0f
        }
    }

    fun setPaused(isPaused: Boolean) {
        lock.withLock {
            paused = isPaused
            wakeCondition.signalAll()
        }
    }

    fun resize(w: Int, h: Int) {
        lock.withLock {
            width = w.coerceAtLeast(1)
            height = h.coerceAtLeast(1)
            sizeChanged = true
            wakeCondition.signalAll()
        }
    }

    fun addDragImpulse(dxPx: Float) {
        lock.withLock {
            pendingDragImpulseDeg += dxPx * 0.42f
        }
    }

    fun requestStopAndJoin() {
        lock.withLock {
            shouldStop = true
            wakeCondition.signalAll()
        }
        runCatching { join(800) }
    }

    override fun run() {
        if (!initEgl()) {
            cleanupGl()
            return
        }
        if (!initScene()) {
            cleanupGl()
            return
        }

        val projMat = FloatArray(16)
        val viewMat = FloatArray(16)
        val modelMat = FloatArray(16)
        val mvMat = FloatArray(16)
        val mvpMat = FloatArray(16)
        val normalMat3 = FloatArray(9)

        val camX = 0f
        val camY = 0.22f
        val camZ = 3.15f
        Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, 0f, -0.01f, 0f, 0f, 1f, 0f)

        var lastTimeNs = System.nanoTime()

        while (true) {
            var localW: Int
            var localH: Int
            var localSizeChanged: Boolean
            var localDrag: Float
            var exitLoop = false
            lock.withLock {
                while (paused && !shouldStop) {
                    wakeCondition.await()
                    lastTimeNs = System.nanoTime()
                }
                if (shouldStop) {
                    exitLoop = true
                }
                localW = width
                localH = height
                localSizeChanged = sizeChanged
                sizeChanged = false
                localDrag = pendingDragImpulseDeg
                pendingDragImpulseDeg = 0f
            }
            if (exitLoop) break

            val nowNs = System.nanoTime()
            val dt = ((nowNs - lastTimeNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            lastTimeNs = nowNs

            if (localSizeChanged) {
                GLES30.glViewport(0, 0, localW, localH)
                val aspect = localW.toFloat() / localH.toFloat()
                Matrix.perspectiveM(projMat, 0, 38f, aspect, 0.5f, 12f)
            }

            // Smooth color/motion updates
            val colorRate = 1f - exp(-6f * dt)
            var reloadFormFactor: HeadphoneFormFactor? = null
            lock.withLock {
                if (pendingFormFactor != activeFormFactor) {
                    reloadFormFactor = pendingFormFactor
                }
                lerpVec3(curShell, targetShell, colorRate)
                lerpVec3(curCushion, targetCushion, colorRate)
                lerpVec3(curMetal, targetMetal, colorRate)
                lerpVec3(curAura, targetAura, colorRate)
                curDim += (targetDim - curDim) * colorRate
                curSpin += (targetSpinDegPerSec - curSpin) * colorRate
                curDarkBg += (targetDarkBg - curDarkBg) * colorRate
            }
            reloadFormFactor?.let { ff ->
                uploadMesh(ff)
                activeFormFactor = ff
            }

            // Apply finger spin impulse + smooth decay back to gentle turntable spin
            if (localDrag != 0f) {
                yawDeg += localDrag
                dragVelocityDeg = (localDrag / dt).coerceIn(-260f, 260f)
            }
            yawDeg = (yawDeg + (curSpin + dragVelocityDeg) * dt) % 360f
            dragVelocityDeg *= exp(-4.8f * dt)
            bobPhase += dt * 1.35f

            val bobY = sin(bobPhase) * 0.026f
            val pitchBreath = sin(bobPhase * 0.72f) * 2.4f - 4.0f
            val rollTilt = sin(bobPhase * 0.51f) * 1.8f

            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, 0f, bobY, 0f)
            Matrix.rotateM(modelMat, 0, pitchBreath, 1f, 0f, 0f)
            Matrix.rotateM(modelMat, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMat, 0, rollTilt, 0f, 0f, 1f)

            Matrix.multiplyMM(mvMat, 0, viewMat, 0, modelMat, 0)
            Matrix.multiplyMM(mvpMat, 0, projMat, 0, mvMat, 0)

            // Normal matrix = upper-left 3x3 of rigid-rotation model matrix
            normalMat3[0] = modelMat[0]; normalMat3[1] = modelMat[1]; normalMat3[2] = modelMat[2]
            normalMat3[3] = modelMat[4]; normalMat3[4] = modelMat[5]; normalMat3[5] = modelMat[6]
            normalMat3[6] = modelMat[8]; normalMat3[7] = modelMat[9]; normalMat3[8] = modelMat[10]

            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

            GLES30.glUseProgram(programId)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMat, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, modelMat, 0)
            GLES30.glUniformMatrix3fv(uNormalMat, 1, false, normalMat3, 0)
            GLES30.glUniform3fv(uShellColor, 1, curShell, 0)
            GLES30.glUniform3fv(uCushionColor, 1, curCushion, 0)
            GLES30.glUniform3fv(uMetalColor, 1, curMetal, 0)
            GLES30.glUniform3fv(uAuraColor, 1, curAura, 0)
            GLES30.glUniform3f(uCamPos, camX, camY, camZ)
            GLES30.glUniform1f(uDim, curDim)
            GLES30.glUniform1f(uIsDark, curDarkBg)

            GLES30.glBindVertexArray(vaoId)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
            GLES30.glBindVertexArray(0)

            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        cleanupGl()
    }

    private fun initEgl(): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
            Log.e(TAG, "eglGetDisplay failed")
            return false
        }
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            Log.e(TAG, "eglInitialize failed")
            return false
        }

        val config = chooseEglConfig(msaa = true) ?: chooseEglConfig(msaa = false)
        if (config == null) {
            Log.e(TAG, "No compatible transparent EGLConfig found")
            return false
        }

        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) {
            Log.e(TAG, "eglCreateContext failed: 0x${EGL14.eglGetError().toString(16)}")
            return false
        }

        val surfAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surfaceTexture, surfAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) {
            Log.e(TAG, "eglCreateWindowSurface failed: 0x${EGL14.eglGetError().toString(16)}")
            return false
        }

        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            Log.e(TAG, "eglMakeCurrent failed")
            return false
        }
        EGL14.eglSwapInterval(eglDisplay, 1)
        return true
    }

    private fun chooseEglConfig(msaa: Boolean): EGLConfig? {
        val attribs = if (msaa) {
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 24,
                EGL14.EGL_SAMPLE_BUFFERS, 1,
                EGL14.EGL_SAMPLES, 4,
                EGL14.EGL_NONE
            )
        } else {
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_NONE
            )
        }
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, num, 0) || num[0] <= 0) {
            return null
        }
        return configs[0]
    }

    private fun initScene(): Boolean {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        if (vs == 0 || fs == 0) return false

        programId = GLES30.glCreateProgram()
        GLES30.glAttachShader(programId, vs)
        GLES30.glAttachShader(programId, fs)
        GLES30.glLinkProgram(programId)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link error: ${GLES30.glGetProgramInfoLog(programId)}")
            return false
        }

        uMvp = GLES30.glGetUniformLocation(programId, "uMvp")
        uModel = GLES30.glGetUniformLocation(programId, "uModel")
        uNormalMat = GLES30.glGetUniformLocation(programId, "uNormalMat")
        uShellColor = GLES30.glGetUniformLocation(programId, "uShellColor")
        uCushionColor = GLES30.glGetUniformLocation(programId, "uCushionColor")
        uMetalColor = GLES30.glGetUniformLocation(programId, "uMetalColor")
        uAuraColor = GLES30.glGetUniformLocation(programId, "uAuraColor")
        uCamPos = GLES30.glGetUniformLocation(programId, "uCamPos")
        uDim = GLES30.glGetUniformLocation(programId, "uDim")
        uIsDark = GLES30.glGetUniformLocation(programId, "uIsDark")

        val vaos = IntArray(1)
        val buffers = IntArray(2)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(2, buffers, 0)
        vaoId = vaos[0]
        vboId = buffers[0]
        iboId = buffers[1]

        GLES30.glBindVertexArray(vaoId)
        uploadMesh(activeFormFactor)

        val stride = HeadphoneMeshBuilder.STRIDE_BYTES
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glBindVertexArray(0)

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glFrontFace(GLES30.GL_CCW)

        Log.d(TAG, "GLES30 initialized cleanly: formFactor=$activeFormFactor, tris=${indexCount / 3}")
        return true
    }

    private fun uploadMesh(formFactor: HeadphoneFormFactor) {
        val mesh = when (formFactor) {
            HeadphoneFormFactor.EARBUDS -> HeadphoneMeshBuilder.buildEarbudsMesh()
            HeadphoneFormFactor.OVER_EAR -> HeadphoneMeshBuilder.buildXm5Mesh()
        }
        indexCount = mesh.indexCount

        val vBuf = ByteBuffer.allocateDirect(mesh.vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(mesh.vertices)
        vBuf.position(0)

        val iBuf = ByteBuffer.allocateDirect(mesh.indices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
            .put(mesh.indices)
        iBuf.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile error ($type): ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun cleanupGl() {
        if (vaoId != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
        if (vboId != 0 || iboId != 0) GLES30.glDeleteBuffers(2, intArrayOf(vboId, iboId), 0)
        if (programId != 0) GLES30.glDeleteProgram(programId)
        vaoId = 0; vboId = 0; iboId = 0; programId = 0

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
    }

    companion object {
        private const val TAG = "Headphone3D"

        private fun rgbLongToLinear(argb: Long): FloatArray {
            val r = (((argb shr 16) and 0xFF) / 255f).toDouble().pow(2.2).toFloat()
            val g = (((argb shr 8) and 0xFF) / 255f).toDouble().pow(2.2).toFloat()
            val b = ((argb and 0xFF) / 255f).toDouble().pow(2.2).toFloat()
            return floatArrayOf(r, g, b)
        }

        private fun writeLinear(out: FloatArray, argb: Long) {
            out[0] = (((argb shr 16) and 0xFF) / 255f).toDouble().pow(2.2).toFloat()
            out[1] = (((argb shr 8) and 0xFF) / 255f).toDouble().pow(2.2).toFloat()
            out[2] = ((argb and 0xFF) / 255f).toDouble().pow(2.2).toFloat()
        }

        private fun colorToLinear(c: Color): FloatArray = floatArrayOf(
            c.red.toDouble().pow(2.2).toFloat(),
            c.green.toDouble().pow(2.2).toFloat(),
            c.blue.toDouble().pow(2.2).toFloat()
        )

        private fun lerpVec3(cur: FloatArray, dst: FloatArray, alpha: Float) {
            cur[0] += (dst[0] - cur[0]) * alpha
            cur[1] += (dst[1] - cur[1]) * alpha
            cur[2] += (dst[2] - cur[2]) * alpha
        }

        private const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNorm;
layout(location = 2) in float aMatId;

uniform mat4 uMvp;
uniform mat4 uModel;
uniform mat3 uNormalMat;

out vec3 vWorldPos;
out vec3 vNormal;
out float vMatId;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(uNormalMat * aNorm);
    vMatId = aMatId;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

        private const val FRAGMENT_SHADER = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in float vMatId;

uniform vec3 uShellColor;
uniform vec3 uCushionColor;
uniform vec3 uMetalColor;
uniform vec3 uAuraColor;
uniform vec3 uCamPos;
uniform float uDim;
uniform float uIsDark;

out vec4 fragColor;

const float PI = 3.14159265;

float distributionGGX(vec3 N, vec3 H, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float NdotH = max(dot(N, H), 0.0);
    float denom = (NdotH * NdotH * (a2 - 1.0) + 1.0);
    return a2 / max(PI * denom * denom, 0.0001);
}

float geometrySchlickGGX(float NdotV, float roughness) {
    float r = (roughness + 1.0);
    float k = (r * r) / 8.0;
    return NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
}

float geometrySmith(vec3 N, vec3 V, vec3 L, float roughness) {
    float ggx2 = geometrySchlickGGX(max(dot(N, V), 0.0), roughness);
    float ggx1 = geometrySchlickGGX(max(dot(N, L), 0.0), roughness);
    return ggx1 * ggx2;
}

vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

vec3 evalLight(vec3 N, vec3 V, vec3 L, vec3 radiance, vec3 albedo, float metallic, float roughness, vec3 F0) {
    vec3 H = normalize(V + L);
    float NdotL = max(dot(N, L), 0.0);
    float NdotV = max(dot(N, V), 0.001);
    float NDF = distributionGGX(N, H, roughness);
    float G = geometrySmith(N, V, L, roughness);
    vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);

    vec3 spec = (NDF * G * F) / max(4.0 * NdotV * NdotL, 0.001);
    vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
    return (kD * albedo / PI + spec) * radiance * NdotL;
}

vec3 acesToneMap(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vWorldPos);

    vec3 albedo = uShellColor;
    float roughness = 0.44;
    float metallic = 0.04;

    if (vMatId > 2.5) {
        // Inner dark acoustic scrim
        albedo = vec3(0.014, 0.015, 0.018);
        roughness = 0.88;
        metallic = 0.0;
    } else if (vMatId > 1.5) {
        // Satin brushed metallic slider & accents
        albedo = uMetalColor;
        roughness = 0.24;
        metallic = 0.84;
    } else if (vMatId > 0.5) {
        // Plush leatherette cushion
        albedo = uCushionColor;
        roughness = 0.56;
        metallic = 0.02;
    }

    vec3 F0 = mix(vec3(0.045), albedo, metallic);

    // 1. Key warm studio softbox upper-front-left
    vec3 keyL = normalize(vec3(-0.62, 0.78, 0.72));
    vec3 keyRad = vec3(2.85, 2.75, 2.65) * mix(0.85, 1.0, uIsDark);

    // 2. Cool fill studio light opposite side
    vec3 fillL = normalize(vec3(0.85, 0.25, 0.55));
    vec3 fillRad = vec3(0.85, 0.96, 1.15);

    // 3. Crisp overhead/back studio rim light so dark obsidian edges pop cleanly
    vec3 rimL = normalize(vec3(0.18, 0.55, -0.82));
    vec3 rimRad = vec3(1.65, 1.78, 2.05) * mix(0.65, 1.15, uIsDark);

    vec3 Lo = vec3(0.0);
    Lo += evalLight(N, V, keyL, keyRad, albedo, metallic, roughness, F0);
    Lo += evalLight(N, V, fillL, fillRad, albedo, metallic, roughness, F0);
    Lo += evalLight(N, V, rimL, rimRad, albedo, metallic, roughness, F0);

    // Hemisphere ambient gradient + subtle mode-colored upward bounce from studio floor
    float hemi = N.y * 0.5 + 0.5;
    vec3 skyAmb = mix(vec3(0.14, 0.16, 0.20), vec3(0.24, 0.26, 0.29), 1.0 - uIsDark);
    vec3 groundBounce = mix(vec3(0.04, 0.04, 0.05), uAuraColor * 0.36, clamp((uDim - 0.56) * 2.27, 0.0, 1.0));
    vec3 ambient = albedo * mix(groundBounce, skyAmb, hemi) * 0.72;

    // Subtle soft Fresnel edge sheen along grazing silhouette
    float rimFresnel = pow(1.0 - max(dot(N, V), 0.0), 3.6);
    vec3 sheenColor = mix(vec3(0.55, 0.62, 0.72), mix(vec3(0.65, 0.72, 0.80), uAuraColor, 0.35), clamp((uDim - 0.56) * 2.27, 0.0, 1.0));
    vec3 rimGlow = sheenColor * rimFresnel * mix(0.20, 0.42, uIsDark);

    vec3 hdr = (ambient + Lo + rimGlow) * uDim;
    vec3 ldr = pow(acesToneMap(hdr), vec3(1.0 / 2.2));
    fragColor = vec4(ldr, 1.0);
}
"""
    }
}
