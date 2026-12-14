package com.grapsee.grapmail.ui.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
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

internal enum class SettingsPage(val label: Int, val art: Int, val tile: Int = 0, val tint: Long = 0) {
    Home(R.string.mail_settings_settings, R.drawable.gm_tile_plane),
    Account(R.string.mail_settings_group_account, R.drawable.gm_fold_account),
    Mail(R.string.mail_settings_group_mail, R.drawable.gm_fold_mail, R.drawable.gm_tile_mail, 0xFFDBE5FF),
    Notifications(R.string.mail_settings_group_notifications, R.drawable.gm_fold_notifications, R.drawable.gm_tile_notifications, 0xFFFFF4CF),
    Privacy(R.string.mail_settings_group_privacy, R.drawable.gm_fold_privacy, R.drawable.gm_tile_privacy, 0xFFDDF9F1),
    Device(R.string.mail_settings_group_device, R.drawable.gm_fold_device, R.drawable.gm_tile_device, 0xFFEAE4FF),
    Tools(R.string.mail_settings_group_tools, R.drawable.gm_fold_tools),
    Help(R.string.mail_settings_help_support, R.drawable.gm_fold_help)
}

@Composable
internal fun SettingsCanvas(page: SettingsPage, onBack: () -> Unit, search: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    SettingsFrame(page.label, page.art, onBack, home = page == SettingsPage.Home, search = search, content = content)
}

@Composable
internal fun SettingsFrame(
    label: Int, art: Int, onBack: () -> Unit, home: Boolean = false,
    search: (() -> Unit)? = null, scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsFrame(stringResource(label), art, onBack, home, search, scroll, content)
}

@Composable
internal fun SettingsFrame(
    title: String, art: Int, onBack: () -> Unit, home: Boolean = false,
    search: (() -> Unit)? = null, scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Keep list actions reachable above the keyboard and in landscape.
    val compact = !scroll && (gmIsShortWindow() || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f)
    val p = LocalPalette.current
    val paper = if (p.isDark) p.bg else if (home) Color(0xFFF5F8FF) else Color(0xFFECF2FC)
    Column(Modifier.fillMaxSize().background(paper).statusBarsPadding().navigationBarsPadding().imePadding().gmMaxWidth(GMLayout.Form)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(GrapGlyph.Back.vector, stringResource(R.string.mail_common_back), tint = p.textPrimary) }
            Text(if (home || compact) title else "GrapMail", Modifier.weight(1f),
                fontSize = if (home) 27.sp else 17.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
            if (search != null) IconButton(onClick = search) {
                Icon(GrapGlyph.Search.vector, stringResource(R.string.settings_search), tint = p.textPrimary)
            }
        }
        OfflineBanner()
        androidx.compose.runtime.key(art, search != null) {
            Column(Modifier.weight(1f).fillMaxWidth()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 14.dp).padding(top = 8.dp, bottom = 28.dp)) {
                if (!home && !compact) Row(Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val size = if (title.length > 11) 30 else 36
                    Text(title, Modifier.weight(1f).semantics { heading() }, fontWeight = FontWeight.Bold,
                        fontSize = size.sp, lineHeight = (size + 3).sp, letterSpacing = (-1).sp, color = p.textPrimary)
                    Image(painterResource(art), null, Modifier.fillMaxWidth(.33f).aspectRatio(1.37f))
                }
                content()
            }
        }
    }
}

