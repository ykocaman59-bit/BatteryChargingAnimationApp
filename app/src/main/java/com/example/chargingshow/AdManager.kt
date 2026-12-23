package com.example.chargingshow

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.ads.identifier.AdvertisingIdClient
import kotlin.concurrent.thread
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

object AdIds {
    // GERÇEK reklam birimleri (normal kullanıcılar). Boş ("") olan hiç yüklenmez.
    const val BANNER = "ca-app-pub-7977901199808833/9587054162"
    const val INTERSTITIAL = "" // AdMob'da "Geçiş reklamı" birimi açıp kimliğini buraya yaz
    const val REWARDED = ""     // AdMob'da "Ödüllü" birim açıp kimliğini buraya yaz

    // Google'ın resmi TEST birimleri (sadece aşağıdaki cihazlarda kullanılır)
    const val TEST_BANNER = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"

    // Geliştirici cihazlarının reklam kimlikleri (Ayarlar > Google > Reklamlar)
    val TEST_DEVICES = setOf("d0087496-d3e1-46a3-81eb-0ec3192da184")

    const val BLOCK_COVER_WHEN_NO_AD = false
}

object AdManager {

    private var started = false
    private var ready = false
    private var isTestDevice = false
    private val waiting = mutableListOf<() -> Unit>()

    private fun unit(real: String, test: String) = if (isTestDevice) test else real

    val bannerId get() = unit(AdIds.BANNER, AdIds.TEST_BANNER)
    private val interstitialId get() = unit(AdIds.INTERSTITIAL, AdIds.TEST_INTERSTITIAL)
    private val rewardedId get() = unit(AdIds.REWARDED, AdIds.TEST_REWARDED)

    /** Cihaz kontrolü bitince çalıştırır (bittiyse hemen). */
    fun whenReady(action: () -> Unit) {
        if (ready) action() else waiting.add(action)
    }
    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var loadingInterstitial = false
    private var loadingRewarded = false

    @Volatile
    var isShowing = false
        private set

    fun init(context: Context) {
        val app = context.applicationContext
        if (started) {
            if (ready) preload(app)
            return
        }
        started = true
        // Reklam kimliği ana iş parçacığında okunamaz
        thread {
            val adId = try {
                AdvertisingIdClient.getAdvertisingIdInfo(app).id
            } catch (e: Exception) {
                Log.w("AdManager", "Reklam kimliği okunamadı", e)
                null
            }
            Handler(Looper.getMainLooper()).post {
                isTestDevice = adId != null && adId in AdIds.TEST_DEVICES
                Log.i("AdManager", "Test cihazı: $isTestDevice")
                MobileAds.initialize(app) { }
                ready = true
                preload(app)
                waiting.forEach { it() }
                waiting.clear()
            }
        }
    }

    private fun preload(context: Context) {
        if (!ready) return
        val app = context.applicationContext
        if (interstitialId.isNotEmpty() && interstitial == null && !loadingInterstitial) {
            loadingInterstitial = true
            InterstitialAd.load(
                app, interstitialId, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitial = ad
                        loadingInterstitial = false
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitial = null
                        loadingInterstitial = false
                        Log.w("AdManager", "interstitial: ${error.message}")
                    }
                }
            )
        }
        if (rewardedId.isNotEmpty() && rewarded == null && !loadingRewarded) {
            loadingRewarded = true
            RewardedAd.load(
                app, rewardedId, AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewarded = ad
                        loadingRewarded = false
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewarded = null
                        loadingRewarded = false
                        Log.w("AdManager", "rewarded: ${error.message}")
                    }
                }
            )
        }
    }

    fun showInterstitial(activity: Activity, onDone: () -> Unit) {
        val ad = interstitial
        if (ad == null) {
            preload(activity)
            onDone()
            return
        }
        interstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowing = false
                preload(activity)
                onDone()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                isShowing = false
                preload(activity)
                onDone()
            }
        }
        isShowing = true
        try {
            ad.show(activity)
        } catch (e: Exception) {
            isShowing = false
            onDone()
        }
    }

    fun showRewarded(activity: Activity, onRewarded: () -> Unit, onUnavailable: () -> Unit) {
        val ad = rewarded
        if (ad == null) {
            preload(activity)
            onUnavailable()
            return
        }
        rewarded = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowing = false
                preload(activity)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                isShowing = false
                preload(activity)
                onUnavailable()
            }
        }
        isShowing = true
        try {
            ad.show(activity) { onRewarded() }
        } catch (e: Exception) {
            isShowing = false
            onUnavailable()
        }
    }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
