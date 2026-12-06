package com.grapsee.grapmail.ui.components

import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import com.grapsee.grapmail.R
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grapsee.grapmail.ui.theme.LocalPalette

/**
 * Labels sharing a row with values or actions need room at larger sizes
 * and in narrow windows, including when display zoom reduces the width.
 */
@Composable
@ReadOnlyComposable
fun gmPrefersStackedRows(): Boolean = gmIsNarrowWindow()

/**
 * Compact UI labels fit their available width before resorting to ellipsis.
 * Never apply this to message bodies, instructions, or validation errors.
 */
@Composable
fun GMCompactLabel(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    textAlign: TextAlign = TextAlign.Start,
) {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontSize = size.sp, fontWeight = weight)
    BoxWithConstraints(modifier) {
        val available = constraints.maxWidth
        val fitted = remember(measurer, text, style, available) {
            if (available == Constraints.Infinity) size else {
                listOf(1f, 0.95f, 0.90f, 0.85f).firstOrNull { factor ->
                    !measurer.measure(
                        text = AnnotatedString(text),
                        style = style.copy(fontSize = (size * factor).sp),
                        softWrap = false,
                        maxLines = 1,
                        constraints = Constraints(maxWidth = available),
                    ).hasVisualOverflow
                }?.let { size * it } ?: size * 0.85f
            }
        }
        Text(text, color = color, style = style.copy(fontSize = fitted.sp),
            textAlign = textAlign, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis)
    }
}

/** Shared primary action with a theme-matched fill and a compact label. */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, animationSpec = tween(120), label = "press")
    androidx.compose.material3.Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .scale(scale),
        shape = RoundedCornerShape(16.dp),
        interactionSource = interaction,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = palette.primarySolid,
            contentColor = palette.onPrimary,
            disabledContainerColor = if (busy && enabled) palette.primarySolid else palette.softFill,
            disabledContentColor = if (busy && enabled) palette.onPrimary else palette.textSecondary,
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (busy) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = if (enabled) palette.onPrimary else palette.textSecondary,
                strokeWidth = 2.dp,
            )
        } else {
            GMCompactLabel(text, 16f, androidx.compose.material3.LocalContentColor.current,
                modifier = Modifier.weight(1f, fill = false),
                weight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            trailing?.invoke()
        }
    }
}

/** Secondary outline button from the welcome screen. */
@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    /// false for buttons that share a Row with a weighted sibling. The
    /// hardcoded fillMaxWidth measured the button against the WHOLE row
    /// before the weighted text got any of it — the labels screen's
    /// "3 labels" count rendered at zero width, and frame 72's photograph
    /// showed a button floating with no count beside it. Same measurement
    /// collision the recipients screen's Check button had; same cure.
    fill: Boolean = true,
) {
    val palette = LocalPalette.current
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = (if (fill) modifier.fillMaxWidth() else modifier).heightIn(min = 54.dp),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, palette.border),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GMCompactLabel(text, 16f, palette.textPrimary,
                modifier = Modifier.weight(1f, fill = false),
                weight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            trailing?.invoke()
        }
    }
}

/**
 * The design's filled text field: 54dp, radius 14, soft fill, label above,
 * error state with red stroke + note, focus ring in brand blue.
 */
@Composable
fun AppTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    password: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    showLabel: Boolean = true,
    trailing: @Composable (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    imeAction: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    /** What this field holds for password managers (see [GMAutofill]); null
     *  keeps it out of autofill. Changes nothing visible. */
    autofill: GMAutofill? = null,
) {
    val palette = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    var visible by rememberSaveable { mutableStateOf(!password) }
    val stroke by animateColorAsState(
        when {
            error != null -> palette.error
            focused -> palette.primarySolid
            else -> palette.border
        }, tween(150), label = "stroke"
    )
    Column(modifier.fillMaxWidth()) {
        if (showLabel) {
            GMCompactLabel(label, 13f, palette.textSecondary, weight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
        }
        androidx.compose.material3.OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .gmAutofill(autofill) { filled -> onValueChange(filled) }
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = label },
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction),
            keyboardActions = keyboardActions,
            placeholder = hint?.let { { Text(it, color = palette.textTertiary, fontSize = 14.sp,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) } },
            leadingIcon = leading,
            trailingIcon = {
                if (password) {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) GrapGlyph.EyeOff.vector else GrapGlyph.Eye.vector,
                            contentDescription = if (visible) stringResource(R.string.mail_password_hide)
                            else stringResource(R.string.mail_password_show),
                            tint = palette.textTertiary,
                        )
                    }
                } else trailing?.invoke()
            },
            isError = error != null,
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedBorderColor = stroke,
                unfocusedBorderColor = stroke,
                errorBorderColor = palette.error,
                focusedContainerColor = palette.inputFill,
                unfocusedContainerColor = palette.inputFill,
                errorContainerColor = palette.inputFill,
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                cursorColor = palette.cursor,
            ),
        )
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(error, fontSize = 13.sp, color = palette.error)
        }
    }
}

