package dev.rankedgym

import android.view.WindowManager
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.DialogWindowProvider
import java.time.*

val Ink:Color @Composable get()=LocalPalette26.current.background.color26()
val CardBg:Color @Composable get()=LocalPalette26.current.card.color26()
val Line:Color @Composable get()=LocalPalette26.current.edge.color26()
val Muted:Color @Composable get()=LocalPalette26.current.secondary.color26()
val AccentFill=Color(0xff181232)
val OnBrand26=Color(0xfffafaff)
val Accent:Color @Composable get()=LocalPalette26.current.accentText.color26()
val White:Color @Composable get()=LocalPalette26.current.text.color26()
val GlassEdge:Color @Composable get()=LocalPalette26.current.edge.color26()
private val FocusEdge:Color @Composable get()=LocalPalette26.current.focus.color26()

// Only the underlying colour layer is blurred. Labels and action fills stay sharp.
@Composable
fun GlassBackdrop(modifier: Modifier, sheet: Boolean = false) {
    if (!LocalGlassEffects.current) return
    val glow=Accent
    Canvas(modifier.blur(if (sheet) 46.dp else 64.dp)) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h)
        drawCircle(
            glow.copy(if (sheet) .044f else .055f),
            r * .46f,
            Offset(w * .9f, h * .09f),
        )
        drawCircle(
            glow.copy(if (sheet) .04f else .05f),
            r * .39f,
            Offset(w * .03f, h * .52f),
        )
        drawCircle(glow.copy(.045f), r * .48f, Offset(w * .73f, h * 1.02f))
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Manrope =
    FontFamily(
        Font(
            R.font.manrope,
            FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(710)),
        )
    )
val Inter = FontFamily(Font(R.font.inter))
val LocalEnglish = compositionLocalOf { false }
val LocalGlassEffects = compositionLocalOf { true }

@Composable fun tr(ru: String, en: String) = if (LocalEnglish.current) en else ru

@Composable fun Muscle.label() = tr(ru, en)

@Composable fun Movement.label() = tr(name, en)

enum class Mark(val path: String) {
    HOME(
        "M3 10 Q3 8 5 7 L10 3 Q12 1.5 14 3 L19 7 Q21 8 21 10 L21 17 Q21 21 17 21 L7 21 Q3 21 3 17Z M9 16 Q12 18 15 16"
    ),
    WEIGHT(
        "M2 10 V14 M5 6 Q3.5 6 3.5 8 V16 Q3.5 18 5 18 H6 Q7.5 18 7.5 16 V8 Q7.5 6 6 6Z M7.5 11 H16.5 M7.5 13 H16.5 M19 6 Q20.5 6 20.5 8 V16 Q20.5 18 19 18 H18 Q16.5 18 16.5 16 V8 Q16.5 6 18 6Z M22 10 V14"
    ),
    FOOD(
        "M12 7 C4 2 0 11 6 19 Q8 22 12 20 Q16 22 18 19 C24 11 20 2 12 7Z M12 7 Q12 2 16 2 M11 5 Q8 1 6 3 Q7 6 11 5"
    ),
    CHART(
        "M3 8 Q3 3 8 3 H16 Q21 3 21 8 V16 Q21 21 16 21 H8 Q3 21 3 16Z M8 16 V13 M12 16 V8 M16 16 V11"
    ),
    USER("M8 7 A4 4 0 1 1 16 7 A4 4 0 1 1 8 7 M4 19 C4 12 20 12 20 19 Q20 21 17 21 H7 Q4 21 4 19Z"),
    RECOVER("M12 21 L4 13 C-2 6 6 -1 12 6 C18 -1 26 6 20 13 Z"),
    LOAD("M2 12 H7 L10 4 L14 20 L17 12 H22"),
    BODY(
        "M10 4 A2 2 0 1 1 14 4 A2 2 0 1 1 10 4 M3 8 L12 10 L21 8 M12 10 L12 14 M8 21 L12 14 L16 21"
    ),
    TARGET("M3 12 A9 9 0 1 1 21 12 A9 9 0 1 1 3 12 M8 12 A4 4 0 1 1 16 12 A4 4 0 1 1 8 12"),
    TURN("M2 12 C2 5 22 5 22 12 C22 16 15 18 6 16 M9 13 L5 16 L8 20"),
    RESET("M8 4 H4 V8 M16 4 H20 V8 M20 16 V20 H16 M8 20 H4 V16"),
    ARROW("M5 12 H19 M13 6 L19 12 L13 18"),
    PLUS("M5 12 H19 M12 5 V19"),
    CLOSE("M6 6 L18 18 M6 18 L18 6"),
    WATER("M12 2 C10 6 5 10 5 15 A7 7 0 0 0 19 15 C19 10 14 6 12 2Z"),
}

