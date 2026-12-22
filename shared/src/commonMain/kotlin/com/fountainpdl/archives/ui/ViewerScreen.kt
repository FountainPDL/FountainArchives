package com.fountainpdl.archives.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material3.OutlinedTextField
import com.fountainpdl.archives.core.viewer.TextSearch
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fountainpdl.archives.app.ViewerState
import com.fountainpdl.archives.core.model.formatByteSize
import com.fountainpdl.archives.core.viewer.HexFormat
import com.fountainpdl.archives.core.viewer.Highlighter
import com.fountainpdl.archives.core.viewer.Language
import com.fountainpdl.archives.core.viewer.Languages
import com.fountainpdl.archives.core.viewer.Span
import com.fountainpdl.archives.core.viewer.Token
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Above this many characters, text is drawn line by line instead of as one editable field. */
private const val SINGLE_FIELD_LIMIT = 200_000

@Composable
internal fun ViewerScreen(state: ViewerState, host: ItemHost) {
    val controller = host.controller
    val dark = state is ViewerState.Images || state is ViewerState.Embedded
    Surface(
        modifier = Modifier.fillMaxSize().testTag("viewer"),
        color = if (dark) Color.Black else MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            ViewerBar(state, host, dark)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state) {
                    is ViewerState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    is ViewerState.Failed -> Failure(state.message, state, host)
                    is ViewerState.Text -> TextBody(state, host)
                    is ViewerState.Hex -> HexBody(state)
                    is ViewerState.Images -> ImageBody(state, host)
                    is ViewerState.Embedded -> host.actions.embedded?.Content(state.item, Modifier.fillMaxSize())
                        ?: Failure("This file cannot be shown inside the app on this device.", state, host)
                }
            }
        }
    }
    if (state is ViewerState.Text && state.askDiscard) {
        AlertDialog(
            onDismissRequest = controller::dismissDiscardPrompt,
            title = { Text("Save changes?") },
            text = { Text("${state.item.name} has changes that are not saved.") },
            confirmButton = {
                TextButton(modifier = Modifier.testTag("viewer-save-close"), onClick = { controller.viewerSave(thenClose = true) }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = controller::dismissDiscardPrompt) { Text("Cancel") }
                    TextButton(modifier = Modifier.testTag("viewer-discard"), onClick = controller::closeViewer) { Text("Discard") }
                }
            },
        )
    }
}

@Composable
private fun ViewerBar(state: ViewerState, host: ItemHost, dark: Boolean) {
    val controller = host.controller
    val tint = if (dark) Color.White else MaterialTheme.colorScheme.onSurface
    var menu by remember { mutableStateOf(false) }
    var languageMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = controller::requestCloseViewer, modifier = Modifier.testTag("viewer-back")) {
            Icon(FountainIcons.Back, contentDescription = "Close", tint = tint)
        }
        Column(Modifier.weight(1f)) {
            Text(state.item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, color = tint)
            when (state) {
                is ViewerState.Images -> Text("${state.index + 1} of ${state.items.size}", style = MaterialTheme.typography.bodySmall, color = tint)
                is ViewerState.Text -> if (state.dirty) Text("Not saved", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                else -> {}
            }
        }
        if (state is ViewerState.Text) {
            Box {
                TextButton(onClick = { languageMenu = true }, modifier = Modifier.testTag("viewer-language")) { Text(state.language.name) }
                DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                    Languages.all.forEach { language ->
                        DropdownMenuItem(text = { Text(language.name) }, onClick = {
                            languageMenu = false
                            controller.viewerLanguage(language)
                        })
                    }
                }
            }
            if (state.canEdit) {
                TextButton(
                    enabled = state.dirty && !state.saving,
                    onClick = { controller.viewerSave() },
                    modifier = Modifier.testTag("viewer-save"),
                ) { Text(if (state.saving) "Saving…" else "Save") }
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.testTag("viewer-more")) {
                Icon(FountainIcons.More, contentDescription = "More actions", tint = tint)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (state is ViewerState.Text) {
                    DropdownMenuItem(text = { Text("View as hex") }, onClick = {
                        menu = false
                        controller.viewerAsHex()
                    })
                }
                if (controller.canChecksum() && state !is ViewerState.Loading) {
                    DropdownMenuItem(text = { Text("Checksums…") }, onClick = {
                        menu = false
                        controller.showChecksums(state.item)
                    })
                }
                DropdownMenuItem(text = { Text("Open with another app") }, onClick = {
                    menu = false
                    host.actions.openFile(state.item)?.let(controller::showNotice)
                })
            }
        }
    }
}