/**
 * The design's numbered-circle stepper: five circles with labels beneath
 * (Name, Details, Address, Password, Terms), completed and current filled in
 * the brand blue, connected by hairlines that fill as steps complete.
 */
@Composable
fun StepProgress(step: Int, total: Int = 5, onBack: (() -> Unit)? = null) {
    val palette = LocalPalette.current
    val labels = listOf(
        stringResource(R.string.mail_step_name),
        stringResource(R.string.mail_step_details),
        stringResource(R.string.mail_step_address),
        stringResource(R.string.mail_step_password),
        stringResource(R.string.mail_step_terms),
    )
    // At large text or in a very narrow window (cover screens, narrow split
    // screen) five labels cannot share one line: the circles stay, and only
    // the current step's name is written, centred beneath them.
    val compactLabels = gmPrefersStackedRows()
    Column(Modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        labels.forEachIndexed { i, label ->
            val n = i + 1
            val done = n < step
            val current = n == step
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (done || current) palette.primarySolid else palette.stepInactive),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$n",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (done || current) palette.onPrimary else palette.textSecondary,
                    )
                }
                if (!compactLabels) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (current) palette.textPrimary else palette.textTertiary,
                    )
                }
            }
            if (n < total) {
                Box(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 5.dp)
                        .offset(y = 14.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(if (n < step) palette.primarySolid else palette.stepInactive)
                )
            }
        }
    }
    if (compactLabels) {
        labels.getOrNull(step - 1)?.let { currentLabel ->
            Spacer(Modifier.height(6.dp))
            Text(
                currentLabel,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }
    }
    }
}

/** Requirement row with animated check state (password checklist). */
@Composable
fun RequirementRow(label: String, met: Boolean) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            if (met) GrapGlyph.CheckCircle.vector else GrapGlyph.Check.vector,
            contentDescription = null,
            tint = if (met) palette.success else palette.textTertiary,
            modifier = Modifier.size(18.dp),
        )
        Text(label, fontSize = 13.sp, color = if (met) palette.success else palette.textSecondary,
            modifier = Modifier.weight(1f, fill = false))
    }
}

/** Soft info banner (address summary, verification hints). */
@Composable
fun InfoBanner(text: String, modifier: Modifier = Modifier, icon: (@Composable () -> Unit)? = null) {
    val palette = LocalPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.softFill)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        icon?.invoke()
        Text(text, fontSize = 13.sp, color = palette.textSecondary, lineHeight = 18.sp,
            modifier = Modifier.weight(1f, fill = false))
    }
}

/** Terms checkbox with a spring — the whole row toggles (tapping the label
 *  works too, the accessible pattern). */
@Composable
fun TermsCheckbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
    ) {
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = androidx.compose.material3.CheckboxDefaults.colors(
                checkedColor = palette.primarySolid,
                uncheckedColor = palette.textTertiary,
                checkmarkColor = palette.onPrimary,
            ),
        )
        Box(Modifier.weight(1f, fill = false)) { label() }
    }
}

/** Detects that the terms box was scrolled to the end (the design's gate). */
@Composable
fun rememberScrolledToEnd(state: ScrollState, enabled: Boolean = true): Boolean {
    var scrolled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.value, state.maxValue, enabled) {
        if (!enabled || scrolled) return@LaunchedEffect
        if (state.maxValue > 0 && state.value >= state.maxValue - 24) scrolled = true
        if (state.maxValue == 0) scrolled = true
    }
    return scrolled
}
