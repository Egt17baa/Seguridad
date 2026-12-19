// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui.screens

import app.seguridad.settings.APPEARANCE_TITLE
import app.seguridad.settings.HIGH_CONTRAST
import app.seguridad.settings.HIGH_CONTRAST_SHORT
import app.seguridad.settings.REDUCE_TRANSPARENCY
import app.seguridad.settings.REDUCE_TRANSPARENCY_SHORT
import app.seguridad.settings.SettingItem
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seguridad.android.FilterObscuredTouches
import app.seguridad.settings.CUSTOM_HUES
import app.seguridad.settings.CustomPalette
import app.seguridad.settings.GlassLevel
import app.seguridad.settings.PaletteId
import app.seguridad.settings.Settings
import app.seguridad.settings.SettingsStore
import app.seguridad.settings.ThemeMode
import app.seguridad.settings.ThemeStyle
import app.seguridad.ui.theme.AlertDialog
import app.seguridad.ui.theme.BackScaffold
import app.seguridad.ui.theme.GlassPanel
import app.seguridad.ui.theme.Look
import app.seguridad.ui.theme.currentLook
import app.seguridad.ui.theme.PanelLevel
import app.seguridad.ui.theme.ProvideLook
import app.seguridad.ui.theme.SectionShape
import app.seguridad.ui.theme.fixContrast
import app.seguridad.ui.theme.hueName
import app.seguridad.ui.theme.hueSwatch
import app.seguridad.ui.theme.isDarkTheme
import app.seguridad.ui.theme.label
import app.seguridad.ui.theme.lookFor
import app.seguridad.ui.theme.TRANSPARENT_MIN_SDK
import app.seguridad.ui.theme.offeredStyles
import app.seguridad.ui.theme.shownPalette
import app.seguridad.ui.theme.shownStyle
import app.seguridad.vault.TagColor
import app.seguridad.vault.TagPalette
import kotlinx.coroutines.launch

// 2.0, task 5 bis: the texts of Ajustes → «Aspecto» (minimal text, M-3: a line on view, the rest under «Más información»).
// «Cristal» is only the name of a style here (O-C4); the blur is said to work from Android 12; nothing promises contrast
// as a guarantee (O-C6); the wallpaper's colours as O-C5 words them.
// 2.1, Aspecto (task 4): the five lines and the folded texts are the §4 of the Abogado's opinion, word for word
// (sdd-2.1/abogado-2.1-aspecto.md): the blur only of the three translucent styles (O-A5), «la imagen del fondo de
// pantalla» and «atenuado» for «Transparente», no promise of contrast, no other system's look named (O-A1).
// Branch review (24-11-2026), for truth: the wallpaper is never blurred (owner decision), it is not shown in multi-window
// (I-1), and STYLE_MORE says again what 2.0 said («el fondo de la app que tienen detrás»); for the Abogado's final review.
internal const val STYLE_SOLID_SHORT = "Sólido: paneles opacos sobre un fondo liso, sin transparencias."
internal const val STYLE_GRADIENT_SHORT = "Degradado: paneles opacos, sin transparencias, sobre un fondo de color en degradado."
internal const val STYLE_GLASS_SHORT = "Cristal: paneles translúcidos sobre un fondo de color."
internal const val STYLE_GLASS_STRONG_SHORT = "Vidrio: como «Cristal», con paneles más translúcidos y bordes iluminados."
internal const val STYLE_TRANSPARENT_SHORT = "Transparente: deja ver, atenuado, el fondo de pantalla del móvil detrás de la app."
// 2.1.1, task 4 (O-6 of sdd-2.1.1/abogado-2.1.1-diseno.md, rewritten for the owner's option B): the bottom bar floats over the
// app's background, never over the content, and from Android 12 blurs that background like the other bars. It does not say
// the capsule is «always» more translucent (with «Personalizado» or the wallpaper colours it is only never more opaque than the
// 2.1 bar) nor that the pill «se funde»; for the Abogado's final review.
internal const val STYLE_MORE = "En «Cristal», «Vidrio» y «Transparente», la barra de abajo flota sobre el fondo de la app. Desde Android 12, " +
    "esa barra, las demás barras y los diálogos difuminan el fondo de la app que tienen detrás; en Android 8 a 11 son más opacos. " +
    "«Degradado» tiene la misma barra flotante, opaca. «Degradado» y «Sólido» no tienen transparencias. «Reducir transparencias» " +
    "y «Alto contraste» hacen opacos todos los paneles, y «Alto contraste» quita también los bordes iluminados de «Vidrio»."
