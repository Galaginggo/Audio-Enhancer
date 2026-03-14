package com.example.voiceenhancer

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Bundle
import android.media.MediaRecorder
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import android.media.audiofx.NoiseSuppressor
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat


class MainActivity : AppCompatActivity() {
    private lateinit var filePath: String
    private lateinit var wavPath: String
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var isRecording = false
    private val sampleRate = 44100
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val minBufferSize = AudioRecord.getMinBufferSize(
        sampleRate,
        channelConfig,
        audioFormat
    ).coerceAtLeast(sampleRate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val recordBtn = findViewById<Button>(R.id.btnRecord)
        val stopBtn = findViewById<Button>(R.id.btnStop)

        // Using externalCacheDir to avoid permission issues on Android 13+ (SDK 33+)
        filePath = "${externalCacheDir?.absolutePath}/voice_enhanced.pcm"
        wavPath = "${externalCacheDir?.absolutePath}/voice_enhanced.wav"

        recordBtn.setOnClickListener {
            if (ActivityCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 100)
                return@setOnClickListener
            }
            startRecording()
        }

        stopBtn.setOnClickListener {
            stopRecording()
        }
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun startRecording() {

        if (isRecording) return

        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            audioFormat,
            minBufferSize
        )

        val sessionId = audioRecord!!.audioSessionId
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(sessionId)
            noiseSuppressor?.enabled = true
        }

        audioRecord?.startRecording()
        isRecording = true

        Thread {
            writeAudioDataToFile()
        }.start()
    }

    private fun writeAudioDataToFile() {
        val data = ByteArray(minBufferSize)
        val file = File(filePath)
        var os: FileOutputStream?
        try {
            os = FileOutputStream(file)
            while (isRecording) {
                val read = audioRecord?.read(data, 0, minBufferSize) ?: 0
                if (read > 0) {
                    os.write(data, 0, read)
                }
            }
            os.close()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    private fun stopRecording() {
        isRecording = false

        audioRecord?.apply {
            if (state == AudioRecord.STATE_INITIALIZED) {
                stop()
            }
            release()
        }

        noiseSuppressor?.release()

        audioRecord = null
        noiseSuppressor = null

        convertPcmToWav(filePath, wavPath, sampleRate) // Pass it here

    }
}

private fun convertPcmToWav(pcmPath: String, wavPath: String, sampleRate: Int) {
    val pcmFile = File(pcmPath)
    val wavFile = File(wavPath)

    val pcmData = pcmFile.readBytes()

    val totalDataLen = pcmData.size + 36
    val byteRate = 16 * sampleRate * 1 / 8

    val header = ByteArray(44)

    header[0] = 'R'.code.toByte()
    header[1] = 'I'.code.toByte()
    header[2] = 'F'.code.toByte()
    header[3] = 'F'.code.toByte()

    writeInt(header, 4, totalDataLen)
    header[8] = 'W'.code.toByte()
    header[9] = 'A'.code.toByte()
    header[10] = 'V'.code.toByte()
    header[11] = 'E'.code.toByte()

    header[12] = 'f'.code.toByte()
    header[13] = 'm'.code.toByte()
    header[14] = 't'.code.toByte()
    header[15] = ' '.code.toByte()

    writeInt(header, 16, 16)
    writeShort(header, 20, 1)
    writeShort(header, 22, 1)
    writeInt(header, 24, sampleRate)
    writeInt(header, 28, byteRate)
    writeShort(header, 32, 2)
    writeShort(header, 34, 16)

    header[36] = 'd'.code.toByte()
    header[37] = 'a'.code.toByte()
    header[38] = 't'.code.toByte()
    header[39] = 'a'.code.toByte()

    writeInt(header, 40, pcmData.size)

    val output = FileOutputStream(wavFile)

    output.write(header)
    output.write(pcmData)
    output.close()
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