package com.cyzer.cyzerpass

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onUserInteraction() {
        super.onUserInteraction()
        AppLockManager.notifyUserInteraction()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySecureWindowFlag()

        // Read the saved language off the main thread, then apply it before
        // composing. This replaces the previous runBlocking DataStore read.
        lifecycleScope.launch {
            val savedLanguage = LanguageManager.getLanguageFlow(applicationContext).first()
            LanguageManager.applyLanguage(savedLanguage)
            if (isFinishing || isDestroyed) return@launch

            setContent {
                CyzerPassTheme {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        val viewModel: MainViewModel = viewModel()
                        val isLocked by viewModel.isLocked.collectAsStateWithLifecycle()

                        AnimatedContent(
                            targetState = isLocked,
                            transitionSpec = {
                                fadeIn(tween(250)) togetherWith fadeOut(tween(180))
                            },
                            label = "lockTransition"
                        ) { locked ->
                            if (locked) {
                                LockScreen(
                                    onUnlocked = { /* already handled in ViewModel */ },
                                    viewModel = viewModel
                                )
                            } else {
                                PasswordApp(viewModel)
                            }
                        }
                    }
                }
            }
        }
    }
}