internal const val STYLE_TRANSPARENT_MORE = "La app no lee la imagen del fondo de pantalla ni pide permisos: Android la dibuja detrás " +
    "de la app. Se ve nítida, atenuada por una capa de color. Quien mire la pantalla verá también tu fondo de pantalla. " +
    "Con un fondo de pantalla animado, el móvil puede gastar algo más de batería. En pantalla dividida o en una ventana " +
    "flotante, el fondo de pantalla no se ve. Como en toda la app, sin capturas de pantalla. Con «Reducir transparencias» " +
    "o «Alto contraste», el fondo de pantalla deja de verse."
internal const val WALLPAPER_SHORT = "Usa los colores que Android calcula del fondo de pantalla (desde Android 12)."
internal const val WALLPAPER_MORE = "La app no lee la imagen del fondo de pantalla ni pide permisos. Ajusta los tonos para que el texto tenga contraste suficiente."
internal const val WALLPAPER_FROM_12 = "«Colores del fondo de pantalla», desde Android 12."
// F-1 of the final audit (owner decision (b), 24-11-2026): «Transparente» only from Android 14; for the Abogado's final review.
internal const val TRANSPARENT_FROM_14 = "«Transparente», desde Android 14."
internal const val CUSTOM_SHORT = "Elige el acento, el fondo y la intensidad del cristal, y pulsa «Aplicar»."
// R-A5: the intensity of the glass sets the panels of the three translucent styles (Palettes.kt, `nominal`).
internal const val CUSTOM_MORE = "La app ajusta los tonos para que el texto tenga contraste suficiente. La vista previa enseña el cambio antes de aplicarlo. " +
    "La intensidad del cristal se aplica a «Cristal», «Vidrio» y «Transparente»."
internal const val CUSTOM_ACCENT = "Acento"
internal const val CUSTOM_BACKGROUND = "Fondo"
internal const val CUSTOM_GLASS = "Intensidad del cristal"
internal const val CUSTOM_APPLY = "Aplicar"
internal const val PREVIEW_TITLE = "Vista previa"
internal const val PREVIEW_DESCRIPTION = "Vista previa del aspecto elegido, con datos de ejemplo"
internal const val PREVIEW_BAR = "Bóveda"
internal const val PREVIEW_ENTRY = "Ejemplo"
internal const val PREVIEW_LINE = "usuario@ejemplo.com"
internal const val PREVIEW_TAG = "#trabajo"
internal const val PREVIEW_BUTTON = "Botón"

/** R-C8: the one line after updating, with «Entendido» ([app.seguridad.settings.AppearanceNotice]). */
internal const val APPEARANCE_NOTICE = "Aspecto nuevo. Para volver a uno sin transparencias: Ajustes → Aspecto → «Sólido»."
internal const val APPEARANCE_NOTICE_OK = "Entendido"

/** The line on view under the styles: the one of [style]. */
internal fun styleShort(style: ThemeStyle): String = when (style) {
    ThemeStyle.SOLID -> STYLE_SOLID_SHORT
    ThemeStyle.GRADIENT -> STYLE_GRADIENT_SHORT
    ThemeStyle.GLASS -> STYLE_GLASS_SHORT
    ThemeStyle.GLASS_STRONG -> STYLE_GLASS_STRONG_SHORT
    ThemeStyle.TRANSPARENT -> STYLE_TRANSPARENT_SHORT
}

/** What «Más información» under the styles holds with [style] chosen (M-3): the blur, and with «Transparente» its own text. */
internal fun styleMore(style: ThemeStyle): List<String> =
    if (style == ThemeStyle.TRANSPARENT) listOf(STYLE_MORE, STYLE_TRANSPARENT_MORE) else listOf(STYLE_MORE)

private fun ThemeMode.modeLabel() = when (this) {
    ThemeMode.DARK -> "Oscuro"
    ThemeMode.LIGHT -> "Claro"
    ThemeMode.SYSTEM -> "Como el sistema"
}

/** The line of Ajustes that sums up the look: «Cristal · Noche · Oscuro». */
internal fun appearanceSummary(s: Settings, sdk: Int = Build.VERSION.SDK_INT): String =
    "${shownStyle(s.style, sdk).label()} · ${shownPalette(s.palette, s.custom, sdk).label()} · ${s.theme.modeLabel()}"

