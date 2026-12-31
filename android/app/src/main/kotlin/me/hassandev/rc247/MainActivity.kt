package me.hassandev.rc247

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import me.hassandev.rc247.ui.App

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()
    private val updater by lazy { Updater.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        updater.schedule()
        StorageAlerts.schedule(this)
        if (savedInstanceState == null) openWarning(intent)
        setContent { App(model, updater) }
        lifecycleScope.launch {
            // Android only lets a visible app open another one, so a session that gets ready in
            // the background opens on the way back here.
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.state.collect { state ->
                    state.opening?.let {
                        model.opened()
                        openClaude(it.link)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openWarning(intent)
    }

    private fun openWarning(intent: Intent) {
        intent.getStringExtra(StorageAlerts.HOST)?.let(model::showLowStorage)
    }

    override fun onStart() {
        super.onStart()
        model.refresh()
        model.resumeStorage()
        updater.onShown()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            model.pauseStorage()
            updater.onHidden()
        }
    }

    private fun openClaude(link: String?) {
        val app = packageManager.getLaunchIntentForPackage(CLAUDE)
        if (link == null) {
            if (app != null) startActivity(app) else model.say("Started. Open it from claude.ai/code")
            return
        }
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            // The Claude app if it's installed and takes this link, otherwise the browser.
            startActivity(Intent(view).setPackage(CLAUDE))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(view)
            } catch (_: ActivityNotFoundException) {
                model.say("Started. Install the Claude app to open it")
            }
        }
    }

    private companion object {
        const val CLAUDE = "com.anthropic.claude"
    }
}
