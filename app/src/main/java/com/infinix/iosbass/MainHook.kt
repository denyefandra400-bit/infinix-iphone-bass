package com.infinix.iosbass

import android.media.AudioAttributes
import android.media.AudioTrack
import android.media.MediaPlayer
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class MainHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "[iPhoneBassDSP]"
        private const val MODULE_PKG = "com.infinix.iosbass"
        private const val PREFS_NAME = "ios_bass_prefs"
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == MODULE_PKG) return

        val prefs = XSharedPreferences(MODULE_PKG, PREFS_NAME)
        prefs.makeWorldReadable()

        val loadSettings = {
            prefs.reload()
            BassDspEngine.AudioSettings(
                enabled = prefs.getBoolean("enabled", true),
                preset = prefs.getInt("preset", 0),
                bassPunch = prefs.getInt("bass_punch", 75),
                subBass = prefs.getInt("sub_bass", 65),
                clarity = prefs.getInt("clarity", 55),
                loudness = prefs.getInt("loudness", 40),
                antiClip = prefs.getBoolean("anti_clip", true)
            )
        }

        try {
            XposedHelpers.findAndHookMethod(AudioTrack::class.java, "play", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val track = param.thisObject as? AudioTrack ?: return
                    val usage = try { track.audioAttributes?.usage } catch (_: Throwable) { null }
                    if (usage == AudioAttributes.USAGE_VOICE_COMMUNICATION ||
                        usage == AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING
                    ) return
                    val sid = try { track.audioSessionId } catch (_: Throwable) { 0 }
                    BassDspEngine.applyToSession(sid, loadSettings())
                }
            })

            XposedHelpers.findAndHookMethod(AudioTrack::class.java, "release", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val track = param.thisObject as? AudioTrack ?: return
                    val sid = try { track.audioSessionId } catch (_: Throwable) { 0 }
                    if (sid > 0) BassDspEngine.releaseSession(sid)
                }
            })
        } catch (t: Throwable) {
            XposedBridge.log("$TAG Hook AudioTrack err: ${t.message}")
        }

        try {
            XposedHelpers.findAndHookMethod(MediaPlayer::class.java, "start", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val mp = param.thisObject as? MediaPlayer ?: return
                    val sid = try { mp.audioSessionId } catch (_: Throwable) { 0 }
                    BassDspEngine.applyToSession(sid, loadSettings())
                }
            })

            XposedHelpers.findAndHookMethod(MediaPlayer::class.java, "release", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val mp = param.thisObject as? MediaPlayer ?: return
                    val sid = try { mp.audioSessionId } catch (_: Throwable) { 0 }
                    if (sid > 0) BassDspEngine.releaseSession(sid)
                }
            })
        } catch (t: Throwable) {
            XposedBridge.log("$TAG Hook MediaPlayer err: ${t.message}")
        }
    }
}
