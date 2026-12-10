package com.example

import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.glassestate.model.GamePhase
import com.example.glassestate.render.EstateRenderer
import com.example.glassestate.ui.*
import com.example.ui.theme.GlassEstateTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GlassEstateViewModel by viewModels()
    private var glView: GLSurfaceView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveBars()

        setContent {
            GlassEstateTheme {
                GlassEstateRoot(
                    viewModel = viewModel,
                    onGlSurfaceReady = { glView = it }
                )
            }
        }
    }

    private fun configureImmersiveBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onResume() {
        super.onResume()
        configureImmersiveBars()
        glView?.onResume()
        viewModel.onHostResume()
    }

    override fun onPause() {
        viewModel.onHostPause()
        glView?.onPause()
        super.onPause()
    }
}

@Composable
private fun GlassEstateRoot(
    viewModel: GlassEstateViewModel,
    onGlSurfaceReady: (GLSurfaceView) -> Unit
) {
    val hud by viewModel.hudState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val meta by viewModel.meta.collectAsStateWithLifecycle()
    val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()

    // Proper BackHandler for Settings, Pause, and Active Gameplay
    BackHandler(enabled = showSettings || hud.phase == GamePhase.PLAYING || hud.phase == GamePhase.PAUSED) {
        when {
            showSettings -> viewModel.closeSettings()
            hud.phase == GamePhase.PLAYING -> viewModel.pauseGame()
            hud.phase == GamePhase.PAUSED -> viewModel.resumeGame()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Live OpenGL ES 3.0 3D World Surface (also powers animated architectural backdrop on Title screen!)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    preserveEGLContextOnPause = true
                    setRenderer(EstateRenderer(ctx.applicationContext, viewModel.simulation))
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    onGlSurfaceReady(this)
                }
            }
        )

        DisposableEffect(Unit) {
            onDispose {
                viewModel.input.clearAll()
            }
        }

        // Gameplay Touch Controls & HUD
        if (hud.phase == GamePhase.PLAYING) {
            TouchControlsOverlay(
                hud = hud,
                settings = settings,
                input = viewModel.input
            )
            HudOverlay(
                hud = hud,
                settings = settings,
                onPauseClick = viewModel::pauseGame
            )
        }

        // Modal States & Screens
        when (hud.phase) {
            GamePhase.TITLE -> {
                TitleScreenOverlay(
                    meta = meta,
                    onEnterEstate = viewModel::startNewRun,
                    onOpenSettings = viewModel::openSettings
                )
            }
            GamePhase.PAUSED -> {
                PauseMenuOverlay(
                    hud = hud,
                    onResume = viewModel::resumeGame,
                    onRestartCheckpoint = viewModel::restartCheckpoint,
                    onOpenSettings = viewModel::openSettings,
                    onAbandon = viewModel::returnToTitle
                )
            }
            GamePhase.UPGRADE_SELECT -> {
                UpgradeSelectionOverlay(
                    choices = hud.upgradeChoices,
                    alertLevel = hud.alertLevel,
                    onSelect = viewModel::selectUpgrade
                )
            }
            GamePhase.VAULT_SEQUENCE -> {
                VaultSequenceOverlay(progress = hud.vaultSequenceProgress)
            }
            GamePhase.VICTORY_VAULT, GamePhase.VICTORY_EARLY_EXTRACT, GamePhase.FAILED -> {
                EndRunOverlay(
                    hud = hud,
                    onRestartCheckpoint = viewModel::restartCheckpoint,
                    onNewRun = viewModel::startNewRun,
                    onReturnTitle = viewModel::returnToTitle
                )
            }
            GamePhase.PLAYING -> Unit
        }

        // Settings & Accessibility Sheet (accessible from Title or Pause)
        if (showSettings) {
            SettingsOverlay(
                settings = settings,
                onUpdate = viewModel::updateSettings,
                onClose = viewModel::closeSettings
            )
        }
    }
}
