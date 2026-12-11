package io.github.maxkunev.fvkli.player

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import io.github.maxkunev.fvkli.data.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.min

object ProximityEarController : SensorEventListener {

    private const val AUTO_RESUME_WINDOW_MS = 15_000L
    private const val EXIT_ROUTING_DELAY_MS = 120L
    private const val RESUME_PLAY_DELAY_MS = 130L
    private const val WAKE_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var initialized = false
    private var appContext: Context? = null
    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var audioManager: AudioManager? = null
    private var powerManager: PowerManager? = null
    private var proximityWakeLock: PowerManager.WakeLock? = null

    private var featureEnabled = false
    private var isAppForeground = false
    private var isSensorRegistered = false
    private var isNear = false

    private var earModeActive = false
    private var pausedByEarRemoval = false
    private var earPausedAtMs = 0L

    private val _earpieceRoutingActive = MutableStateFlow(false)
    val earpieceRoutingActive: StateFlow<Boolean> = _earpieceRoutingActive.asStateFlow()

    private val _isEarScreenBlackout = MutableStateFlow(false)
    val isEarScreenBlackout: StateFlow<Boolean> = _isEarScreenBlackout.asStateFlow()

    private val delayedResetRoutingRunnable = Runnable {
        if (!earModeActive) {
            restoreNormalAudioRouting()
        }
    }

    private val delayedResumePlayRunnable = Runnable {
        if (earModeActive && isAppForeground && featureEnabled && !hasExternalAudioOutput()) {
            AudioPlayer.play()
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (hasExternalAudioOutput() && (earModeActive || pausedByEarRemoval)) {
                pausedByEarRemoval = false
                if (earModeActive) {
                    exitEarMode(pausePlayback = false, immediateRoutingReset = true)
                }
            }
        }
    }

