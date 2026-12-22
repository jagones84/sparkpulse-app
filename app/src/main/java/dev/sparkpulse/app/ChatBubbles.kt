package dev.sparkpulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One chat bubble: header (who + time), reasoning kept apart and collapsed,
 * the answer rendered as markdown (see [Markdown]), and per-message actions
 * (copy always; edit-and-resend on your own lines).
 */
@Composable
fun MessageBubble(
    line: ChatLine,
    reasoningExpanded: Boolean,
    onToggleReasoning: () -> Unit,
    onEdit: (() -> Unit)?,
    copied: Boolean,
    onCopied: () -> Unit
) {
    val isUser = line.role == "user"
    val clipboard = LocalClipboardManager.current
    Box(
        Modifier.fillMaxWidth()
            .background(if (isUser) ForgePanelRaised else ForgePanel, ForgeCardShape)
            .border(1.dp, ForgeLine, ForgeCardShape)
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (isUser) "TU" else "MODELLO",
                    color = if (isUser) ForgeYou else ForgeMint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                if (line.ts > 0) {
                    Text(formatTime(line.ts), color = ForgeTextMuted, fontSize = 10.sp)
                }
            }
            if (!isUser && line.reasoning.isNotBlank()) {
                if (line.text.isEmpty()) {
                    Text(line.reasoning, color = ForgeTextMuted, fontSize = 13.sp)
                } else {
                    Text(
                        if (reasoningExpanded) "🧠 Pensiero ▾" else "🧠 Pensiero ▸",
                        color = ForgeTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onToggleReasoning() }
                    )
                    if (reasoningExpanded) {
                        Text(line.reasoning, color = ForgeTextMuted, fontSize = 13.sp)
                    }
                }
            }
            if (line.text.isNotEmpty() || isUser) {
                if (isUser) {
                    Text(line.text.ifEmpty { "…" }, color = ForgeTextMain, fontSize = 14.sp)
                } else {
                    MarkdownText(line.text.ifEmpty { "…" })
                }
            }
            // Per-turn cost, on the answer itself: output tokens + seconds.
            if (!isUser && (line.outTokens != null || line.elapsedMs != null)) {
                val parts = listOfNotNull(
                    line.outTokens?.let { "$it token" },
                    line.elapsedMs?.let { "%.1f s".format(it / 1000.0) }
                )
                if (parts.isNotEmpty()) {
                    Text(parts.joinToString(" · "), color = ForgeTextMuted, fontSize = 10.sp)
                }
            }
            if (line.text.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(line.text))
                        onCopied()
                    }) {
                        Text(if (copied) "✓ COPIATO" else "COPIA", color = ForgeTextMuted, fontSize = 11.sp)
                    }
                    if (isUser && onEdit != null) {
                        TextButton(onClick = onEdit) {
                            Text("MODIFICA", color = ForgeTextMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(ts: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

/** Render parsed markdown blocks with the chat's own styles. */
@Composable
fun MarkdownText(text: String) {
    val blocks = Markdown.parse(text)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Paragraph ->
                    Text(block.spans.toAnnotated(), color = ForgeTextMain, fontSize = 14.sp)
                is MdBlock.Heading ->
                    Text(
                        block.spans.toAnnotated(),
                        color = ForgeTextMain,
                        fontSize = (18 - block.level.coerceIn(1, 4)).sp,
                        fontWeight = FontWeight.Bold
                    )
                is MdBlock.CodeBlock ->
                    Box(
                        Modifier.fillMaxWidth()
                            .background(ForgePanelRaised, ForgeCardShape)
                            .border(1.dp, ForgeLine, ForgeCardShape)
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            block.code,
                            color = ForgeMint,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                is MdBlock.Bullets ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        block.items.forEachIndexed { idx, item ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    if (block.ordered) "${idx + 1}." else "•",
                                    color = ForgeAccent,
                                    fontSize = 14.sp
                                )
                                Text(item.toAnnotated(), color = ForgeTextMain, fontSize = 14.sp)
                            }
                        }
                    }
                is MdBlock.Quote ->
                    Text(block.spans.toAnnotated(), color = ForgeTextMuted, fontSize = 14.sp, fontStyle = FontStyle.Italic)
            }
        }
    }
}

private fun List<MdSpan>.toAnnotated(): AnnotatedString = buildAnnotatedString {
    forEach { span ->
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.Bold else null,
            fontStyle = if (span.italic) FontStyle.Italic else null,
            fontFamily = if (span.code) FontFamily.Monospace else null,
            color = if (span.code) ForgeMint else androidx.compose.ui.graphics.Color.Unspecified
        )
        withStyle(style) { append(span.text) }
    }
}
