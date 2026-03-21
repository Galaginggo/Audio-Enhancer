package com.example.voiceenhancer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint().apply {
        color = Color.BLACK
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
        isAntiAlias = true
    }

    private val amplitudes = mutableListOf<Float>()
    private val maxSpikes = 100 // Number of bars to show

    fun addAmplitude(amp: Float) {
        // Normalize amplitude to a 0..1 range (approximate for voice)
        val normalized = (amp / 32768f).coerceIn(0.1f, 1f)
        amplitudes.add(normalized)
        if (amplitudes.size > maxSpikes) {
            amplitudes.removeAt(0)
        }
        invalidate() // Redraw the view
    }

    fun clear() {
        amplitudes.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (amplitudes.isEmpty()) return

        val centerY = height / 2f
        val spacing = width / maxSpikes.toFloat()

        for (i in amplitudes.indices) {
            val x = i * spacing
            val spikeHeight = amplitudes[i] * (height * 0.8f)
            val startY = centerY - spikeHeight / 2f
            val stopY = centerY + spikeHeight / 2f
            canvas.drawLine(x, startY, x, stopY, paint)
        }
    }
}
