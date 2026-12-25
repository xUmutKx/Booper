package app.booper.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The camera during a call. Its picture is turned upright on the graphics chip, then goes to the small preview and to the
 * H.264 encoder of the phone; [out] gets every coded frame and the milliseconds since the one before.
 */
class CallCam(private val c: Context, private var front: Boolean, private var plan: Voip.Plan, private val out: (ByteArray, Int) -> Unit) {
    private val t = HandlerThread("call-cam").apply { start() }
    private val h = Handler(t.looper)
    private var dev: CameraDevice? = null
    private var ses: CameraCaptureSession? = null
    private var enc: MediaCodec? = null
    private var encIn: Surface? = null
    private var tex: SurfaceTexture? = null
    private var preview: Surface? = null
    private var head = ByteArray(0)
    private var lastOut = 0L
    private var lastIn = 0L
    @Volatile private var done = false
    /** Counts the cameras that were opened, so that a late answer of an earlier one is not taken for the present one. */
    private var turn = 0

    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var gl: EGLContext = EGL14.EGL_NO_CONTEXT
    private var cfg: EGLConfig? = null
    private var toEnc: EGLSurface = EGL14.EGL_NO_SURFACE
    private var toEye: EGLSurface = EGL14.EGL_NO_SURFACE
    private var prog = 0
    private var id = 0
    private val mat = FloatArray(16)

    private fun run(f: () -> Unit) { h.post { if (!done) runCatching(f).onFailure { android.util.Log.w("Booper", "camera", it) } } }