@Composable
private fun Failure(message: String, state: ViewerState, host: ItemHost) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, textAlign = TextAlign.Center)
        OutlinedButton(
            onClick = { host.actions.openFile(state.item)?.let(host.controller::showNotice) },
            modifier = Modifier.padding(top = 16.dp),
        ) { Text("Open with another app") }
    }
}

// Text and code

private fun tokenStyle(token: Token, scheme: ColorScheme): SpanStyle? = when (token) {
    Token.PLAIN -> null
    Token.KEYWORD -> SpanStyle(color = scheme.primary, fontWeight = FontWeight.Medium)
    Token.STRING -> SpanStyle(color = scheme.tertiary)
    Token.COMMENT -> SpanStyle(color = scheme.onSurfaceVariant.copy(alpha = 0.8f), fontStyle = FontStyle.Italic)
    Token.NUMBER -> SpanStyle(color = scheme.secondary)
    Token.TAG -> SpanStyle(color = scheme.primary)
    Token.ATTRIBUTE -> SpanStyle(color = scheme.secondary)
    Token.HEADING -> SpanStyle(color = scheme.primary, fontWeight = FontWeight.Bold)
    Token.EMPHASIS -> SpanStyle(fontWeight = FontWeight.Bold)
    Token.KEY -> SpanStyle(color = scheme.tertiary, fontWeight = FontWeight.Medium)
}

