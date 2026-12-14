package dev.omalauncher

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize

/**
 * What the launcher does with Health Connect's data, which Health Connect opens from its permission screen and its
 * list of apps (the manifest's rationale action and VIEW_PERMISSION_USAGE alias). It must exist for Health Connect to
 * ask at all. Text only: read on a widget's tap, shown in widgets on this phone, sent nowhere by the launcher.
 */
class HealthPrivacyActivity : InstantActivity() {
    override fun create(savedInstanceState: Bundle?) {
        setInstantContent {
            OverlayPanel(stringResource(R.string.health_privacy_title), onDismiss = ::closeInstantly, contentWidth = ReadingWidth) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    BasicText(stringResource(R.string.health_privacy_body), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Body))
                }
            }
        }
    }
}