    fun start() = run { encoder(); graphics(); open() }
    fun flip() = run { front = !front; if (!resting) open() }
    fun whole() = run { enc?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
    /** Where the user sees themselves; null when that view is gone. */
    fun preview(s: Surface?) = run { preview = s; eye() }
    /** The size, sharpness and pace of what is sent. */
    fun plan(p: Voip.Plan) = run {
        val old = plan; if (p == old) return@run
        plan = p
        if (p.w != old.w) resize() else if (p.bits != old.bits) enc?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, p.bits) })
    }
    /** While nobody sees the call screen the camera is closed, everything else stays ready. */
    fun rest(on: Boolean) = run {
        if (on == resting) return@run
        resting = on
        if (on) { turn++; runCatching { ses?.close() }; runCatching { dev?.close() }; ses = null; dev = null } else open()
    }
    private var resting = false
    /** The encoder cannot change its size: a new one takes over, then the old one goes. */
    private fun resize() {
        val e = enc; val s = encIn; val on = toEnc
        if (e == null || dpy == EGL14.EGL_NO_DISPLAY) return
        encoder()
        toEnc = EGL14.eglCreateWindowSurface(dpy, cfg, encIn, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, toEnc, toEnc, gl)
        if (on != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, on)
        runCatching { e.stop() }; runCatching { e.release() }; runCatching { s?.release() }
        tex?.setDefaultBufferSize(plan.h, plan.w)
        if (!resting) open()
    }
    fun stop() {
        h.post {
            done = true
            runCatching { ses?.close() }; runCatching { dev?.close() }
            runCatching { enc?.stop() }; runCatching { enc?.release() }; runCatching { encIn?.release() }
            runCatching {
                if (dpy != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (toEye != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, toEye)
                    if (toEnc != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, toEnc)
                    EGL14.eglDestroyContext(dpy, gl)
                }
            }
            runCatching { tex?.release() }
            t.quitSafely()
        }
    }

    private fun encoder() {
        fun form(plain: Boolean) = MediaFormat.createVideoFormat("video/avc", plan.w, plan.h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, plan.bits); setInteger(MediaFormat.KEY_FRAME_RATE, plan.fps); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3)
            if (!plain) {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline); setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel31)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
            }
        }
        fun make(plain: Boolean): MediaCodec {
            val m = MediaCodec.createEncoderByType("video/avc")
            m.setCallback(object : MediaCodec.Callback() {
                override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {}
                override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) { android.util.Log.w("Booper", "encoder", e) }
                override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {}
                override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                    if (done || codec !== enc) return
                    runCatching {
                        val b = codec.getOutputBuffer(index)
                        val a = ByteArray(info.size)
                        if (b != null) { b.position(info.offset); b.limit(info.offset + info.size); b.get(a) }
                        codec.releaseOutputBuffer(index, false)
                        if (a.isEmpty()) return
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) { head = a; return }
                        val ms = if (lastOut == 0L) 50 else ((info.presentationTimeUs - lastOut) / 1000).toInt().coerceIn(1, 1000)
                        lastOut = info.presentationTimeUs
                        // whoever starts to look here needs the description of the picture too
                        out(if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) head + a else a, ms)
                    }.onFailure { android.util.Log.w("Booper", "encoder", it) }
                }
            }, h)
            return try { m.configure(form(plain), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); m } catch (e: Exception) { m.release(); throw e }
        }
        val m = runCatching { make(false) }.getOrElse { make(true) }
        encIn = m.createInputSurface(); m.start(); enc = m
    }

    private fun graphics() {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2); EGL14.eglInitialize(dpy, v, 0, v, 1)
        val l = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142 /* can be recorded */, 1, EGL14.EGL_NONE), 0, l, 0, 1, n, 0)
        cfg = l[0]
        gl = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        toEnc = EGL14.eglCreateWindowSurface(dpy, cfg, encIn, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(dpy, toEnc, toEnc, gl)) { "no graphics" }
        fun shader(type: Int, s: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, s); GLES20.glCompileShader(it) }
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, "attribute vec4 p; attribute vec4 q; uniform mat4 m; uniform float f; varying vec2 u; void main(){ gl_Position = vec4(p.x*f, p.y, 0.0, 1.0); u = (m*q).xy; }"))
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 u; uniform samplerExternalOES s; void main(){ gl_FragColor = texture2D(s, u); }"))
        GLES20.glLinkProgram(prog)
        val g = IntArray(1); GLES20.glGenTextures(1, g, 0); id = g[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, id)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        tex = SurfaceTexture(id).apply { setDefaultBufferSize(plan.h, plan.w); setOnFrameAvailableListener({ frame() }, h) }
        eye()
    }

    private fun eye() {
        if (dpy == EGL14.EGL_NO_DISPLAY) return
        if (toEye != EGL14.EGL_NO_SURFACE) { EGL14.eglMakeCurrent(dpy, toEnc, toEnc, gl); EGL14.eglDestroySurface(dpy, toEye); toEye = EGL14.EGL_NO_SURFACE }
        val s = preview ?: return
        if (s.isValid) toEye = EGL14.eglCreateWindowSurface(dpy, cfg, s, intArrayOf(EGL14.EGL_NONE), 0)
    }

    private val box = floats(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val cut = floats(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
    private fun floats(vararg f: Float) = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(f); position(0) }

    private fun draw(on: EGLSurface, mirror: Boolean): Boolean {
        if (!EGL14.eglMakeCurrent(dpy, on, on, gl)) return false
        val w = IntArray(1); val hh = IntArray(1)
        EGL14.eglQuerySurface(dpy, on, EGL14.EGL_WIDTH, w, 0); EGL14.eglQuerySurface(dpy, on, EGL14.EGL_HEIGHT, hh, 0)
        GLES20.glViewport(0, 0, w[0], hh[0]); GLES20.glUseProgram(prog)
        val p = GLES20.glGetAttribLocation(prog, "p"); val q = GLES20.glGetAttribLocation(prog, "q")
        GLES20.glEnableVertexAttribArray(p); GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, box)
        GLES20.glEnableVertexAttribArray(q); GLES20.glVertexAttribPointer(q, 2, GLES20.GL_FLOAT, false, 0, cut)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "m"), 1, false, mat, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "f"), if (mirror) -1f else 1f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        return true
    }
    private fun frame() {
        if (done) return
        runCatching {
            val x = tex ?: return
            EGL14.eglMakeCurrent(dpy, toEnc, toEnc, gl)
            x.updateTexImage(); x.getTransformMatrix(mat)
            // the picture of the front camera arrives like in a mirror: good for oneself, wrong for the others
            val at = System.nanoTime()
            if (at - lastIn >= 1_000_000_000L / plan.fps - 5_000_000L && draw(toEnc, front)) { lastIn = at; EGLExt.eglPresentationTimeANDROID(dpy, toEnc, at); EGL14.eglSwapBuffers(dpy, toEnc) }
            if (toEye != EGL14.EGL_NO_SURFACE && draw(toEye, false)) EGL14.eglSwapBuffers(dpy, toEye)
        }.onFailure { android.util.Log.w("Booper", "camera frame", it) }
    }

    @SuppressLint("MissingPermission") // the call screen asked for it
    @Suppress("DEPRECATION")
    private fun open() {
        val mine = ++turn
        runCatching { ses?.close() }; runCatching { dev?.close() }; ses = null; dev = null
        val m = c.getSystemService(CameraManager::class.java)
        val want = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val cam = m.cameraIdList.firstOrNull { m.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == want } ?: m.cameraIdList.firstOrNull() ?: return
        m.openCamera(cam, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) {
                if (done || mine != turn) { d.close(); return }
                dev = d
                runCatching {
                    val s = Surface(tex)
                    d.createCaptureSession(listOf(s), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(x: CameraCaptureSession) {
                            if (done || mine != turn) return
                            ses = x
                            runCatching { x.setRepeatingRequest(d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply { addTarget(s); set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) }.build(), null, h) }
                                .onFailure { android.util.Log.w("Booper", "camera", it) }
                        }
                        override fun onConfigureFailed(x: CameraCaptureSession) { android.util.Log.w("Booper", "camera: no session") }
                    }, h)
                }.onFailure { android.util.Log.w("Booper", "camera", it) }
            }
            override fun onDisconnected(d: CameraDevice) { d.close() }
            override fun onError(d: CameraDevice, e: Int) { android.util.Log.w("Booper", "camera error $e"); d.close() }
        }, h)
    }
}

