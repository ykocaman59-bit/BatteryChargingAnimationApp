package com.example.chargingshow

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * AdMob reklam kimlikleri.
 *
 * ÖNEMLİ: Aşağıdaki iki kimlik Google'ın TEST reklam kimlikleridir (güvenli, para kazandırmaz).
 * AdMob'da "Geçiş reklamı (Interstitial)" ve "Ödüllü (Rewarded)" reklam birimi oluşturup
 * kendi kimliklerini buraya yapıştır, sonra Play Store'a öyle yükle.
 * Uygulama kimliği (ca-app-pub-...~4909442553) AndroidManifest.xml içinde.
 */
object AdIds {
    const val INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712" // TEST
    const val REWARDED = "ca-app-pub-3940256099942544/5224354917"     // TEST

    /** true: reklam yüklenemezse (internet yok vb.) kapak YİNE DE uygulanmaz. false: uygulanır. */
    const val BLOCK_COVER_WHEN_NO_AD = false
}

object AdManager {

    private var started = false
    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var loadingInterstitial = false
    private var loadingRewarded = false

    /** Şu an tam ekran reklam açık mı? (Launcher reklam sırasında pencerelerini sıfırlamasın diye) */
    @Volatile
    var isShowing = false
        private set

    fun init(context: Context) {
        val app = context.applicationContext
        if (!started) {
            started = true
            MobileAds.initialize(app) { }
        }
        preload(app)
    }

    private fun preload(context: Context) {
        val app = context.applicationContext
        if (interstitial == null && !loadingInterstitial) {
            loadingInterstitial = true
            InterstitialAd.load(
                app, AdIds.INTERSTITIAL, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitial = ad
                        loadingInterstitial = false
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitial = null
                        loadingInterstitial = false
                    }
                }
            )
        }
        if (rewarded == null && !loadingRewarded) {
            loadingRewarded = true
            RewardedAd.load(
                app, AdIds.REWARDED, AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewarded = ad
                        loadingRewarded = false
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewarded = null
                        loadingRewarded = false
                    }
                }
            )
        }
    }

    /**
     * Geçiş reklamı gösterir; reklam kapanınca (ya da reklam yoksa hemen) [onDone] çalışır.
     * Reklam yüklü değilse kullanıcı bekletilmez.
     */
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

    /**
     * Ödüllü reklam: izlenip ödül kazanılırsa [onRewarded]; reklam hiç gösterilemezse [onUnavailable].
     * Kullanıcı reklamı yarıda kapatırsa ikisi de çalışmaz.
     */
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
