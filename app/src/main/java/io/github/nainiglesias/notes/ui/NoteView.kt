package io.github.nainiglesias.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.mikepenz.markdown.coil3.Coil3ImageTransformerImpl
import com.mikepenz.markdown.compose.LocalImageWidth
import com.mikepenz.markdown.compose.MarkdownElement
import com.mikepenz.markdown.compose.components.CurrentComponentsBridge
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownTableBasicText
import com.mikepenz.markdown.compose.elements.highlightedCodeBlock
import com.mikepenz.markdown.compose.elements.highlightedCodeFence
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.elements.MarkdownCheckBox
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.ImageWidth
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.utils.resolveImageLink
import io.github.nainiglesias.notes.data.Anchors
import io.github.nainiglesias.notes.data.NoteMarkdown
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import java.io.File

/**
 * A note, rendered: headings, lists, tasks, tables, code with colours, pictures and links. The
 * blocks go in a lazy list, so [anchor] (from a "[](#heading)" link) scrolls to its heading.
 * Pictures fill the width; tapping one opens it full screen, to zoom.
 */
@Composable
fun NoteView(text: String, noteDir: File, anchor: String?, onAnchorShown: (found: Boolean) -> Unit) {
    val content = remember(text, noteDir) { NoteMarkdown.prepare(text, noteDir) }
    val listState = rememberLazyListState()
    var picture by remember { mutableStateOf<String?>(null) }
    val components = remember {
        markdownComponents(
            codeFence = highlightedCodeFence,
            codeBlock = highlightedCodeBlock,
            checkbox = { MarkdownCheckBox(it.content, it.node, it.typography.text) },
            table = { NoteTable(it.content, it.node, it.typography.table) },
            paragraph = { model ->
                val link = pictureOnly(model.node, model.content)
                if (link != null) Picture(link) { picture = link } else CurrentComponentsBridge.paragraph(model)
            },
        )
    }
    val type = MaterialTheme.typography
    CompositionLocalProvider(LocalImageWidth provides ImageWidth.MAX_WIDTH) {
        Markdown(
            content = content,
            imageTransformer = Coil3ImageTransformerImpl,
            components = components,
            typography = markdownTypography(
                h1 = type.headlineMedium,
                h2 = type.headlineSmall,
                h3 = type.titleLarge,
                h4 = type.titleMedium,
                h5 = type.titleSmall,
                h6 = type.titleSmall,
                table = type.bodyMedium,
            ),
            dimens = markdownDimens(tableCellPadding = 8.dp),
            modifier = Modifier.fillMaxSize(),
            success = { state, comps, modifier ->
                val nodes = state.node.children
                val anchors = remember(state) {
                    nodes.map { Anchors.of(state.content.substring(it.startOffset, it.endOffset)) }
                }
                LaunchedEffect(anchor, anchors) {
                    if (anchor == null) return@LaunchedEffect
                    val slug = Anchors.target(anchor)
                    val index = anchors.indexOfFirst { slug in it }
                    if (index >= 0) listState.animateScrollToItem(index)
                    onAnchorShown(index >= 0)
                }
                LazyColumn(modifier, state = listState, contentPadding = PaddingValues(16.dp)) {
                    items(nodes, key = { it.startOffset }, contentType = { it.type }) { node ->
                        MarkdownElement(node, comps, state.content)
                    }
                }
            },
        )
    }
    picture?.let { PictureViewer(it) { picture = null } }
}

/** The picture's link when a paragraph is only a picture (NoteMarkdown puts them on their own). */
private fun pictureOnly(paragraph: ASTNode, content: String): String? {
    val parts = paragraph.children.filter { it.type != MarkdownTokenTypes.EOL && it.type != MarkdownTokenTypes.WHITE_SPACE }
    val image = parts.singleOrNull()?.takeIf { it.type == MarkdownElementTypes.IMAGE } ?: return null
    return image.resolveImageLink(content, null)
}

/** A picture as wide as the text; a tap opens it full screen. */
@Composable
private fun Picture(link: String, onOpen: () -> Unit) {
    AsyncImage(
        model = link,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onOpen),
    )
}

/**
 * A Markdown table with lines between the cells, text that wraps instead of being cut, each column
 * as wide as its longest cell (within limits), and sideways scrolling when it doesn't fit.
 */
@Composable
private fun NoteTable(content: String, node: ASTNode, style: TextStyle) {
    val rows = remember(node) { node.children.filter { it.type == GFMElementTypes.HEADER || it.type == GFMElementTypes.ROW } }
    val cells = remember(node) { rows.map { r -> r.children.filter { it.type == GFMTokenTypes.CELL } } }
    val columns = cells.maxOfOrNull { it.size } ?: 0
    if (columns == 0) return
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val bold = style.copy(fontWeight = FontWeight.Bold)
    val widths = remember(node, style) {
        (0 until columns).map { c ->
            val px = cells.withIndex().maxOf { (r, row) ->
                val cell = row.getOrNull(c) ?: return@maxOf 0
                val text = content.substring(cell.startOffset, cell.endOffset).trim()
                measurer.measure(text, if (rows[r].type == GFMElementTypes.HEADER) bold else style).size.width
            }
            // the text, the cell's padding (12 + 12) and a little room
            with(density) { (px.toDp() + 32.dp).coerceIn(56.dp, 260.dp) }
        }
    }
    val line = MaterialTheme.colorScheme.outlineVariant
    val shape = RoundedCornerShape(6.dp)
    Box(Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState())) {
        Column(Modifier.clip(shape).border(1.dp, line, shape)) {
            rows.forEachIndexed { r, row ->
                val header = row.type == GFMElementTypes.HEADER
                Row(
                    Modifier.height(IntrinsicSize.Min)
                        .background(if (header) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent),
                ) {
                    for (c in 0 until columns) {
                        Box(Modifier.width(widths[c]).fillMaxHeight().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            cells[r].getOrNull(c)?.let { cell ->
                                MarkdownTableBasicText(
                                    content = content,
                                    cell = cell,
                                    style = if (header) bold else style,
                                    maxLines = Int.MAX_VALUE,
                                    overflow = TextOverflow.Clip,
                                )
                            }
                        }
                        if (c < columns - 1) VerticalDivider(color = line)
                    }
                }
                if (r < rows.lastIndex) HorizontalDivider(color = line)
            }
        }
    }
}

/** A picture full screen: pinch to zoom, drag to move, tap to close. */
@Composable
private fun PictureViewer(link: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val transform = rememberTransformableState { zoom, pan, _ ->
            scale = (scale * zoom).coerceIn(1f, 8f)
            offset = if (scale == 1f) Offset.Zero else offset + pan
        }
        Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose)) {
            AsyncImage(
                model = link,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().transformable(transform).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            )
        }
    }
}
