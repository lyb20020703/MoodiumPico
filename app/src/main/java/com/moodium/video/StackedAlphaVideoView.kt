package com.moodium.video

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Plays clips made by tools/stack-alpha: premultiplied color in the top 2/3 of the frame,
 * alpha in the bottom 1/3. The result composites over whatever is behind this view.
 */
@SuppressLint("ViewConstructor")
class StackedAlphaVideoView(
    context: Context,
    private val assetPath: String,
    private val autoPlay: Boolean = true,
) : TextureView(context), TextureView.SurfaceTextureListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var renderer: AlphaRenderer? = null
    private var resumeMillis = 0L
    private var seekStartedAt = -1L
    private var released = false

    var onCompleted: (() -> Unit)? = null

    /** Called once the clip can be played or scrubbed. */
    var onPrepared: (() -> Unit)? = null

    var isPrepared: Boolean = false
        private set

    val isSeeking: Boolean
        get() = seekStartedAt >= 0 && SystemClock.uptimeMillis() - seekStartedAt < SEEK_TIMEOUT_MS

    val isPlaying: Boolean
        get() = isPrepared && player?.isPlaying == true

    val positionMillis: Long
        get() = if (isPrepared) player?.currentPosition?.toLong() ?: 0L else 0L

    val durationMillis: Long
        get() = if (isPrepared) player?.duration?.toLong()?.coerceAtLeast(0L) ?: 0L else 0L

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun play() {
        if (isPrepared) player?.start()
    }

    fun pause() {
        if (isPlaying) player?.pause()
    }

    fun seekToMillis(millis: Long) {
        if (!isPrepared) return
        seekStartedAt = SystemClock.uptimeMillis()
        player?.seekTo(millis, MediaPlayer.SEEK_CLOSEST)
    }

    fun release() {
        if (released) return
        released = true
        releasePlayer()
        renderer?.quit()
        renderer = null
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (released) return
        renderer = AlphaRenderer(surface, width, height) { videoSurface ->
            mainHandler.post { startPlayer(videoSurface) }
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderer?.resize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (isPrepared) resumeMillis = positionMillis
        releasePlayer()
        renderer?.quit()
        renderer = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun startPlayer(videoSurface: Surface) {
        if (released || renderer == null) {
            videoSurface.release()
            return
        }
        val media = MediaPlayer()
        player = media
        try {
            context.assets.openFd(assetPath).use { media.setDataSource(it) }
            media.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            media.setSurface(videoSurface)
            videoSurface.release()
            media.setOnVideoSizeChangedListener { _, width, height ->
                renderer?.setVideoSize(width, height)
            }
            media.setOnPreparedListener {
                isPrepared = true
                if (resumeMillis > 0) seekToMillis(resumeMillis)
                if (autoPlay) it.start()
                onPrepared?.invoke()
            }
            media.setOnSeekCompleteListener { seekStartedAt = -1L }
            media.setOnCompletionListener { onCompleted?.invoke() }
            media.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "Playback error for $assetPath: what=$what extra=$extra")
                false
            }
            media.prepareAsync()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to open $assetPath", error)
            releasePlayer()
        }
    }

    private fun releasePlayer() {
        isPrepared = false
        seekStartedAt = -1L
        player?.run {
            setOnCompletionListener(null)
            setOnSeekCompleteListener(null)
            setOnPreparedListener(null)
            setOnVideoSizeChangedListener(null)
            release()
        }
        player = null
    }

    private companion object {
        const val TAG = "MoodiumVideo"
        const val SEEK_TIMEOUT_MS = 3000L
    }
}

