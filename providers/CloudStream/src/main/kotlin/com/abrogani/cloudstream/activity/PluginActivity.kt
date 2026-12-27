package com.abrogani.cloudstream.activity

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.abrogani.cloudstream.runtime.LoadedPlugin
import com.abrogani.cloudstream.settings.components.RemoteIcon
import com.abrogani.cloudstream.settings.components.Tile
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons
import com.abrogani.cloudstream.settings.theme.CloudStreamTheme
import com.flixclusive.core.util.log.errorLog
import com.lagradost.cloudstream3.CommonActivity
import kotlinx.coroutines.launch

internal class PluginActivity(
    private val title: String,
    private val icon: String?,
    private val plugin: LoadedPlugin,
    private val startWithSettings: Boolean,
    private val onClosed: () -> Unit,
) : AppCompatActivity() {
    private var message by mutableStateOf<String?>(null)
    private var checking by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null)
        CommonActivity.setActivityInstance(this)

        window.statusBarColor = 0xFF111111.toInt()
        window.navigationBarColor = 0xFF111111.toInt()
        setContent {
            CloudStreamTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CloudStreamColors.Background)
                        .safeDrawingPadding()
                        .padding(24.dp)
                        .animateContentSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                ) {
                    RemoteIcon(icon, CloudStreamIcons.Extension, 96.dp)
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = message ?: "Site check opens any sign-in or human check the site asks for.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CloudStreamColors.Muted,
                        textAlign = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (plugin.openSettings != null) {
                            Tile(CloudStreamIcons.Tune, "Settings", ::openSettings, Modifier.weight(1f))
                        }
                        Tile(CloudStreamIcons.Shield, "Site check", ::checkSite, Modifier.weight(1f), busy = checking)
                        Tile(CloudStreamIcons.Check, "Done", ::finish, Modifier.weight(1f), selected = true)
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