private class HighlightTransformation(private val spans: List<Span>, private val scheme: ColorScheme) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val length = text.text.length
        val styled = buildAnnotatedString {
            append(text.text)
            for (span in spans) {
                val style = tokenStyle(span.token, scheme) ?: continue
                val start = span.start.coerceIn(0, length)
                val end = span.end.coerceIn(start, length)
                if (end > start) addStyle(style, start, end)
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

private val monospace = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)

@Composable
private fun TextBody(state: ViewerState.Text, host: ItemHost) {
    Column(Modifier.fillMaxSize()) {
        state.readOnlyReason?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        if (state.document != null && state.canEdit) {
            Text(
                "Each line is a paragraph. Pictures, tables and styles are kept; formatting inside a paragraph you change may be simplified.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        state.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (state.text.length <= SINGLE_FIELD_LIMIT) {
                SingleFieldText(state, host)
            } else {
                LineListText(state)
            }
        }
    }
}

@Composable
private fun SingleFieldText(state: ViewerState.Text, host: ItemHost) {
    val scheme = MaterialTheme.colorScheme
    val spans = remember(state.text, state.language) { Highlighter.spans(state.text, state.language) }
    val transformation = remember(spans, scheme) { HighlightTransformation(spans, scheme) }
    var field by remember(state.item.ref) { mutableStateOf(TextFieldValue(state.text)) }
    var finding by remember(state.item.ref) { mutableStateOf(false) }
    var query by remember(state.item.ref) { mutableStateOf("") }
    var replacement by remember(state.item.ref) { mutableStateOf("") }
    var matchCase by remember(state.item.ref) { mutableStateOf(false) }
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val matches = remember(state.text, query, matchCase) { TextSearch.findAll(state.text, query, matchCase).size }

    fun select(at: Int) {
        field = field.copy(selection = androidx.compose.ui.text.TextRange(at, at + query.length))
        val result = layout ?: return
        val line = result.getLineForOffset(at.coerceIn(0, state.text.length))
        scope.launch { scroll.animateScrollTo(result.getLineTop(line).toInt()) }
    }

    fun step(forward: Boolean) {
        val from = if (forward) field.selection.max else field.selection.min
        TextSearch.next(state.text, query, matchCase, from, forward)?.let(::select)
    }

    Column(Modifier.fillMaxSize()) {
        if (finding) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Find") },
                        modifier = Modifier.weight(1f).testTag("find-field"),
                    )
                    Text(if (query.isEmpty()) "" else "$matches", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
                    TextButton(onClick = { step(false) }, modifier = Modifier.testTag("find-previous")) { Text("Prev") }
                    TextButton(onClick = { step(true) }, modifier = Modifier.testTag("find-next")) { Text("Next") }
                }
                if (state.canEdit) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = replacement,
                            onValueChange = { replacement = it },
                            singleLine = true,
                            placeholder = { Text("Replace with") },
                            modifier = Modifier.weight(1f).testTag("replace-field"),
                        )
                        TextButton(onClick = {
                            val sel = field.selection
                            val selected = field.text.substring(sel.min, sel.max)
                            if (query.isNotEmpty() && selected.equals(query, ignoreCase = !matchCase)) {
                                val changed = TextSearch.replaceAt(field.text, sel.min, sel.max - sel.min, replacement)
                                field = TextFieldValue(changed, androidx.compose.ui.text.TextRange(sel.min + replacement.length))
                                host.controller.viewerEdit(changed)
                            }
                            step(true)
                        }) { Text("Replace") }
                        TextButton(onClick = {
                            val (changed, count) = TextSearch.replaceAll(field.text, query, replacement, matchCase)
                            if (count > 0) {
                                field = TextFieldValue(changed)
                                host.controller.viewerEdit(changed)
                            }
                        }, modifier = Modifier.testTag("replace-all")) { Text("All") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = matchCase, onCheckedChange = { matchCase = it })
                    Text("Match case", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        BasicTextField(
            value = field,
            onValueChange = { changed ->
                field = changed
                if (changed.text != state.text) host.controller.viewerEdit(changed.text)
            },
            readOnly = !state.canEdit,
            textStyle = monospace.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            visualTransformation = transformation,
            onTextLayout = { layout = it },
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(12.dp).testTag("editor"),
        )
        HorizontalDivider()
        val caret = field.selection.start.coerceIn(0, field.text.length)
        val position = remember(caret, field.text) {
            var line = 1
            var column = 1
            for (i in 0 until caret) if (field.text[i] == '\n') { line++; column = 1 } else column++
            line to column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Ln ${position.first}, Col ${position.second}  ·  ${state.lineEnding.label}  ·  UTF-8  ·  ${state.language.name}",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 4.dp),
            )
            TextButton(onClick = { finding = !finding }, modifier = Modifier.testTag("find-toggle")) { Text(if (finding) "Hide find" else "Find") }
        }
    }
}

/** Line start offsets; line i covers [starts[i], starts[i + 1]). */
private fun lineStarts(text: String): IntArray {
    var count = 1
    for (c in text) if (c == '\n') count++
    val starts = IntArray(count)
    var line = 1
    for (i in text.indices) if (text[i] == '\n') starts[line++] = i + 1
    return starts
}

private fun lineOf(starts: IntArray, position: Int): Int {
    var low = 0
    var high = starts.size - 1
    while (low < high) {
        val mid = (low + high + 1) ushr 1
        if (starts[mid] <= position) low = mid else high = mid - 1
    }
    return low
}

/** Sorts each coloured stretch into the lines it touches, so any line can be drawn on its own. */
private fun spansByLine(starts: IntArray, spans: List<Span>): Array<MutableList<Span>?> {
    val lines = arrayOfNulls<MutableList<Span>>(starts.size)
    for (span in spans) {
        val first = lineOf(starts, span.start)
        val last = lineOf(starts, maxOf(span.start, span.end - 1))
        for (line in first..last) (lines[line] ?: mutableListOf<Span>().also { lines[line] = it }).add(span)
    }
    return lines
}