/**
 * Ajustes → «Aspecto»: the mode, the style, the palette («Personalizado» with its preview before it is applied),
 * «Reducir transparencias» and «Alto contraste». Everything here is the look only, saved in Settings (never a secret);
 * the draft of «Personalizado» is three small numbers, so it may survive a rotation in the saved state.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(store: SettingsStore, onBack: () -> Unit) {
    val settings by store.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // Review M-3: a failed save is told as in Ajustes (a snackbar, which shows wherever the user is in the screen).
    val snackbar = remember { SnackbarHostState() }
    fun change(onSaved: () -> Unit = {}, f: (Settings) -> Settings) {
        scope.launch {
            try {
                store.update(f)
            } catch (e: Exception) {
                snackbar.showSnackbar(SETTING_SAVE_FAILED)
                return@launch
            }
            onSaved()
        }
    }
    val saved = settings.custom ?: CustomPalette(accentHue = 1, backgroundHue = 8, glass = GlassLevel.MEDIUM)
    var editing by rememberSaveable { mutableStateOf(false) }
    var accent by rememberSaveable { mutableIntStateOf(saved.accentHue) }
    var background by rememberSaveable { mutableIntStateOf(saved.backgroundHue) }
    var glass by rememberSaveable { mutableStateOf(saved.glass) }
    val draft = remember(accent, background, glass) { fixContrast(CustomPalette(accent, background, glass)) }
    val customOpen = editing || (settings.palette == PaletteId.CUSTOM && settings.custom != null)
    val wallpaperOffered = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    BackScaffold(APPEARANCE_TITLE, onBack, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Preview(settings, if (customOpen) draft else null)
            Section(SettingItem.MODE.title) {
                Choices(ThemeMode.entries, settings.theme, { it.modeLabel() }) { v -> change { it.copy(theme = v) } }
            }
            Section(SettingItem.STYLE.title) {
                // F-1, owner decision (b): «Transparente» only from Android 14; a saved one is shown as it is drawn
                // («Cristal») before it, and stays saved until another style is chosen here.
                val shownStyle = shownStyle(settings.style, Build.VERSION.SDK_INT)
                Choices(offeredStyles(Build.VERSION.SDK_INT), shownStyle, { it.label() }) { v -> change { it.copy(style = v) } }
                // TalkBack reads the new line when a style is chosen (review of task 4); the Box does not change its look.
                Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { Hint(styleShort(shownStyle)) }
                MoreInfo { styleMore(shownStyle).forEach { Hint(it) } }
                if (Build.VERSION.SDK_INT < TRANSPARENT_MIN_SDK) Hint(TRANSPARENT_FROM_14)
            }
            Section(SettingItem.PALETTE.title) {
                val offered = PaletteId.entries.filter { it != PaletteId.WALLPAPER || wallpaperOffered }
                // Review M-5: what is drawn is what is marked (the wallpaper's colours before Android 12, or a
                // «Personalizado» without tones, are drawn as «Noche»).
                val shown = if (customOpen) PaletteId.CUSTOM else shownPalette(settings.palette, settings.custom, Build.VERSION.SDK_INT)
                Choices(offered, shown, { it.label() }) { v ->
                    if (v == PaletteId.CUSTOM) {
                        editing = true
                    } else {
                        editing = false
                        change { it.copy(palette = v) }
                    }
                }
                if (shown == PaletteId.WALLPAPER) {
                    Hint(WALLPAPER_SHORT)
                    MoreInfo { Hint(WALLPAPER_MORE) }
                }
                if (!wallpaperOffered) Hint(WALLPAPER_FROM_12)
            }
            if (customOpen) {
                Section(PaletteId.CUSTOM.label()) {
                    Hint(CUSTOM_SHORT)
                    MoreInfo { Hint(CUSTOM_MORE) }
                    Text(CUSTOM_ACCENT, style = MaterialTheme.typography.labelLarge)
                    Tones(accent) { accent = it }
                    Text(CUSTOM_BACKGROUND, style = MaterialTheme.typography.labelLarge)
                    Tones(background) { background = it }
                    Text(CUSTOM_GLASS, style = MaterialTheme.typography.labelLarge)
                    Choices(GlassLevel.entries, glass, { it.label() }) { glass = it }
                    val applied = settings.palette == PaletteId.CUSTOM && settings.custom == draft
                    Button(
                        // Review M-3: the editor closes only once the palette is saved; a failure keeps the draft on screen.
                        onClick = { change(onSaved = { editing = false }) { it.copy(palette = PaletteId.CUSTOM, custom = draft) } },
                        enabled = !applied,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(CUSTOM_APPLY) }
                }
            }
            // Review M-4: a title of its own for both switches.
            Section(SettingItem.TRANSPARENCY.title) {
                // «Alto contraste» turns it on: the switch shows it on, and it cannot be turned off while that is on.
                SwitchRow(REDUCE_TRANSPARENCY, settings.reduceTransparency || settings.highContrast, enabled = !settings.highContrast) { v ->
                    change { it.copy(reduceTransparency = v) }
                }
                Hint(REDUCE_TRANSPARENCY_SHORT)
                SwitchRow(HIGH_CONTRAST, settings.highContrast) { v -> change { it.copy(highContrast = v) } }
                Hint(HIGH_CONTRAST_SHORT)
            }
        }
    }
}

/** The twelve tones, each with its name (the colour is never the only sign) and a swatch TalkBack does not read. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tones(selected: Int, onSelect: (Int) -> Unit) {
    val dark = isDarkTheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until CUSTOM_HUES) {
            FilterChip(
                selected = selected == i,
                onClick = { onSelect(i) },
                label = { Text(hueName(i)) },
                leadingIcon = { Box(Modifier.size(14.dp).background(hueSwatch(i, dark), CircleShape).clearAndSetSemantics { }) },
            )
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * The preview: a bar, a card with an entry made up for it, a tag and a button, in the look chosen ([custom], while
 * «Personalizado» is being edited, or the one on screen). TalkBack reads it as one preview, not as an entry.
 */
