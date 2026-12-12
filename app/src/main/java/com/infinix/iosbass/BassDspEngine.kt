package com.infinix.iosbass

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import java.util.concurrent.ConcurrentHashMap

object BassDspEngine {

    data class AudioSettings(
        val enabled: Boolean = true,
        val preset: Int = 0, // 0=iPhone Warm, 1=Deep Club, 2=Vocal+Game
        val bassPunch: Int = 75, // 0..100
        val subBass: Int = 65,   // 0..100
        val clarity: Int = 55,   // 0..100
        val loudness: Int = 40,  // 0..100
        val antiClip: Boolean = true
    )

    class SessionEffects(
        val dp: DynamicsProcessing?,
        val bassBoost: BassBoost?,
        val loudnessEnhancer: LoudnessEnhancer?
    )

    private val sessions = ConcurrentHashMap<Int, SessionEffects>()
    private val bandFreqs = floatArrayOf(45f, 80f, 140f, 250f, 500f, 1000f, 2200f, 4500f, 8000f, 14000f)

    fun applyToSession(sessionId: Int, s: AudioSettings) {
        if (sessionId <= 0) return

        if (!s.enabled) {
            sessions[sessionId]?.let {
                try { it.dp?.enabled = false } catch (_: Throwable) {}
                try { it.bassBoost?.enabled = false } catch (_: Throwable) {}
                try { it.loudnessEnhancer?.enabled = false } catch (_: Throwable) {}
            }
            return
        }

        val holder = sessions.getOrPut(sessionId) { createEffects(sessionId) }
        configureEffects(holder, s)
    }

    fun releaseSession(sessionId: Int) {
        val h = sessions.remove(sessionId) ?: return
        try { h.dp?.release() } catch (_: Throwable) {}
        try { h.bassBoost?.release() } catch (_: Throwable) {}
        try { h.loudnessEnhancer?.release() } catch (_: Throwable) {}
    }

    private fun createEffects(sessionId: Int): SessionEffects {
        val dp = try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, 10, true, 4, false, 0, true
            ).build()
            DynamicsProcessing(100, sessionId, cfg)
        } catch (_: Throwable) { null }

        val bb = try { BassBoost(100, sessionId) } catch (_: Throwable) { null }
        val le = try { LoudnessEnhancer(sessionId) } catch (_: Throwable) { null }
        return SessionEffects(dp, bb, le)
    }

    private fun configureEffects(h: SessionEffects, s: AudioSettings) {
        val subScale = s.subBass / 100f
        val punchScale = s.bassPunch / 100f
        val clarScale = s.clarity / 100f

        // Base curve per preset (dB)
        val baseCurve = when (s.preset) {
            1 -> floatArrayOf(8.5f, 10.5f, 7.5f, -2.5f, -0.5f, 1.0f, 2.0f, 2.5f, 3.5f, 3.0f) // Deep Club
            2 -> floatArrayOf(3.5f, 5.0f, 3.5f, -1.0f, 0.5f, 2.5f, 4.0f, 4.0f, 3.5f, 2.5f)   // Vocal + Game
            else -> floatArrayOf(5.5f, 8.0f, 5.5f, -1.5f, 0.0f, 1.5f, 2.5f, 2.0f, 2.5f, 2.0f) // iPhone Warm Bass
        }

        val gains = FloatArray(10)
        gains[0] = (baseCurve[0] * (0.4f + subScale * 0.9f)).coerceIn(-6f, 14f)
        gains[1] = (baseCurve[1] * (0.4f + punchScale * 0.9f)).coerceIn(-6f, 15f)
        gains[2] = (baseCurve[2] * (0.4f + punchScale * 0.8f)).coerceIn(-6f, 13f)
        gains[3] = baseCurve[3]
        gains[4] = baseCurve[4]
        gains[5] = baseCurve[5] * (0.5f + clarScale * 0.8f)
        gains[6] = baseCurve[6] * (0.5f + clarScale * 0.9f)
        gains[7] = baseCurve[7] * (0.5f + clarScale * 0.9f)
        gains[8] = baseCurve[8] * (0.4f + clarScale * 0.9f)
        gains[9] = baseCurve[9] * (0.4f + clarScale * 0.8f)

        h.dp?.let { dp ->
            try {
                val eq = DynamicsProcessing.Eq(true, true, 10)
                for (i in 0 until 10) {
                    eq.setBand(i, DynamicsProcessing.EqBand(true, bandFreqs[i], gains[i]))
                }
                dp.setPreEqAllChannelsTo(eq)

                // Multi-Band Compressor: angkat bass tebal pada volume rendah tanpa pecah
                val mbc = DynamicsProcessing.Mbc(true, true, 4)
                val bassMakeup = (1.5f + punchScale * 3.0f).coerceIn(0f, 5.0f)
                mbc.setBand(0, DynamicsProcessing.MbcBand(true, 170f, 6f, 95f, 3.2f, -19f, 6f, -65f, 1.5f, 0f, bassMakeup))
                mbc.setBand(1, DynamicsProcessing.MbcBand(true, 650f, 10f, 110f, 2.0f, -16f, 5f, -65f, 1.2f, 0f, 0.5f))
                mbc.setBand(2, DynamicsProcessing.MbcBand(true, 3800f, 8f, 90f, 2.2f, -15f, 5f, -65f, 1.2f, 0f, clarScale * 1.5f))
                mbc.setBand(3, DynamicsProcessing.MbcBand(true, 20000f, 5f, 80f, 2.0f, -14f, 5f, -65f, 1.2f, 0f, clarScale * 1.2f))
                dp.setMbcAllChannelsTo(mbc)

                // Limiter menjaga speaker Infinix tetap bersih & anti-sember
                val thresh = if (s.antiClip) -1.2f else -0.2f
                val limiter = DynamicsProcessing.Limiter(true, s.antiClip, 0, 1.0f, 60.0f, 12.0f, thresh, 0.0f)
                dp.setLimiterAllChannelsTo(limiter)
                dp.setInputGainAllChannelsTo(-1.0f)
                dp.enabled = true
            } catch (_: Throwable) {}
        }

        h.bassBoost?.let { bb ->
            try {
                if (bb.strengthSupported) {
                    val str = ((s.bassPunch * 7.5f) + (s.subBass * 2.5f)).roundToInt().coerceIn(0, 1000).toShort()
                    bb.setStrength(str)
                }
                bb.enabled = s.bassPunch > 5
            } catch (_: Throwable) {}
        }

        h.loudnessEnhancer?.let { le ->
            try {
                val gainMb = (s.loudness * 7.5f).roundToInt().coerceIn(0, 750)
                le.setTargetGain(gainMb)
                le.enabled = s.loudness > 5
            } catch (_: Throwable) {}
        }
    }

    private fun Float.roundToInt() = kotlin.math.roundToInt(this)
}