@Composable
private fun LineListText(state: ViewerState.Text) {
    val scheme = MaterialTheme.colorScheme
    val starts = remember(state.text) { lineStarts(state.text) }
    val lines by produceState<Array<MutableList<Span>?>?>(null, state.text, state.language) {
        value = withContext(Dispatchers.Default) { spansByLine(starts, Highlighter.spans(state.text, state.language)) }
    }
    Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
        LazyColumn(Modifier.testTag("viewer-lines")) {
            items(count = starts.size) { index ->
                val from = starts[index]
                val to = if (index + 1 < starts.size) starts[index + 1] - 1 else state.text.length
                val line = state.text.substring(from, maxOf(from, to))
                val styled = buildAnnotatedString {
                    append(line)
                    lines?.get(index)?.forEach { span ->
                        val style = tokenStyle(span.token, scheme) ?: return@forEach
                        val s = (span.start - from).coerceIn(0, line.length)
                        val e = (span.end - from).coerceIn(s, line.length)
                        if (e > s) addStyle(style, s, e)
                    }
                }
                Row(Modifier.padding(horizontal = 8.dp)) {
                    Text(
                        "${index + 1}",
                        style = monospace.copy(color = scheme.onSurfaceVariant.copy(alpha = 0.6f), textAlign = TextAlign.End),
                        modifier = Modifier.width(52.dp).padding(end = 8.dp),
                    )
                    Text(styled, style = monospace.copy(color = scheme.onSurface), softWrap = false)
                }
            }
        }
    }
}

// Hex

@Composable
private fun HexBody(state: ViewerState.Hex) {
    val scheme = MaterialTheme.colorScheme
    val style = monospace.copy(fontSize = 12.sp, lineHeight = 17.sp, color = scheme.onSurface)
    Column(Modifier.fillMaxSize()) {
        val note = buildString {
            state.why?.let { append(it).append(' ') }
            append("Showing ${formatByteSize(state.bytes.size.toLong())}")
            if (state.truncated) append(" from the start of the file")
            append('.')
        }
        Text(
            note,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().background(scheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth().horizontalScroll(rememberScrollState())) {
            LazyColumn(Modifier.testTag("viewer-hex")) {
                items(count = HexFormat.rowCount(state.bytes.size)) { row ->
                    Row(Modifier.padding(horizontal = 12.dp)) {
                        Text(HexFormat.offset(row), style = style.copy(color = scheme.primary))
                        Text("  " + HexFormat.hex(state.bytes, row) + "  ", style = style)
                        Text(HexFormat.ascii(state.bytes, row), style = style.copy(color = scheme.onSurfaceVariant))
                    }
                }
            }
        }
    }
}

// Pictures

@Composable
private fun ImageBody(state: ViewerState.Images, host: ItemHost) {
    val pager = rememberPagerState(initialPage = state.index, pageCount = { state.items.size })
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) {
        zoomed = false
        host.controller.viewerImage(pager.currentPage)
    }
    HorizontalPager(
        state = pager,
        userScrollEnabled = !zoomed,
        key = { state.items[it].ref.key },
        modifier = Modifier.fillMaxSize().testTag("viewer-images"),
    ) { page ->
        ZoomableImage(state.items[page], host, active = page == pager.currentPage, onZoomed = { zoomed = it })
    }
}

private const val MAX_ZOOM = 8f

@Composable
private fun ZoomableImage(item: com.fountainpdl.archives.core.storage.FileItem, host: ItemHost, active: Boolean, onZoomed: (Boolean) -> Unit) {
    val picture by produceState<Result<ImageBitmap?>?>(null, item.ref) {
        value = runCatching { host.actions.thumbnails?.load(item, 2048) }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        val next = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        val maxX = size.width * (next - 1f) / 2f
        val maxY = size.height * (next - 1f) / 2f
        offset = if (next <= 1f) Offset.Zero else Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
        scale = next
        if (active) onZoomed(next > 1f)
    }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .transformable(state = transform, canPan = { scale > 1f })
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 3f
                    }
                    if (active) onZoomed(scale > 1f)
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        val loaded = picture
        val bitmap = loaded?.getOrNull()
        when {
            loaded == null -> CircularProgressIndicator(color = Color.White)
            bitmap == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("This picture could not be shown.", color = Color.White)
                OutlinedButton(onClick = { host.actions.openFile(item)?.let(host.controller::showNotice) }, modifier = Modifier.padding(top = 12.dp)) {
                    Text("Open with another app")
                }
            }
            else -> Image(
                bitmap = bitmap,
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize().graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
            )
        }
    }
}