@Composable
private fun Preview(settings: Settings, custom: CustomPalette?) {
    val current = currentLook
    val dark = current.dark
    val look = remember(current, custom) {
        if (custom == null) current
        else lookFor(
            settings.style, PaletteId.CUSTOM, custom, settings.reduceTransparency, settings.highContrast, dark,
            sdk = Build.VERSION.SDK_INT, multiWindow = current.multiWindow,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(PREVIEW_TITLE, style = MaterialTheme.typography.titleSmall)
        // «Transparente»: the preview cannot show the wallpaper, so its layer is drawn over the app's own gradient, opaque
        // underneath; nothing behind the window shows through the preview.
        Box(
            Modifier.fillMaxWidth().height(196.dp).clip(SectionShape)
                .drawWithCache {
                    val underlay = if (look.wallpaperBehind) previewUnderlay(look, size) else null
                    onDrawBehind { underlay?.let { drawRect(it, size = size) } }
                }
                .clearAndSetSemantics { contentDescription = PREVIEW_DESCRIPTION },
        ) {
            ProvideLook(look) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPanel(Modifier.fillMaxWidth().height(48.dp), PanelLevel.BAR) {
                        Text(PREVIEW_BAR, Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
                    }
                    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp), PanelLevel.CARD) {
                        Column(Modifier.padding(12.dp)) {
                            Text(PREVIEW_ENTRY)
                            Text(PREVIEW_LINE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                PREVIEW_TAG,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(if (look.dark) TagPalette.dark(TagColor.BLUE) else TagPalette.light(TagColor.BLUE)),
                            )
                        }
                    }
                    Button(onClick = {}, modifier = Modifier.padding(horizontal = 12.dp)) { Text(PREVIEW_BUTTON) }
                }
            }
        }
    }
}

/** Under the preview of «Transparente»: the gradient of the app, opaque, where the wallpaper would be. */
private fun previewUnderlay(look: Look, area: Size): Brush {
    val bg = look.colors.background
    return Brush.verticalGradient(listOf(Color(bg.top), Color(bg.bottom)), startY = 0f, endY = area.height)
}

/** R-C8: «Aspecto nuevo…», once after updating, closed with «Entendido». */
@Composable
internal fun AppearanceNoticeDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        text = {
            FilterObscuredTouches()
            Text(APPEARANCE_NOTICE)
        },
        confirmButton = { TextButton(onClick = onClose) { Text(APPEARANCE_NOTICE_OK) } },
    )
}
