package com.example.notifications

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.R

/** Una sola reproducción por oferta. Respeta el volumen de alarmas configurado por el usuario. */
internal class OfferAlarmPlayer {
  private var player: MediaPlayer? = null
  private var vibrator: Vibrator? = null
  private var audio: AudioManager? = null
  private var focus: AudioFocusRequest? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
      stopAudio()
    }
  }

  fun start(context: Context, sound: Boolean, vibration: Boolean) {
    if (!sound && !vibration) return
    // Mantener también el temporizador de corte cuando solo se ha pedido vibración.
    val power = context.getSystemService(PowerManager::class.java)
    wakeLock = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TapLink:OfferAlarm")
    wakeLock?.acquire((OfferAlertManager.ALERT_SECONDS + 2) * 1000L)
    if (vibration) runCatching { vibrate(context) }
      .onFailure { Log.w(TAG, "No se pudo iniciar la vibración", it) }
    if (sound) runCatching {
      val manager = context.getSystemService(AudioManager::class.java) ?: return
      if (manager.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
        Log.w(TAG, "Volumen de alarmas en cero")
        return
      }
      if (!requestFocus(manager)) {
        Log.w(TAG, "Android denegó el foco de audio")
        return
      }
      play(context, fallback = false)
    }.onFailure {
      Log.w(TAG, "No se pudo iniciar el audio de la oferta", it)
      stopAudio()
    }
  }

  @Suppress("DEPRECATION")
  private fun requestFocus(manager: AudioManager): Boolean {
    val gain = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
    val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val request = AudioFocusRequest.Builder(gain)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener(focusListener)
        .build()
      focus = request
      manager.requestAudioFocus(request)
    } else {
      manager.requestAudioFocus(focusListener, AudioManager.STREAM_ALARM, gain)
    }
    if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
    audio = manager
    return true
  }

  private fun play(context: Context, fallback: Boolean) {
    val next = MediaPlayer()
    player = next
    fun failed() {
      if (player !== next) return
      player = null
      next.release()
      if (fallback) stopAudio() else play(context, fallback = true)
    }
    try {
      next.setAudioAttributes(attributes)
      if (fallback) {
        next.setDataSource(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
      } else {
        requireNotNull(context.resources.openRawResourceFd(R.raw.oferta_reparto)).use {
          next.setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
      }
      next.isLooping = true
      next.setOnErrorListener { _, what, extra ->
        Log.w(TAG, "Error de reproducción ($what, $extra)")
        failed()
        true
      }
      next.setOnPreparedListener { if (player === it) it.start() }
      next.prepareAsync()
    } catch (e: Exception) {
      Log.w(TAG, "No se pudo preparar el tono de alarma", e)
      failed()
    }
  }

  @Suppress("DEPRECATION")
  private fun vibrate(context: Context) {
    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
      context.getSystemService(Vibrator::class.java)
    } ?: return
    if (!device.hasVibrator()) return
    vibrator = device
    val pattern = OfferAlertManager.OFFER_VIBRATION_PATTERN
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val attrs = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build()
      device.vibrate(VibrationEffect.createWaveform(pattern, 0), attrs)
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      device.vibrate(VibrationEffect.createWaveform(pattern, 0), attributes)
    } else {
      device.vibrate(pattern, 0, attributes)
    }
  }

  @Suppress("DEPRECATION")
  private fun stopAudio() {
    player?.release()
    player = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      focus?.let { audio?.abandonAudioFocusRequest(it) }
    } else {
      audio?.abandonAudioFocus(focusListener)
    }
    audio = null
    focus = null
  }

  fun stop() {
    runCatching { stopAudio() }
    runCatching { vibrator?.cancel() }
    vibrator = null
    wakeLock?.let { if (it.isHeld) it.release() }
    wakeLock = null
  }

  companion object {
    private const val TAG = "OfferAlarmPlayer"
    val attributes: AudioAttributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_ALARM)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()
  }
}
