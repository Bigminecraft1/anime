@file:OptIn(ExperimentalMaterial3Api::class)

package com.animenews.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Pink = Color(0xFFD6336C)
private val Indigo = Color(0xFF3A2FA0)

private fun categoryColor(c: String): Color = when (c) {
    "סדרות" -> Color(0xFF7C6BF0)
    "טריילרים" -> Color(0xFFE8447F)
    "הכרזות" -> Color(0xFFF08A24)
    "סרטים" -> Color(0xFF0FA3A3)
    "מנגה" -> Color(0xFF3B8EEA)
    "משחקים" -> Color(0xFF2EAD66)
    else -> Pink
}

@Composable
fun AnimeNewsTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFFFF6B9A),
            background = Color(0xFF0E1224),
            surface = Color(0xFF181F38),
            onBackground = Color(0xFFE8ECF8),
            onSurface = Color(0xFFE8ECF8),
            onSurfaceVariant = Color(0xFFA3ACCC),
        )
    } else {
        lightColorScheme(
            primary = Pink,
            background = Color(0xFFF1F3F9),
            surface = Color(0xFFFFFFFF),
            onBackground = Color(0xFF151B33),
            onSurface = Color(0xFF151B33),
            onSurfaceVariant = Color(0xFF5B6482),
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun brandColors(): List<Color> =
    if (isSystemInDarkTheme()) {
        listOf(Color(0xFFB8346B), Color(0xFF8A2C9E), Indigo)
    } else {
        listOf(Color(0xFFFF7AA5), Color(0xFFC2358F), Color(0xFF4B3BC4))
    }

/** רקע כותרת עם גרדיאנט שזז לאט, כך שהמסך "חי". */
@Composable
private fun Modifier.animatedHeaderBackground(shape: Shape): Modifier {
    val colors = brandColors()
    val transition = rememberInfiniteTransition(label = "header")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(7000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "phase",
    )
    return this
        .clip(shape)
        .drawBehind {
            val p = phase.value
            drawRect(
                Brush.linearGradient(
                    colors,
                    start = Offset(size.width * (-0.3f + 0.6f * p), 0f),
                    end = Offset(size.width * (0.7f + 0.6f * p), size.height * 1.5f),
                )
            )
        }
}

@Composable
fun NewsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val listState = rememberLazyListState()

    var news by remember { mutableStateOf(NewsRepo.cached(ctx)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("הכל") }
    var showHe by remember { mutableStateOf(NewsRepo.translationOn(ctx)) }
    var status by remember { mutableStateOf("") }
    var lastStatus by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(NewsRepo.enabledCategories(ctx)) }
    var pipelineJob by remember { mutableStateOf<Job?>(null) }
    var entered by remember { mutableStateOf(false) }

    // שלב 1: תמונות. שלב 2: תרגום. רץ בעבודה אחת כדי שהעדכונים לא ידרסו זה את זה.
    fun startPipeline() {
        pipelineJob?.cancel()
        pipelineJob = scope.launch {
            if (news.any { it.imageUrl.isBlank() }) {
                status = "מחפש תמונות…"
                val withImages = NewsRepo.fillImages(news) { list -> news = list }
                news = withImages
                NewsRepo.saveCache(ctx, withImages)
            }
            if (!showHe) {
                status = ""
                return@launch
            }
            status = "מכין תרגום… בפעם הראשונה יורד מודל של כ־30MB"
            if (!HebrewTranslator.prepare(wifiOnly = false)) {
                status = "התרגום לא זמין כרגע. בדוק את החיבור לאינטרנט."
                return@launch
            }
            val result = HebrewTranslator.translateMissing(news) { list, done, total ->
                news = list
                NewsRepo.saveCache(ctx, list)
                status = "מתרגם… $done/$total"
            }
            news = result
            NewsRepo.saveCache(ctx, result)
            status = if (result.any { it.titleHe.isBlank() }) "התרגום נעצר. משוך למטה כדי לנסות שוב." else ""
        }
    }

    fun refresh() {
        if (loading) return
        scope.launch {
            loading = true
            error = null
            try {
                val fetched = NewsRepo.fetchAll()
                if (fetched.isEmpty()) {
                    error = "לא הצלחתי לטעון חדשות. בדוק את החיבור לאינטרנט ונסה שוב."
                } else {
                    pipelineJob?.cancel()
                    val merged = NewsRepo.withCachedTranslations(ctx, fetched)
                    news = merged
                    NewsRepo.saveCache(ctx, merged)
                    NewsRepo.markSeen(ctx, merged)
                    startPipeline()
                }
            } catch (e: Exception) {
                error = "הטעינה נכשלה. משוך למטה כדי לנסות שוב."
            } finally {
                loading = false
            }
        }
    }

    fun toggleCategory(c: String) {
        val next = if (c in enabled) enabled - c else enabled + c
        enabled = next
        NewsRepo.setEnabledCategories(ctx, next)
    }

    LaunchedEffect(Unit) {
        entered = true
        refresh()
    }
    LaunchedEffect(status) { if (status.isNotBlank()) lastStatus = status }

    val shown = if (filter == "הכל") news else news.filter { it.category == filter }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val showTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }
    val fabScale by animateFloatAsState(
        targetValue = if (showTop) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "fab",
    )

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {

            // כותרת עם גרדיאנט שזז, ושמגיעה עד קצה המסך
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .animatedHeaderBackground(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AnimatedVisibility(
                            visible = entered,
                            enter = fadeIn(tween(700)) + slideInVertically(tween(700)) { -it / 2 },
                        ) {
                            Column {
                                Text(
                                    text = "חדשות אנימה",
                                    color = Color.White,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                AnimatedContent(targetState = news.size, label = "count") { n ->
                                    Text(
                                        text = if (n == 0) "מחפש חדשות…" else "$n כתבות מ־4 אתרים",
                                        color = Color.White.copy(alpha = 0.8f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                        TextButton(
                            onClick = { showDialog = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                        ) { Text("התראות", fontWeight = FontWeight.Bold) }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Switch(
                            checked = showHe,
                            onCheckedChange = { on ->
                                showHe = on
                                NewsRepo.setTranslationOn(ctx, on)
                                startPipeline()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Pink,
                                checkedTrackColor = Color.White,
                                checkedBorderColor = Color.Transparent,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = Color.White.copy(alpha = 0.25f),
                                uncheckedBorderColor = Color.White.copy(alpha = 0.6f),
                            ),
                        )
                        Text("תרגום לעברית", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    }

                    AnimatedVisibility(
                        visible = status.isNotBlank(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Box(
                            modifier = Modifier
                                .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(lastStatus, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // קטגוריות: הנבחרת קופצת וגדלה קצת
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(NewsRepo.CATEGORIES) { c ->
                    val count = if (c == "הכל") news.size else news.count { it.category == c }
                    val color = categoryColor(c)
                    val selected = filter == c
                    val chipScale by animateFloatAsState(
                        targetValue = if (selected) 1.08f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "chip",
                    )
                    FilterChip(
                        selected = selected,
                        onClick = { filter = c },
                        modifier = Modifier.graphicsLayer {
                            scaleX = chipScale
                            scaleY = chipScale
                        },
                        shape = RoundedCornerShape(50),
                        label = {
                            Text(
                                text = if (count > 0) "$c  $count" else c,
                                fontWeight = FontWeight.Medium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = color,
                            selectedLabelColor = Color.White,
                        ),
                    )
                }
            }

            AnimatedVisibility(visible = error != null, enter = fadeIn() + expandVertically(), exit = fadeOut()) {
                Text(
                    text = error ?: "",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                PullToRefreshBox(
                    isRefreshing = loading,
                    onRefresh = { refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp + navBottom,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (shown.isEmpty() && loading) {
                            items(3) { SkeletonCard() }
                        }
                        if (shown.isEmpty() && !loading) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        "אין כתבות להצגה",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "משוך למטה כדי לרענן",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        itemsIndexed(shown, key = { _, n -> n.link }) { index, item ->
                            NewsCard(
                                item = item,
                                showHe = showHe,
                                index = index,
                                featured = index == 0 && filter == "הכל",
                                modifier = Modifier.animateItem(),
                            ) { uri.openUri(item.link) }
                        }
                    }
                }

                if (fabScale > 0.01f) {
                    FloatingActionButton(
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 16.dp + navBottom)
                            .graphicsLayer {
                                scaleX = fabScale
                                scaleY = fabScale
                                alpha = fabScale.coerceIn(0f, 1f)
                            },
                        containerColor = MaterialTheme.colorScheme.primary,
                    ) {
                        Text("↑", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = { TextButton(onClick = { showDialog = false }) { Text("סגור") } },
            title = { Text("על מה להתריע?") },
            text = {
                Column {
                    NewsRepo.NOTIFY_CATEGORIES.forEach { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { toggleCategory(c) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = c in enabled, onCheckedChange = { toggleCategory(c) })
                            Text(c)
                        }
                    }
                }
            },
        )
    }
}

/** זוהר שעובר על פני אזור בזמן שהתמונה נטענת. */
@Composable
private fun ShimmerOverlay(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x = transition.animateFloat(
        initialValue = -600f,
        targetValue = 1400f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "x",
    )
    Box(
        modifier.drawBehind {
            val s = x.value
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent),
                    start = Offset(s, 0f),
                    end = Offset(s + 400f, 400f),
                )
            )
        }
    )
}

/** רקע צבעוני שמופיע עד שהתמונה נטענת, או במקומה אם אין תמונה. */
@Composable
private fun ImagePlaceholder(tint: Color, shimmer: Boolean, glyph: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(tint, lerp(tint, Indigo, 0.65f)))
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (glyph && !shimmer) Text("✦", color = Color.White.copy(alpha = 0.55f), fontSize = 44.sp)
        if (shimmer) ShimmerOverlay(Modifier.fillMaxSize())
    }
}

@Composable
private fun CardImage(item: NewsItem, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var loaded by remember(item.imageUrl) { mutableStateOf(false) }
    var failed by remember(item.imageUrl) { mutableStateOf(false) }
    val hasImage = item.imageUrl.isNotBlank() && !failed

    Box(modifier) {
        ImagePlaceholder(
            tint = categoryColor(item.category),
            shimmer = hasImage && !loaded,
            glyph = true,
            modifier = Modifier.fillMaxSize(),
        )
        if (hasImage) {
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(item.imageUrl).crossfade(600).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { loaded = true },
                onError = { failed = true },
            )
        }
    }
}

@Composable
private fun CategoryPill(category: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(categoryColor(category), RoundedCornerShape(50))
            .padding(horizontal = 11.dp, vertical = 4.dp)
    ) {
        Text(
            text = category,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
fun NewsCard(
    item: NewsItem,
    showHe: Boolean,
    index: Int,
    featured: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val title = if (showHe && item.titleHe.isNotBlank()) item.titleHe else item.title
    val summary =
        if (showHe && item.titleHe.isNotBlank() && item.summaryHe.isNotBlank()) item.summaryHe else item.summary
    val meta = listOf(item.source, ago(item.date)).filter { it.isNotBlank() }.joinToString(" · ")

    // כניסה: הכרטיסים הראשונים עולים ומתבהרים בזה אחר זה, פעם אחת
    var visible by rememberSaveable(item.link) { mutableStateOf(index >= 8) }
    LaunchedEffect(item.link) {
        if (!visible) {
            delay(index * 80L)
            visible = true
        }
    }
    val enterProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(500, easing = FastOutSlowInEasing),
        label = "enter",
    )

    // לחיצה: הכרטיס מתכווץ קצת ומקפץ חזרה
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )

    Card(
        onClick = onOpen,
        interactionSource = interaction,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = enterProgress
                translationY = (1f - enterProgress) * 56.dp.toPx()
                scaleX = pressScale
                scaleY = pressScale
            },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        if (featured) {
            Box(modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)) {
                CardImage(item, Modifier.fillMaxSize())
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                startY = 120f,
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryPill(item.category)
                    Crossfade(targetState = title, animationSpec = tween(350), label = "title") { t ->
                        Text(
                            text = t,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp,
                            lineHeight = 30.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(meta, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                }
            }
        } else {
            Column {
                Box(modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)) {
                    CardImage(item, Modifier.fillMaxSize())
                    CategoryPill(
                        item.category,
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp),
                    )
                }
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Crossfade(targetState = title, animationSpec = tween(350), label = "title") { t ->
                        Text(
                            text = t,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                        )
                    }
                    if (summary.isNotBlank()) {
                        Crossfade(targetState = summary, animationSpec = tween(350), label = "summary") { s ->
                            Text(
                                text = s,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = "לכתבה המלאה ←",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/** כרטיס שלד שמוצג בזמן הטעינה הראשונה. */
@Composable
private fun SkeletonCard() {
    val bar = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        Column {
            Box(modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)) {
                ImagePlaceholder(
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                    shimmer = true,
                    glyph = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth(0.35f).height(12.dp).background(bar, RoundedCornerShape(6.dp)))
                Box(Modifier.fillMaxWidth().height(18.dp).background(bar, RoundedCornerShape(6.dp)))
                Box(Modifier.fillMaxWidth(0.75f).height(18.dp).background(bar, RoundedCornerShape(6.dp)))
            }
        }
    }
}

private fun ago(ts: Long): String {
    if (ts <= 0) return ""
    val minutes = (System.currentTimeMillis() - ts) / 60_000
    return when {
        minutes < 1 -> "הרגע"
        minutes < 60 -> "לפני $minutes דק׳"
        minutes < 1440 -> "לפני ${minutes / 60} שע׳"
        minutes < 2880 -> "אתמול"
        else -> "לפני ${minutes / 1440} ימים"
    }
}
