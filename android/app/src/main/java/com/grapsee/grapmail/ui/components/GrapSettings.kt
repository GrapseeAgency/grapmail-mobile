package com.grapsee.grapmail.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grapsee.grapmail.R
import com.grapsee.grapmail.ui.theme.LocalPalette

enum class GrapIconTone { Blue, Mint, Amber, Neutral }

@Composable
fun GrapIconBadge(glyph: GrapGlyph, tone: GrapIconTone, compact: Boolean = false) {
    val palette = LocalPalette.current
    val (fill, ink) = when (tone) {
        GrapIconTone.Blue -> palette.infoFill to palette.primaryText
        GrapIconTone.Mint -> palette.successChipBg to palette.successInk
        GrapIconTone.Amber -> palette.warnChipBg to palette.warnInk
        GrapIconTone.Neutral -> palette.cardAlt to palette.textSecondary
    }
    Box(
        Modifier.size(if (compact) 32.dp else 44.dp)
            .background(fill, RoundedCornerShape(if (compact) 11.dp else 15.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(glyph.vector, null, tint = ink, modifier = Modifier.size(if (compact) 17.dp else 23.dp))
    }
}

@Composable
fun GrapSettingsIdentity(address: String) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    val compact = gmPrefersStackedRows()
    Row(
        Modifier.fillMaxWidth().background(palette.softFill, shape)
            .border(1.dp, palette.borderSoft, shape).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
    ) {
        GrapIconBadge(GrapGlyph.Mail, GrapIconTone.Blue, compact)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.mail_settings_grapmail_address), color = palette.textSecondary, fontSize = 13.sp)
            Text(address, color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun GrapSettingsGroup(
    key: String,
    glyph: GrapGlyph,
    tone: GrapIconTone,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(20.dp)
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    val stateLabel = stringResource(if (expanded) R.string.mail_settings_expanded else R.string.mail_settings_collapsed)
    val compact = gmPrefersStackedRows()
    Column(Modifier.fillMaxWidth().clip(shape).background(palette.card).border(1.dp, palette.borderSoft, shape)) {
        Row(
            Modifier.fillMaxWidth().testTag("mail-settings-group-$key")
                .semantics { stateDescription = stateLabel }
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
        ) {
            GrapIconBadge(glyph, tone, compact)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                Text(subtitle, fontSize = 13.sp, color = palette.textSecondary)
            }
            Icon(GrapGlyph.Expand.vector, null, tint = palette.textSecondary,
                modifier = Modifier.size(18.dp).rotate(if (expanded) 180f else 0f))
        }
        if (expanded) {
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = palette.borderSoft)
            Column(Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable
fun GrapSettingsAction(
    glyph: GrapGlyph,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.textPrimary,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(palette.card).border(1.dp, palette.borderSoft, shape)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(glyph.vector, null, tint = color, modifier = Modifier.size(20.dp))
        Text(label, color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