/** GL thread that unpacks the stacked frame into a transparent TextureView surface. */
private class AlphaRenderer(
    private val output: SurfaceTexture,
    width: Int,
    height: Int,
    private val onVideoSurface: (Surface) -> Unit,
) {
    private val thread = HandlerThread("MoodiumAlphaVideo").apply { start() }
    private val handler = Handler(thread.looper)
    private val transform = FloatArray(16)

    private var surfaceWidth = width
    private var surfaceHeight = height
    private var contentAspect = 0f

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var videoTexture: SurfaceTexture? = null
    private var textureId = 0
    private var program = 0
    private var positionHandle = 0
    private var texCoordHandle = 0
    private var transformHandle = 0
    private var hasFrame = false

    private val quad: FloatBuffer = ByteBuffer.allocateDirect(QUAD.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD)
            position(0)
        }

    init {
        handler.post {
            setUp()
            onVideoSurface(Surface(videoTexture))
        }
    }

    fun resize(width: Int, height: Int) {
        handler.post {
            surfaceWidth = width
            surfaceHeight = height
            draw()
        }
    }

    fun setVideoSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        handler.post {
            contentAspect = width / (height * COLOR_FRACTION)
            draw()
        }
    }

    fun quit() {
        handler.post {
            tearDown()
            thread.quitSafely()
        }
    }

    private fun setUp() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        EGL14.eglInitialize(display, version, 0, version, 1)
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0)
        context = EGL14.eglCreateContext(
            display,
            configs[0],
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
            0,
        )
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], output, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)

        program = linkProgram()
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        texCoordHandle = GLES20.glGetAttribLocation(program, "aTexCoord")
        transformHandle = GLES20.glGetUniformLocation(program, "uTransform")

        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        textureId = ids[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        videoTexture = SurfaceTexture(textureId).apply {
            setOnFrameAvailableListener({
                updateTexImage()
                getTransformMatrix(transform)
                hasFrame = true
                draw()
            }, handler)
        }
    }

    private fun draw() {
        if (eglSurface == EGL14.EGL_NO_SURFACE) return
        GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (hasFrame && contentAspect > 0f) {
            val surfaceAspect = surfaceWidth.toFloat() / surfaceHeight
            if (contentAspect >= surfaceAspect) {
                val height = (surfaceWidth / contentAspect).toInt()
                GLES20.glViewport(0, (surfaceHeight - height) / 2, surfaceWidth, height)
            } else {
                val width = (surfaceHeight * contentAspect).toInt()
                GLES20.glViewport((surfaceWidth - width) / 2, 0, width, surfaceHeight)
            }
            GLES20.glUseProgram(program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glUniformMatrix4fv(transformHandle, 1, false, transform, 0)
            quad.position(0)
            GLES20.glVertexAttribPointer(positionHandle, 2, GLES20.GL_FLOAT, false, 16, quad)
            GLES20.glEnableVertexAttribArray(positionHandle)
            quad.position(2)
            GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 16, quad)
            GLES20.glEnableVertexAttribArray(texCoordHandle)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        EGL14.eglSwapBuffers(display, eglSurface)
    }

    private fun linkProgram(): Int {
        val linked = GLES20.glCreateProgram()
        GLES20.glAttachShader(linked, compile(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER))
        GLES20.glAttachShader(linked, compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER))
        GLES20.glLinkProgram(linked)
        val status = IntArray(1)
        GLES20.glGetProgramiv(linked, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(linked) }
        return linked
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(shader) }
        return shader
    }

    private fun tearDown() {
        videoTexture?.setOnFrameAvailableListener(null)
        videoTexture?.release()
        videoTexture = null
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, eglSurface)
            EGL14.eglDestroyContext(display, context)
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
    }

    private companion object {
        const val COLOR_FRACTION = 2f / 3f

        val QUAD = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )

        // The small inset stops bilinear filtering from bleeding across the color/alpha seam.
        const val VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uTransform;
            varying vec2 vColor;
            varying vec2 vAlpha;
            void main() {
                const float seam = 0.002;
                float colorV = (1.0 / 3.0 + seam) + aTexCoord.y * (2.0 / 3.0 - seam);
                float alphaV = aTexCoord.y * (1.0 / 3.0 - seam);
                vColor = (uTransform * vec4(aTexCoord.x, colorV, 0.0, 1.0)).xy;
                vAlpha = (uTransform * vec4(aTexCoord.x, alphaV, 0.0, 1.0)).xy;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        // Compression leaves faint noise in empty areas, so alpha is lifted off the floor.
        const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uVideo;
            varying vec2 vColor;
            varying vec2 vAlpha;
            void main() {
                float alpha = clamp((texture2D(uVideo, vAlpha).r - 0.03) / 0.94, 0.0, 1.0);
                vec3 color = min(texture2D(uVideo, vColor).rgb, vec3(alpha));
                gl_FragColor = vec4(color, alpha);
            }
        """
    }
}