/** The pictures of the other side: decoded onto [on] until the call ends or [stop]. */
class CallEye(private val acc: String, private val id: String, private val on: Surface, private val size: (Int, Int) -> Unit) {
    @Volatile private var done = false
    /** False while nobody can see it: then the pictures are decoded, so that they go on, but not drawn. */
    @Volatile var shown = true
    fun stop() { done = true }
    fun start() = kotlin.concurrent.thread(name = "call-eye") {
        var dec: MediaCodec? = null
        fun fresh() { runCatching { dec?.release() }; dec = null }
        val info = MediaCodec.BufferInfo()
        while (!done) {
            val f = try { app.booper.go.mobile.Mobile.callSee(acc, id) ?: continue } catch (e: Exception) { break }
            try {
                if (f.isNotEmpty()) {
                    val key = whole(f)
                    CallRec.see(f, key)
                    if (dec == null) {
                        if (!key) continue
                        dec = MediaCodec.createDecoderByType("video/avc").apply { configure(MediaFormat.createVideoFormat("video/avc", 640, 480), on, null, 0); start() }
                    }
                    val d = dec!!
                    val i = d.dequeueInputBuffer(20_000)
                    if (i >= 0) { val b = d.getInputBuffer(i)!!; b.clear(); b.put(f); d.queueInputBuffer(i, 0, f.size, System.nanoTime() / 1000, 0) }
                }
                val d = dec ?: continue
                while (true) {
                    val o = d.dequeueOutputBuffer(info, 0)
                    if (o >= 0) d.releaseOutputBuffer(o, shown && Voip.onScreen)
                    else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val m = d.outputFormat
                        val w = if (m.containsKey("crop-right")) m.getInteger("crop-right") - m.getInteger("crop-left") + 1 else m.getInteger(MediaFormat.KEY_WIDTH)
                        val hh = if (m.containsKey("crop-bottom")) m.getInteger("crop-bottom") - m.getInteger("crop-top") + 1 else m.getInteger(MediaFormat.KEY_HEIGHT)
                        size(w, hh)
                    } else break
                }
            } catch (e: Exception) { android.util.Log.w("Booper", "decoder", e); fresh() } // goes on with the next whole picture
        }
        fresh()
    }
    private fun whole(f: ByteArray): Boolean {
        for (i in 0 until f.size - 3) if (f[i] == 0.toByte() && f[i + 1] == 0.toByte() && f[i + 2] == 1.toByte() && (f[i + 3].toInt() and 0x1f) == 5) return true
        return false
    }
}
