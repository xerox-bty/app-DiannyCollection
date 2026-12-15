package com.example.mobile

import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.mobile.data.auth.AuthRepository
import com.example.mobile.data.auth.FirebaseAuthRepository
import com.example.mobile.data.auth.UserRole
import com.example.mobile.databinding.ActivitySplashBinding
import com.example.mobile.util.FormatUtils

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val authRepository: AuthRepository = FirebaseAuthRepository.getInstance()
    private val handler = Handler(Looper.getMainLooper())
    private val navigateRunnable = Runnable { proceedNext() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Full-screen edge-to-edge dengan status bar & navigation bar transparan
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Pastikan teks footer tetap 32dp di atas navigation bar sistem
        val baseBottomMargin = FormatUtils.dp(this, 32)
        ViewCompat.setOnApplyWindowInsetsListener(binding.tvSplashFooter) { view, insets ->
            val navBarInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val lp = view.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                lp.bottomMargin = baseBottomMargin + navBarInset
                view.layoutParams = lp
            }
            insets
        }

        // Animasi fade-in halus (0f -> 1f, 700ms) untuk grup logo, teks, dan footer
        val interpolator = DecelerateInterpolator()
        binding.layoutSplashCenter.alpha = 0f
        binding.layoutSplashCenter.animate()
            .alpha(1f)
            .setDuration(FADE_IN_DURATION_MS)
            .setInterpolator(interpolator)
            .start()

        binding.tvSplashFooter.alpha = 0f
        binding.tvSplashFooter.animate()
            .alpha(1f)
            .setDuration(FADE_IN_DURATION_MS)
            .setInterpolator(interpolator)
            .start()

        handler.postDelayed(navigateRunnable, SPLASH_DELAY_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(navigateRunnable)
        super.onDestroy()
    }

    private fun proceedNext() {
        if (isFinishing || isDestroyed) return
        val existingUser = authRepository.getCurrentUser()
        val target = when (existingUser?.role) {
            UserRole.ADMIN -> MainActivity::class.java
            UserRole.OWNER -> OwnerMainActivity::class.java
            null -> LoginActivity::class.java
        }
        val intent = Intent(this, target)
        val options = ActivityOptions.makeCustomAnimation(
            this,
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )
        startActivity(intent, options.toBundle())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
        finish()
    }

    companion object {
        private const val FADE_IN_DURATION_MS = 700L
        private const val SPLASH_DELAY_MS = 1800L
    }
}