@Composable
fun Glyph(mark: Mark, tint: Color = White, size: Int = 23) {
    val p = remember(mark) { PathParser().parsePathString(mark.path).toPath() }
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.width / 24, this.size.height / 24, Offset.Zero) {
            drawPath(p, tint, style = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun Orb(mark: Mark, label: String, selected: Boolean = false, action: () -> Unit) {
    val color by animateColorAsState(if (selected) OnBrand26 else White, animationSpec=androidx.compose.animation.core.tween(180))
    Box(
        Modifier.size(48.dp)
            .semantics { contentDescription = label; this.selected=selected; role=Role.Button }
            .clip(CircleShape)
            .clickable(onClick = action)
            .background(if (selected) AccentFill else Color.Transparent)
            .border(if(selected) 3.dp else 1.dp, if (selected) FocusEdge else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(mark, color)
    }
}

@Composable
fun Txt(
    text: String,
    size: Int = 15,
    color: Color = White,
    bold: Boolean = false,
    mod: Modifier = Modifier,
    lines: Int = 10,
) {
    Text(
        text,
        mod,
        color,
        fontSize = size.sp,
        fontFamily = if(LocalAppearance26.current.systemFont) FontFamily.Default else if (bold) Manrope else Inter,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        lineHeight = (size * 1.34).sp,
    )
}

@Composable
fun Pill(text: String, chosen: Boolean = false, action: () -> Unit) {
    Box(
        Modifier.heightIn(min=48.dp).clip(CircleShape)
            .semantics { selected=chosen; role=Role.Button }
            .background(if (chosen) AccentFill else CardBg)
            .border(if(chosen) 2.dp else 1.dp, if (chosen) FocusEdge else GlassEdge, CircleShape)
            .clickable(onClick = action)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            if(chosen) {
                Txt("✓",13,OnBrand26,true,Modifier.clearAndSetSemantics {})
                Spacer(Modifier.width(4.dp))
            }
            Txt(text,13,if(chosen) OnBrand26 else White,true)
        }
    }
}

@Composable
fun WrapActions(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun Primary(text: String, enabled: Boolean = true, action: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val feedback=LocalAccess26.current.haptics
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 51.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) AccentFill else Line)
            .border(1.dp, if (enabled) FocusEdge else GlassEdge, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled,role=Role.Button) {
                if(feedback)haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                action()
            }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt(text, 16, if (enabled) OnBrand26 else CardBg, true, Modifier.weight(1f))
        Glyph(Mark.ARROW, if (enabled) OnBrand26 else CardBg, 21)
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if(LocalGlassEffects.current) CardBg.copy(.96f) else CardBg)
            .border(1.dp, GlassEdge, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
        content = content,
    )
}

@Composable
fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Txt(title, 28, bold = true, mod=Modifier.semantics { heading() })
        content()
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun PairLine(name: String, value: String, highlight: Boolean = false) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Txt(name, 14, Muted, mod = Modifier.weight(1f))
        Txt(value, 15, if (highlight) Accent else White, true)
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    mod: Modifier = Modifier.fillMaxWidth(),
    number: Boolean = false,
    multiline: Boolean = false,
    onChange: (String) -> Unit,
) {
    val focus=LocalFocusManager.current
    OutlinedTextField(
        value,
        { s ->
            if (!number || isDecimalDraft26(s))
                onChange(s.take(if (multiline) 50000 else 80))
        },
        mod,
        singleLine = !multiline,
        minLines = if (multiline) 4 else 1,
        maxLines = if (multiline) 9 else 1,
        label = { Text(label, maxLines = 3) },
        shape = RoundedCornerShape(14.dp),
        keyboardOptions =
            KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
                  imeAction=if(multiline)ImeAction.Default else ImeAction.Next),
          keyboardActions=KeyboardActions(onNext={if(!focus.moveFocus(FocusDirection.Next))focus.clearFocus()}),
    )
}

fun String.num() = replace(',', '.').toDoubleOrNull()

@Composable
fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val glass = LocalGlassEffects.current
        DisposableEffect(window, glass) {
            if (window != null && glass) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = 38 }
            }
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND) }
        }
        val shape = RoundedCornerShape(24.dp)
        Box(
            Modifier.fillMaxWidth().safeDrawingPadding().imePadding()
                .padding(14.dp)
                .clip(shape)
                .background(if (glass) CardBg.copy(.94f) else CardBg)
                .border(1.dp, GlassEdge, shape)
        ) {
            GlassBackdrop(Modifier.matchParentSize(), true)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(title, 21, bold = true, mod = Modifier.weight(1f).semantics { heading() })
                    Orb(Mark.CLOSE, tr("Закрыть", "Close"), action = close)
                }
                content()
            }
        }
    }
}
