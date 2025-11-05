package com.lh.myapplication.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log

/**
 * 音频焦点管理工具类 - 单例模式
 * 使用 AppUtils.app 获取 Context
 */
object AudioFocusManager {

    private const val TAG = "AudioFocusManager"

    // 使用 lazy 延迟初始化 Context
    private val context: Context by lazy { AppUtil.getApp() }

    // AudioManager 实例
    private val audioManager: AudioManager by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    // 音频焦点请求对象（Android 8.0+）
    private var audioFocusRequest: AudioFocusRequest? = null

    // 当前是否持有音频焦点
    private var hasAudioFocus = false

    // 音频焦点变化监听器列表
    private val focusChangeListeners = mutableListOf<OnAudioFocusChangeListener>()

    /**
     * 音频焦点变化回调接口
     */
    interface OnAudioFocusChangeListener {
        fun onAudioFocusGain()
        fun onAudioFocusLoss()
        fun onAudioFocusLossTransient()
        fun onAudioFocusLossTransientCanDuck()
    }

    /**
     * 内部音频焦点变化监听器
     */
    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        Log.d(TAG, "Audio focus changed: $focusChange")

        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                notifyFocusGain()
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                notifyFocusLoss()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                notifyFocusLossTransient()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                notifyFocusLossTransientCanDuck()
            }
        }
    }

    /**
     * 申请音频焦点
     * @param focusGain 焦点类型，默认为 AUDIOFOCUS_GAIN
     * @param streamType 音频流类型，默认为 STREAM_MUSIC
     * @return 是否成功获取焦点
     */
    fun requestAudioFocus(
        focusGain: Int = AudioManager.AUDIOFOCUS_GAIN,
        streamType: Int = AudioManager.STREAM_MUSIC
    ): Boolean {
        if (hasAudioFocus) {
            Log.d(TAG, "Already has audio focus")
            return true
        }

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            requestAudioFocusOreo(focusGain, streamType)
        } else {
            requestAudioFocusLegacy(focusGain, streamType)
        }

        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(TAG, "Request audio focus result: $result, hasAudioFocus: $hasAudioFocus")

        return hasAudioFocus
    }

    /**
     * Android 8.0+ 申请音频焦点
     */
    private fun requestAudioFocusOreo(focusGain: Int, streamType: Int): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .setLegacyStreamType(streamType)
            .build()

        audioFocusRequest = AudioFocusRequest.Builder(focusGain)
            .setAudioAttributes(audioAttributes)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(false) // 不在 ducking 时自动暂停
            .build()

        return audioManager.requestAudioFocus(audioFocusRequest!!)
    }

    /**
     * Android 8.0 以下申请音频焦点
     */
    @Suppress("DEPRECATION")
    private fun requestAudioFocusLegacy(focusGain: Int, streamType: Int): Int {
        return audioManager.requestAudioFocus(
            audioFocusChangeListener,
            streamType,
            focusGain
        )
    }

    /**
     * 释放音频焦点
     */
    fun abandonAudioFocus() {
        if (!hasAudioFocus) {
            Log.d(TAG, "No audio focus to abandon")
            return
        }

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let {
                audioManager.abandonAudioFocusRequest(it)
            } ?: AudioManager.AUDIOFOCUS_REQUEST_FAILED
        } else {
            abandonAudioFocusLegacy()
        }

        hasAudioFocus = false
        audioFocusRequest = null
        Log.d(TAG, "Abandon audio focus result: $result")
    }

    /**
     * Android 8.0 以下释放音频焦点
     */
    @Suppress("DEPRECATION")
    private fun abandonAudioFocusLegacy(): Int {
        return audioManager.abandonAudioFocus(audioFocusChangeListener)
    }

    /**
     * 切换到手机扬声器播放
     */
    fun switchToSpeaker() {
        audioManager.apply {
            mode = AudioManager.MODE_NORMAL
            isSpeakerphoneOn = true
        }
        Log.d(TAG, "Switched to speaker")
    }

    /**
     * 切换到耳机播放
     */
    fun switchToHeadset() {
        audioManager.apply {
            mode = AudioManager.MODE_NORMAL
            isSpeakerphoneOn = false
        }
        Log.d(TAG, "Switched to headset")
    }

    /**
     * 切换到听筒播放
     */
    fun switchToEarpiece() {
        audioManager.apply {
            mode = AudioManager.MODE_IN_COMMUNICATION
            isSpeakerphoneOn = false
        }
        Log.d(TAG, "Switched to earpiece")
    }

    /**
     * 检查是否连接了有线耳机
     */
    fun isWiredHeadsetOn(): Boolean = audioManager.isWiredHeadsetOn

    /**
     * 检查是否连接了蓝牙耳机
     */
    fun isBluetoothA2dpOn(): Boolean = audioManager.isBluetoothA2dpOn

    /**
     * 检查扬声器是否开启
     */
    fun isSpeakerphoneOn(): Boolean = audioManager.isSpeakerphoneOn

    /**
     * 检查是否正在使用耳机（有线或蓝牙）
     */
    fun isUsingHeadset(): Boolean = isWiredHeadsetOn() || isBluetoothA2dpOn()

    /**
     * 自动切换音频输出设备
     * 优先级：蓝牙耳机 > 有线耳机 > 扬声器
     */
    fun autoSwitchAudioOutput() {
        when {
            isBluetoothA2dpOn() -> {
                Log.d(TAG, "Auto switch: Bluetooth headset detected")
                switchToHeadset()
            }
            isWiredHeadsetOn() -> {
                Log.d(TAG, "Auto switch: Wired headset detected")
                switchToHeadset()
            }
            else -> {
                Log.d(TAG, "Auto switch: No headset, using speaker")
                switchToSpeaker()
            }
        }
    }

    /**
     * 获取当前音频输出设备类型
     */
    fun getCurrentAudioDevice(): AudioDevice {
        return when {
            isBluetoothA2dpOn() -> AudioDevice.BLUETOOTH
            isWiredHeadsetOn() -> AudioDevice.WIRED_HEADSET
            isSpeakerphoneOn() -> AudioDevice.SPEAKER
            else -> AudioDevice.EARPIECE
        }
    }

    /**
     * 音频设备类型枚举
     */
    enum class AudioDevice {
        SPEAKER,        // 扬声器
        EARPIECE,       // 听筒
        WIRED_HEADSET,  // 有线耳机
        BLUETOOTH       // 蓝牙耳机
    }

    /**
     * 获取当前音量
     */
    fun getCurrentVolume(streamType: Int = AudioManager.STREAM_MUSIC): Int {
        return audioManager.getStreamVolume(streamType)
    }

    /**
     * 获取最大音量
     */
    fun getMaxVolume(streamType: Int = AudioManager.STREAM_MUSIC): Int {
        return audioManager.getStreamMaxVolume(streamType)
    }

    /**
     * 获取最小音量（Android 8.0+）
     */
    fun getMinVolume(streamType: Int = AudioManager.STREAM_MUSIC): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            audioManager.getStreamMinVolume(streamType)
        } else {
            0
        }
    }

    /**
     * 设置音量
     * @param volume 音量值
     * @param streamType 音频流类型
     * @param showUI 是否显示系统音量UI
     */
    fun setVolume(
        volume: Int,
        streamType: Int = AudioManager.STREAM_MUSIC,
        showUI: Boolean = false
    ) {
        val maxVolume = getMaxVolume(streamType)
        val minVolume = getMinVolume(streamType)
        val targetVolume = volume.coerceIn(minVolume, maxVolume)

        val flags = if (showUI) AudioManager.FLAG_SHOW_UI else 0
        audioManager.setStreamVolume(streamType, targetVolume, flags)
    }

    /**
     * 调高音量
     */
    fun increaseVolume(streamType: Int = AudioManager.STREAM_MUSIC, showUI: Boolean = true) {
        val flags = if (showUI) AudioManager.FLAG_SHOW_UI else 0
        audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, flags)
    }

    /**
     * 调低音量
     */
    fun decreaseVolume(streamType: Int = AudioManager.STREAM_MUSIC, showUI: Boolean = true) {
        val flags = if (showUI) AudioManager.FLAG_SHOW_UI else 0
        audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, flags)
    }

    /**
     * 设置音量百分比
     * @param percent 0-100
     */
    fun setVolumePercent(percent: Int, streamType: Int = AudioManager.STREAM_MUSIC, showUI: Boolean = false) {
        val maxVolume = getMaxVolume(streamType)
        val targetVolume = (maxVolume * percent / 100f).toInt()
        setVolume(targetVolume, streamType, showUI)
    }

    /**
     * 获取当前音量百分比
     */
    fun getVolumePercent(streamType: Int = AudioManager.STREAM_MUSIC): Int {
        val currentVolume = getCurrentVolume(streamType)
        val maxVolume = getMaxVolume(streamType)
        return if (maxVolume > 0) (currentVolume * 100 / maxVolume) else 0
    }

    /**
     * 静音/取消静音
     */
    fun setMute(mute: Boolean, streamType: Int = AudioManager.STREAM_MUSIC) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val direction = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            audioManager.adjustStreamVolume(streamType, direction, 0)
        } else {
            @Suppress("DEPRECATION")
            audioManager.setStreamMute(streamType, mute)
        }
    }

    /**
     * 检查是否静音
     */
    fun isMuted(streamType: Int = AudioManager.STREAM_MUSIC): Boolean {
        return audioManager.getStreamVolume(streamType) == 0
    }

    /**
     * 获取当前音频模式
     */
    fun getAudioMode(): Int = audioManager.mode

    /**
     * 设置音频模式
     */
    fun setAudioMode(mode: Int) {
        audioManager.mode = mode
    }

    /**
     * 检查是否持有音频焦点
     */
    fun hasAudioFocus(): Boolean = hasAudioFocus

    /**
     * 添加音频焦点变化监听器
     */
    fun addFocusChangeListener(listener: OnAudioFocusChangeListener) {
        synchronized(focusChangeListeners) {
            if (!focusChangeListeners.contains(listener)) {
                focusChangeListeners.add(listener)
            }
        }
    }

    /**
     * 移除音频焦点变化监听器
     */
    fun removeFocusChangeListener(listener: OnAudioFocusChangeListener) {
        synchronized(focusChangeListeners) {
            focusChangeListeners.remove(listener)
        }
    }

    /**
     * 清除所有监听器
     */
    fun clearFocusChangeListeners() {
        synchronized(focusChangeListeners) {
            focusChangeListeners.clear()
        }
    }

    /**
     * 检查音频是否处于活跃状态
     */
    fun isMusicActive(): Boolean = audioManager.isMusicActive

    /**
     * 检查是否有其他应用正在播放音频
     */
    fun isAudioPlaying(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            audioManager.activePlaybackConfigurations.isNotEmpty()
        } else {
            isMusicActive()
        }
    }

    // 通知监听器方法
    private fun notifyFocusGain() {
        synchronized(focusChangeListeners) {
            focusChangeListeners.forEach { it.onAudioFocusGain() }
        }
    }

    private fun notifyFocusLoss() {
        synchronized(focusChangeListeners) {
            focusChangeListeners.forEach { it.onAudioFocusLoss() }
        }
    }

    private fun notifyFocusLossTransient() {
        synchronized(focusChangeListeners) {
            focusChangeListeners.forEach { it.onAudioFocusLossTransient() }
        }
    }

    private fun notifyFocusLossTransientCanDuck() {
        synchronized(focusChangeListeners) {
            focusChangeListeners.forEach { it.onAudioFocusLossTransientCanDuck() }
        }
    }

    /**
     * 释放所有资源
     */
    fun release() {
        abandonAudioFocus()
        clearFocusChangeListeners()
        Log.d(TAG, "AudioFocusManager released")
    }

    /**
     * 获取音频设备信息（调试用）
     */
    fun getAudioDeviceInfo(): String {
        return buildString {
            appendLine("=== Audio Device Info ===")
            appendLine("Has Audio Focus: $hasAudioFocus")
            appendLine("Current Device: ${getCurrentAudioDevice()}")
            appendLine("Wired Headset: ${isWiredHeadsetOn()}")
            appendLine("Bluetooth A2DP: ${isBluetoothA2dpOn()}")
            appendLine("Speakerphone On: ${isSpeakerphoneOn()}")
            appendLine("Audio Mode: ${getAudioMode()}")
            appendLine("Music Active: ${isMusicActive()}")
            appendLine("Current Volume: ${getCurrentVolume()}/${getMaxVolume()}")
            appendLine("Volume Percent: ${getVolumePercent()}%")
            appendLine("Is Muted: ${isMuted()}")
        }
    }
}