@Composable
internal fun SettingsProfile(name: String?, address: String, photo: ByteArray?, onOpen: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val title = name?.takeIf { it.isNotBlank() } ?: address.substringBefore('@')
    val surface = if (onOpen != null) Modifier.clip(RoundedCornerShape(22.dp)).background(p.infoFill)
        .testTag("mail-settings-group-account").clickable(role = Role.Button, onClick = onOpen) else Modifier
    Row(Modifier.fillMaxWidth().then(surface).padding(horizontal = if (onOpen == null) 6.dp else 13.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        androidx.compose.runtime.key(address) {
            com.grapsee.grapmail.ui.screens.mail.AccountPhoto(photo, title, address, if (onOpen == null) 62.dp else 56.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 20.sp, color = p.textPrimary, fontWeight = FontWeight.Bold)
            Text(address, fontSize = 14.sp, color = p.textSecondary)
        }
        if (onOpen != null) {
            if (!gmPrefersStackedRows()) Image(painterResource(R.drawable.gm_tile_plane), null, Modifier.width(64.dp).aspectRatio(1.4f))
            Text("↗", Modifier.align(Alignment.Top), fontSize = 19.sp, color = p.primaryText)
        }
    }
}

@Composable
internal fun SettingsTiles(open: (SettingsPage) -> Unit) {
    val p = LocalPalette.current
    val stacked = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 320 ||
        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.35f
    Spacer(Modifier.height(20.dp))
    SettingsPage.entries.filter { it.tile != 0 }.chunked(if (stacked) 1 else 2).forEach { pair ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { item ->
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))
                    .background(if (p.isDark) Color(item.tint).copy(alpha = .15f) else Color(item.tint))
                    .testTag("mail-settings-group-" + item.name.lowercase())
                    .clickable(role = Role.Button) { open(item) }.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(item.label), Modifier.weight(1f), color = p.textPrimary,
                            fontSize = if (item == SettingsPage.Privacy) 14.sp else 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.35).sp)
                        Text("↗", fontSize = 18.sp, color = p.primaryText)
                    }
                    Image(painterResource(item.tile), null, Modifier.fillMaxWidth().height(102.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun SettingsCard(label: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    if (label != null) SettingsHeading(label)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.card), content = content)
    Spacer(Modifier.height(12.dp))
}

@Composable
internal fun SettingsHeading(label: Int) {
    Text(stringResource(label), Modifier.padding(start = 6.dp, top = 6.dp, bottom = 10.dp).semantics { heading() },
        color = LocalPalette.current.textSecondary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
}

@Composable
internal fun SettingsLine(icon: ImageVector, title: String, subtitle: String = "", checked: Boolean? = null,
    destructive: Boolean = false, external: Boolean = false, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val action = when {
        checked != null -> Modifier.toggleable(checked, enabled = onClick != null, role = Role.Switch) { onClick?.invoke() }
        onClick != null -> Modifier.clickable(role = Role.Button, onClick = onClick)
        else -> Modifier
    }
    Row(modifier.fillMaxWidth().then(action).heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(23.dp), tint = if (destructive) p.error else if (p.isDark) p.primaryText else Color(0xFF112FA4))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = if (destructive) p.error else p.textPrimary)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 13.sp, lineHeight = 17.sp, color = p.textSecondary)
        }
        if (checked != null) Switch(checked, onCheckedChange = null, enabled = onClick != null,
            colors = SwitchDefaults.colors(checkedTrackColor = p.primarySolid))
        else if (external) Text("↗", color = p.textSecondary, fontSize = 18.sp)
        else if (onClick != null && !destructive) Icon(GrapGlyph.Chevron.vector, null, Modifier.size(16.dp), tint = p.textSecondary)
    }
    if (!destructive) HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = .5.dp, color = p.borderSoft)
}

@Composable
internal fun SettingsDetail(title: String, value: String) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, Modifier.weight(1f), fontSize = 15.sp, color = p.textPrimary)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (value.equals("active", ignoreCase = true)) {
                Box(Modifier.size(8.dp).background(p.successInk, CircleShape))
                Spacer(Modifier.width(6.dp))
            }
            Text(value, textAlign = androidx.compose.ui.text.style.TextAlign.End, fontSize = 14.sp, color = p.textSecondary)
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = .5.dp, color = p.borderSoft)
}

@Composable
internal fun SettingsPanel(
    title: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.card)
        .padding(16.dp)) {
        if (title != null) {
            Text(stringResource(title), Modifier.semantics { heading() }.padding(bottom = 8.dp),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
        }
        content()
    }
    Spacer(Modifier.height(12.dp))
}
