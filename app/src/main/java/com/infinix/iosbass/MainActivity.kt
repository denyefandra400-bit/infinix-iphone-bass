package com.infinix.iosbass

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private var testRunning = false
    private var testThread: Thread? = null
    private var testTrack: AudioTrack? = null

    @SuppressLint("WorldReadableFiles")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = try {
            @Suppress("DEPRECATION")
            getSharedPreferences("ios_bass_prefs", Context.MODE_WORLD_READABLE)
        } catch (_: SecurityException) {
            getSharedPreferences("ios_bass_prefs", Context.MODE_PRIVATE)
        }

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0D0F14")) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 72, 48, 64)
        }

        root.addView(TextView(this).apply {
            text = "iPhone Bass DSP"
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "LSPosed Acoustic Engine (10-Band EQ + MBC + Limiter)"
            setTextColor(Color.parseColor("#8E95A5"))
            textSize = 13f
            setPadding(0, 4, 0, 32)
        })

        val masterSwitch = Switch(this).apply {
            text = "Aktifkan Tuning Bass ala iPhone"
            setTextColor(Color.WHITE)
            textSize = 15.5f
            isChecked = prefs.getBoolean("enabled", true)
            setOnCheckedChangeListener { _, c ->
                prefs.edit().putBoolean("enabled", c).apply()
                applyToTestTrack()
            }
        }
        root.addView(masterSwitch)

        val presetLabel = TextView(this).apply {
            text = "Mode Suara (Preset)"
            setTextColor(Color.parseColor("#B0B7C6"))
            textSize = 13.5f
            setPadding(0, 34, 0, 12)
        }
        root.addView(presetLabel)

        val presetNames = listOf("iPhone Warm", "Deep Club", "Vocal+Game")
        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val presetBtns = mutableListOf<Button>()

        val refreshPresetStyle = {
            val cur = prefs.getInt("preset", 0)
            presetBtns.forEachIndexed { idx, b ->
                b.background = GradientDrawable().apply {
                    cornerRadius = 28f
                    setColor(if (idx == cur) Color.parseColor("#0A84FF") else Color.parseColor("#1C202B"))
                }
            }
        }

        presetNames.forEachIndexed { idx, label ->
            val btn = Button(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 12f
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = 12
                }
                setOnClickListener {
                    prefs.edit().putInt("preset", idx).apply()
                    refreshPresetStyle()
                    applyToTestTrack()
                }
            }
            presetBtns.add(btn)
            presetRow.addView(btn)
        }
        refreshPresetStyle()
        root.addView(presetRow)

        addSlider(root, "Bass Punch (Tendangan Bass 80-140Hz)", "bass_punch", 75)
        addSlider(root, "Sub-Bass Depth (Getaran Dalam 45Hz)", "sub_bass", 65)
        addSlider(root, "Clarity & Treble (Jernih Vokal)", "clarity", 55)
        addSlider(root, "Loudness Boost (Power Speaker)", "loudness", 40)

        val clipSwitch = Switch(this).apply {
            text = "Anti-Sember Limiter (Cegah Speaker Pecah)"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 32, 0, 28)
            isChecked = prefs.getBoolean("anti_clip", true)
            setOnCheckedChangeListener { _, c ->
                prefs.edit().putBoolean("anti_clip", c).apply()
                applyToTestTrack()
            }
        }
        root.addView(clipSwitch)

        lateinit var testBtn: Button
        testBtn = Button(this).apply {
            text = "Putar Tes Beat Bass Langsung"
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = GradientDrawable().apply {
                cornerRadius = 32f
                setColor(Color.parseColor("#30D158"))
            }
            setOnClickListener {
                if (testRunning) {
                    stopTestBeat()
                    testBtn.text = "Putar Tes Beat Bass Langsung"
                    (testBtn.background as GradientDrawable).setColor(Color.parseColor("#30D158"))
                } else {
                    startTestBeat()
                    testBtn.text = "Hentikan Tes Bass"
                    (testBtn.background as GradientDrawable).setColor(Color.parseColor("#FF453A"))
                }
            }
        }
        root.addView(testBtn)

        root.addView(TextView(this).apply {
            text = "\nCara Pakai di LSPosed:\n1. Aktifkan module 'iPhone Bass DSP' di LSPosed Manager.\n2. Di menu Scope, centang aplikasi musik/sosmed Anda (TikTok, YouTube, Spotify, Chrome, Game, dll).\n3. Tutup & buka ulang aplikasi musik tersebut.\n4. Tekan tombol hijau di atas untuk langsung dengar efek bass-nya!"
            setTextColor(Color.parseColor("#8E95A5"))
            textSize = 12.5f
            setPadding(0, 28, 0, 0)
        })

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun addSlider(parent: LinearLayout, labelPrefix: String, key: String, defVal: Int) {
        val label = TextView(this).apply {
            text = "$labelPrefix: ${prefs.getInt(key, defVal)}%"
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setPadding(0, 30, 0, 8)
        }
        val seek = SeekBar(this).apply {
            max = 100
            progress = prefs.getInt(key, defVal)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                    label.text = "$labelPrefix: $v%"
                    prefs.edit().putInt(key, v).apply()
                    applyToTestTrack()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        parent.addView(label)
        parent.addView(seek)
    }

    private fun readSettings() = BassDspEngine.AudioSettings(
        enabled = prefs.getBoolean("enabled", true),
        preset = prefs.getInt("preset", 0),
        bassPunch = prefs.getInt("bass_punch", 75),
        subBass = prefs.getInt("sub_bass", 65),
        clarity = prefs.getInt("clarity", 55),
        loudness = prefs.getInt("loudness", 40),
        antiClip = prefs.getBoolean("anti_clip", true)
    )

    private fun applyToTestTrack() {
        val sid = testTrack?.audioSessionId ?: return
        if (sid > 0) BassDspEngine.applyToSession(sid, readSettings())
    }

    private fun startTestBeat() {
        testRunning = true
        val sr = 44100
        val bufSize = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sr)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufSize.coerceAtLeast(4096))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        testTrack = track
        BassDspEngine.applyToSession(track.audioSessionId, readSettings())
        track.play()

        testThread = Thread {
            val beatSamples = sr / 2 // 120 BPM kick + sub-bass
            val pcm = ShortArray(beatSamples)
            while (testRunning) {
                for (i in 0 until beatSamples) {
                    val t = i.toDouble() / sr
                    val kickFreq = 48.0 + 95.0 * exp(-t * 28.0)
                    val kickEnv = exp(-t * 8.5)
                    val sub = sin(2.0 * Math.PI * 52.0 * t) * 0.45 * exp(-t * 2.2)
                    val hi = sin(2.0 * Math.PI * 1800.0 * t) * 0.06 * exp(-t * 45.0)
                    val sample = (sin(2.0 * Math.PI * kickFreq * t) * kickEnv * 0.72 + sub + hi).coerceIn(-0.98, 0.98)
                    pcm[i] = (sample * 32767.0).roundToInt().toShort()
                }
                if (testRunning) {
                    try { track.write(pcm, 0, pcm.size) } catch (_: Throwable) { break }
                }
            }
        }.apply { start() }
    }

    private fun stopTestBeat() {
        testRunning = false
        try { testThread?.join(300) } catch (_: Throwable) {}
        testThread = null
        testTrack?.let { t ->
            BassDspEngine.releaseSession(t.audioSessionId)
            try { t.stop(); t.release() } catch (_: Throwable) {}
        }
        testTrack = null
    }

    override fun onDestroy() {
        stopTestBeat()
        super.onDestroy()
    }
}
