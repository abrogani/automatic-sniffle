package com.abrogani.cs3.activity

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.abrogani.cs3.runtime.LoadedPlugin
import com.flixclusive.core.util.log.errorLog
import com.lagradost.cloudstream3.CommonActivity
import kotlinx.coroutines.launch

internal class PluginActivity(
    private val title: String,
    private val plugin: LoadedPlugin,
    private val startWithSettings: Boolean,
    private val onClosed: () -> Unit,
) : AppCompatActivity() {
    private var message by mutableStateOf<String?>(null)
    private var checking by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null)
        CommonActivity.setActivityInstance(this)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .safeDrawingPadding()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(text = title, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "Some sites ask you to sign in or prove you're human. " +
                                "\"Check site access\" opens the plugin's site so it can show that request here.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        message?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }

                        if (plugin.openSettings != null) {
                            Button(onClick = ::openSettings, modifier = Modifier.fillMaxWidth()) {
                                Text("Open settings")
                            }
                        }
                        OutlinedButton(
                            onClick = ::checkSite,
                            enabled = !checking,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (checking) "Checking..." else "Check site access")
                        }
                        TextButton(onClick = ::finish, modifier = Modifier.fillMaxWidth()) {
                            Text("Done")
                        }
                    }
                }
            }
        }

        if (startWithSettings) window.decorView.post(::openSettings)
    }

    override fun onResume() {
        super.onResume()
        CommonActivity.setActivityInstance(this)
    }

    override fun onDestroy() {
        if (CommonActivity.activity === this) CommonActivity.setActivityInstance(null)
        super.onDestroy()
        onClosed()
    }

    private fun openSettings() {
        if (isFinishing || isDestroyed) return
        val open = plugin.openSettings
        if (open == null) {
            message = "This plugin has no settings"
            return
        }

        try {
            open(this)
        } catch (e: Throwable) {
            errorLog(e)
            message = "This plugin's settings can't be opened on this version"
        }
    }

    private fun checkSite() {
        checking = true
        message = null
        lifecycleScope.launch {
            message = SiteCheck.run(plugin)
            checking = false
        }
    }
}