    fun findEarpieceDevice(context: Context): AudioDeviceInfo? {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                ?.let { return it }
        }
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
    }
    fun isSensorAvailable(context: Context): Boolean {
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        return sm?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
    }

    fun init(context: Context) {
        if (initialized) return
        initialized = true

        val ctx = context.applicationContext
        appContext = ctx
        sensorManager = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        proximitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        powerManager = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager

        val prefs = UserPreferences(ctx)
        featureEnabled = prefs.earpieceProximityEnabled

        scope.launch {
            UserPreferences.earpieceProximityEnabledFlow
                .filterNotNull()
                .collect { enabled ->
                    featureEnabled = enabled
                    if (!enabled) {
                        pausedByEarRemoval = false
                        exitEarMode(pausePlayback = false, immediateRoutingReset = true)
                    }
                    updateSensorRegistration()
                }
        }

        scope.launch {
            AudioPlayer.playbackState.collect { pb ->
                if (pb.currentTrackId == null) {
                    pausedByEarRemoval = false
                    if (earModeActive) {
                        exitEarMode(pausePlayback = false, immediateRoutingReset = true)
                    }
                    return@collect
                }
                // Если пользователь руками нажал Play вне уха — сбрасываем окно авто-возобновления
                // и сразу возвращаем обычный динамик
                if (pb.isPlaying && !earModeActive) {
                    pausedByEarRemoval = false
                    if (_earpieceRoutingActive.value) {
                        handler.removeCallbacks(delayedResetRoutingRunnable)
                        restoreNormalAudioRouting()
                    }
                }
            }
        }
    }

    fun onAppForegrounded() {
        isAppForeground = true
        updateSensorRegistration()
    }

    fun onAppBackgrounded() {
        isAppForeground = false
        pausedByEarRemoval = false
        isNear = false
        // Если приложение свернули или заблокировали именно у уха — ставим на паузу,
        // чтобы звук не вырвался в основной динамик. При обычном прослушивании фон не трогаем.
        val wasInEarMode = earModeActive
        exitEarMode(pausePlayback = wasInEarMode, immediateRoutingReset = true)
        updateSensorRegistration()
    }

    private fun updateSensorRegistration() {
        val shouldListen = isAppForeground && featureEnabled && proximitySensor != null
        if (shouldListen && !isSensorRegistered) {
            sensorManager?.registerListener(this, proximitySensor, SensorManager.SENSOR_DELAY_NORMAL)
            audioManager?.registerAudioDeviceCallback(audioDeviceCallback, handler)
            isSensorRegistered = true
        } else if (!shouldListen && isSensorRegistered) {
            sensorManager?.unregisterListener(this)
            audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
            isSensorRegistered = false
            isNear = false
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val sensor = proximitySensor ?: return
        if (event == null || event.sensor.type != Sensor.TYPE_PROXIMITY) return

        val maxRange = sensor.maximumRange.takeIf { it > 0f } ?: 5f
        val threshold = min(maxRange, 5f)
        val nowNear = event.values[0] < threshold
        if (nowNear == isNear) return
        isNear = nowNear

        if (nowNear) {
            handleNear()
        } else {
            handleFar()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun handleNear() {
        if (!isAppForeground || !featureEnabled || hasExternalAudioOutput()) return

        val pb = AudioPlayer.playbackState.value
        if (pb.currentTrackId == null) return

        val canAutoResume = pausedByEarRemoval &&
                (SystemClock.elapsedRealtime() - earPausedAtMs <= AUTO_RESUME_WINDOW_MS)

        if (!pb.isPlaying && !canAutoResume) return

        handler.removeCallbacks(delayedResetRoutingRunnable)
        handler.removeCallbacks(delayedResumePlayRunnable)

        earModeActive = true
        pausedByEarRemoval = false
        _isEarScreenBlackout.value = true
        acquireProximityWakeLock()
        enableEarpieceAudioRouting()

        if (!pb.isPlaying && canAutoResume) {
            handler.postDelayed(delayedResumePlayRunnable, RESUME_PLAY_DELAY_MS)
        }
    }

    private fun handleFar() {
        if (!earModeActive) return

        val wasPlaying = AudioPlayer.playbackState.value.isPlaying
        exitEarMode(pausePlayback = wasPlaying, immediateRoutingReset = false)

        if (wasPlaying) {
            pausedByEarRemoval = true
            earPausedAtMs = SystemClock.elapsedRealtime()
        }
    }

    private fun exitEarMode(pausePlayback: Boolean, immediateRoutingReset: Boolean) {
        handler.removeCallbacks(delayedResumePlayRunnable)
        handler.removeCallbacks(delayedResetRoutingRunnable)

        earModeActive = false
        _isEarScreenBlackout.value = false
        releaseProximityWakeLock()

        if (pausePlayback) {
            AudioPlayer.pause()
        }

        if (immediateRoutingReset) {
            restoreNormalAudioRouting()
        } else if (_earpieceRoutingActive.value) {
            handler.postDelayed(delayedResetRoutingRunnable, EXIT_ROUTING_DELAY_MS)
        }
    }

    private fun enableEarpieceAudioRouting() {
        val am = audioManager ?: return
        runCatching {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val earpiece = am.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                if (earpiece != null) {
                    am.setCommunicationDevice(earpiece)
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
        }
        _earpieceRoutingActive.value = true
    }

    private fun restoreNormalAudioRouting() {
        _earpieceRoutingActive.value = false
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            }
            if (am.mode == AudioManager.MODE_IN_COMMUNICATION) {
                am.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    private fun hasExternalAudioOutput(): Boolean {
        val am = audioManager ?: return false
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_HDMI -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                        )
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireProximityWakeLock() {
        val pm = powerManager ?: return
        if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
        val wl = proximityWakeLock ?: pm.newWakeLock(
            PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
            "fvkLI:ProximityEarLock"
        ).also {
            it.setReferenceCounted(false)
            proximityWakeLock = it
        }
        if (!wl.isHeld) {
            runCatching { wl.acquire(WAKE_LOCK_TIMEOUT_MS) }
        }
    }

    private fun releaseProximityWakeLock() {
        val wl = proximityWakeLock ?: return
        if (wl.isHeld) {
            runCatching { wl.release() }
        }
    }
}
