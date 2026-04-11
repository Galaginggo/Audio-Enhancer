package com.example.voiceenhancer

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Bundle
import android.media.MediaRecorder
import android.widget.TextView
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import android.media.audiofx.NoiseSuppressor
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat
import org.jtransforms.fft.DoubleFFT_1D
import androidx.cardview.widget.CardView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.os.Handler
import android.os.Looper
import android.media.MediaPlayer
import android.graphics.Color
import android.content.Intent
import kotlin.math.abs
import kotlin.math.sign

class MainActivity : AppCompatActivity() {
    private lateinit var filePath: String
    private lateinit var wavPath: String
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var isRecording = false
    
    @Volatile
    private var isPaused = false

    @Volatile
    private var isEnhancementEnabled = true

    private val sampleRate = 44100
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        .coerceAtLeast(sampleRate)

    private lateinit var timerText: TextView
    private lateinit var imgRecord: ImageView
    private lateinit var imgMagicWand: ImageView
    private lateinit var cardEnhance: CardView
    private lateinit var cardRecord: CardView
    private lateinit var storageText: TextView
    private lateinit var waveformView: WaveformView
    private lateinit var storageCard: CardView
    private lateinit var cardPause: CardView
    private lateinit var imgPause: ImageView

    private var startTime = 0L
    private var pausedTime = 0L
    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!isPaused) {
                val millis = System.currentTimeMillis() - startTime
                val seconds = (millis / 1000).toInt()
                val hours = seconds / 3600
                val minutes = (seconds % 3600) / 60
                val secs = seconds % 60
                timerText.text = String.format(Locale.getDefault(), "%02dh %02dm %02ds", hours, minutes, secs)
            }
            timerHandler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        timerText = findViewById(R.id.timerText)
        imgRecord = findViewById(R.id.imgRecord)
        imgMagicWand = findViewById(R.id.imgMagicWand)
        cardEnhance = findViewById(R.id.cardEnhance)
        cardRecord = findViewById(R.id.cardRecord)
        storageText = findViewById(R.id.storageText)
        waveformView = findViewById(R.id.waveformView)
        storageCard = findViewById(R.id.storageCard)
        cardPause = findViewById(R.id.cardPause)
        imgPause = findViewById(R.id.imgPause)

        updateStorageInfo()
        
        cardEnhance.setCardBackgroundColor(Color.parseColor("#E0E0E0"))
        imgMagicWand.setColorFilter(Color.parseColor("#6200EE"))
        imgRecord.setImageResource(R.drawable.ic_record)
        imgPause.setImageResource(R.drawable.ic_pause)
        imgPause.alpha = 0.3f // Disabled at start

        cardEnhance.setOnClickListener {
            isEnhancementEnabled = !isEnhancementEnabled
            if (isEnhancementEnabled) {
                cardEnhance.setCardBackgroundColor(Color.parseColor("#E0E0E0"))
                imgMagicWand.setColorFilter(Color.parseColor("#6200EE"))
                Toast.makeText(this, "Enhancements Enabled", Toast.LENGTH_SHORT).show()
            } else {
                cardEnhance.setCardBackgroundColor(Color.WHITE)
                imgMagicWand.setColorFilter(Color.BLACK)
                Toast.makeText(this, "Enhancements Disabled", Toast.LENGTH_SHORT).show()
            }
        }

        cardRecord.setOnClickListener {
            if (isRecording) {
                stopRecording()
            } else {
                if (mediaPlayer?.isPlaying == true) {
                    mediaPlayer?.stop()
                    mediaPlayer?.release()
                    mediaPlayer = null
                    imgRecord.setImageResource(R.drawable.ic_record)
                } else {
                    checkPermissionAndStart()
                }
            }
        }

        cardPause.setOnClickListener {
            if (isRecording) {
                togglePause()
            }
        }

        storageCard.setOnClickListener {
            val intent = Intent(this, RecordingsActivity::class.java)
            startActivity(intent)
        }
    }

    private fun togglePause() {
        isPaused = !isPaused
        if (isPaused) {
            pausedTime = System.currentTimeMillis()
            imgPause.setImageResource(R.drawable.ic_play)
            Toast.makeText(this, "Recording Paused", Toast.LENGTH_SHORT).show()
        } else {
            startTime += (System.currentTimeMillis() - pausedTime)
            imgPause.setImageResource(R.drawable.ic_pause)
            Toast.makeText(this, "Recording Resumed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkPermissionAndStart() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 100)
            return
        }
        startRecording()
    }

    private fun updateStorageInfo() {
        val file = externalCacheDir ?: cacheDir
        val freeBytes = file.freeSpace
        val freeGB = freeBytes / (1024.0 * 1024.0 * 1024.0)
        storageText.text = String.format(Locale.getDefault(), "%.1f GB", freeGB)
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun startRecording() {
        if (isRecording) return
        waveformView.clear()
        
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val cacheDir = externalCacheDir ?: cacheDir
        filePath = File(cacheDir, "voice_$timestamp.pcm").absolutePath
        wavPath = File(cacheDir, "voice_$timestamp.wav").absolutePath

        audioRecord = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, channelConfig, audioFormat, minBufferSize)
        val sessionId = audioRecord!!.audioSessionId

        if (isEnhancementEnabled && NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(sessionId)
            noiseSuppressor?.enabled = true
        }

        audioRecord?.startRecording()
        isRecording = true
        isPaused = false
        imgRecord.setImageResource(R.drawable.ic_stop)
        imgPause.setImageResource(R.drawable.ic_pause)
        imgPause.alpha = 1.0f
        
        startTime = System.currentTimeMillis()
        timerHandler.post(timerRunnable)

        Thread { writeAudioDataToFile() }.start()
    }

    private fun writeAudioDataToFile() {
        val fftSize = 2048
        val shorts = ShortArray(fftSize)
        val doubleData = DoubleArray(fftSize)
        val fft = DoubleFFT_1D(fftSize.toLong())
        val file = File(filePath)
        val outputBytes = ByteArray(fftSize * 2)
        val manualGain = 1.2

        try {
            FileOutputStream(file).buffered().use { os ->
                while (isRecording) {
                    if (isPaused) {
                        Thread.sleep(100)
                        continue
                    }
                    
                    var totalRead = 0
                    while (totalRead < fftSize && isRecording && !isPaused) {
                        val read = audioRecord?.read(shorts, totalRead, fftSize - totalRead) ?: 0
                        if (read <= 0) break
                        totalRead += read
                    }

                    if (totalRead > 0) {
                        var peak = 0f
                        for (i in 0 until totalRead) {
                            val sampleAbs = abs(shorts[i].toInt()).toFloat()
                            if (sampleAbs > peak) peak = sampleAbs
                        }
                        runOnUiThread { waveformView.addAmplitude(peak) }

                        if (isEnhancementEnabled) {
                            for (i in 0 until totalRead) {
                                doubleData[i] = shorts[i].toDouble()
                            }
                            for (i in totalRead until fftSize) doubleData[i] = 0.0

                            fft.realForward(doubleData)
                            applyFrequencyEnhancement(doubleData, fftSize)
                            fft.realInverse(doubleData, true)

                            for (i in 0 until totalRead) {
                                val compressed = compressSample(doubleData[i])
                                val sample = (compressed * manualGain).toInt().coerceIn(-32768, 32767)
                                outputBytes[i * 2] = (sample and 0xff).toByte()
                                outputBytes[i * 2 + 1] = ((sample shr 8) and 0xff).toByte()
                            }
                            os.write(outputBytes, 0, totalRead * 2)
                        } else {
                            for (i in 0 until totalRead) {
                                val s = shorts[i].toInt()
                                outputBytes[i * 2] = (s and 0xff).toByte()
                                outputBytes[i * 2 + 1] = ((s shr 8) and 0xff).toByte()
                            }
                            os.write(outputBytes, 0, totalRead * 2)
                        }
                    }
                }
            }
        } catch (e: IOException) { e.printStackTrace() }
    }

    private fun applyFrequencyEnhancement(fftData: DoubleArray, n: Int) {
        fftData[0] *= 0.0
        for (k in 1 until n / 2) {
            val freq = k.toDouble() * sampleRate / n
            val factor = when {
                freq < 200 -> 0.3 + (freq / 200.0) * 0.7
                freq < 800 -> 0.8
                freq < 5000 -> 1.5
                freq < 7000 -> 1.2
                else -> 1.1
            }
            fftData[2 * k] *= factor
            fftData[2 * k + 1] *= factor
        }
    }

    private fun stopRecording() {
        isRecording = false
        isPaused = false
        timerHandler.removeCallbacks(timerRunnable)

        audioRecord?.apply {
            if (state == AudioRecord.STATE_INITIALIZED) stop()
            release()
        }
        noiseSuppressor?.release()
        audioRecord = null
        noiseSuppressor = null

        Thread {
            convertPcmToWav(filePath, wavPath, sampleRate)
            runOnUiThread {
                updateStorageInfo()
                imgRecord.setImageResource(R.drawable.ic_record)
                imgPause.setImageResource(R.drawable.ic_pause)
                imgPause.alpha = 0.3f
                Toast.makeText(this, "Saved: ${wavPath.substringAfterLast("/")}", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun convertPcmToWav(pcmPath: String, wavPath: String, sampleRate: Int) {
        val pcmFile = File(pcmPath)
        val wavFile = File(wavPath)
        if (!pcmFile.exists()) return

        val pcmDataLength = pcmFile.length()
        val header = createWavHeader(pcmDataLength, sampleRate)

        try {
            FileOutputStream(wavFile).use { out ->
                out.write(header)
                FileInputStream(pcmFile).use { `in` ->
                    val buffer = ByteArray(4096)
                    var bytesRead: Int
                    while (`in`.read(buffer).also { bytesRead = it } != -1) {
                        out.write(buffer, 0, bytesRead)
                    }
                }
            }
        } catch (e: IOException) { e.printStackTrace() }
    }

    private fun createWavHeader(pcmDataLength: Long, sampleRate: Int): ByteArray {
        val totalDataLen = pcmDataLength + 36
        val byteRate = 16 * sampleRate * 1 / 8
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        writeInt(header, 4, totalDataLen.toInt())
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        writeInt(header, 16, 16)
        writeShort(header, 20, 1)
        writeShort(header, 22, 1)
        writeInt(header, 24, sampleRate)
        writeInt(header, 28, byteRate)
        writeShort(header, 32, 2)
        writeShort(header, 34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        writeInt(header, 40, pcmDataLength.toInt())
        return header
    }

    private fun writeInt(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xff).toByte()
        buffer[offset + 1] = ((value shr 8) and 0xff).toByte()
        buffer[offset + 2] = ((value shr 16) and 0xff).toByte()
        buffer[offset + 3] = ((value shr 24) and 0xff).toByte()
    }

    private fun writeShort(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xff).toByte()
        buffer[offset + 1] = ((value shr 8) and 0xff).toByte()
    }

    private fun compressSample(sample: Double): Double {
        val threshold = 10000.0
        val ratio = 4.0
        val sampleAbs = abs(sample)
        return if (sampleAbs > threshold) {
            val excess = sampleAbs - threshold
            val compressed = threshold + excess / ratio
            sign(sample) * compressed
        } else {
            sample
        }
    }
}
