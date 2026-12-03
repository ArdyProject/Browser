package com.ardy.zerotrace

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import com.ardy.zerotrace.databinding.ActivitySplashBinding

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AdBlocker.init(applicationContext)
        PrivacyCleaner.wipeAll(applicationContext, null)

        binding.progressSplash.progress = 25
        binding.tvLoadingStatus.text = "Mengaktifkan mode tanpa jejak..."

        handler.postDelayed({
            binding.progressSplash.setProgressCompat(65, true)
            binding.tvLoadingStatus.text = "Memuat pemblokir iklan bawaan..."
        }, 450)

        handler.postDelayed({
            binding.progressSplash.setProgressCompat(100, true)
            binding.tvLoadingStatus.text = "Siap digunakan!"
        }, 900)

        handler.postDelayed({
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                intent?.data?.let { data = it }
            }
            startActivity(launchIntent)
            finish()
        }, 1250)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
