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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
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

        // Use the language mirror cached in SharedPreferences so the first frame no longer
        // waits on a DataStore read. The old path still runs once for installs that have
        // never written the mirror, and fills it for the next launch.
        val cachedLanguage = LanguageManager.cachedLanguage(applicationContext)
        if (cachedLanguage != null) {
            LanguageManager.applyLanguage(cachedLanguage)
            showContent()
        } else {
            lifecycleScope.launch {
                val savedLanguage = LanguageManager.getLanguageFlow(applicationContext).first()
                LanguageManager.cacheLanguage(applicationContext, savedLanguage)
                LanguageManager.applyLanguage(savedLanguage)
                if (isFinishing || isDestroyed) return@launch
                showContent()
            }
        }
    }

    private fun showContent() {
        setContent {
            CyzerPassTheme {
                val glassBackdrop = remember { GlassBackdropController() }
                val glassEnabled = rememberGlassEnabled()
                // Blur our own content while a glass sheet/dialog is open. These
                // windows stay translucent, so the blurred vault shows through the
                // glass; on older devices the surfaces are flat and nothing blurs.
                val blurModifier = if (glassEnabled && glassBackdrop.activeCount > 0) {
                    Modifier.blur(GlassWindowBlurRadius, GlassWindowBlurRadius)
                } else {
                    Modifier
                }
                CompositionLocalProvider(LocalGlassBackdropController provides glassBackdrop) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(blurModifier)
                            .cyzerAmbientBackground()
                    ) {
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
