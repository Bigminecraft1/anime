@file:OptIn(ExperimentalMaterial3Api::class)

package com.animenews.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val Pink = Color(0xFFD6336C)

@Composable
fun AnimeNewsTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFFFF6B9A),
            background = Color(0xFF0F1426),
            surface = Color(0xFF181F38),
            onBackground = Color(0xFFE8ECF8),
            onSurface = Color(0xFFE8ECF8),
            onSurfaceVariant = Color(0xFF9AA4C7),
        )
    } else {
        lightColorScheme(
            primary = Pink,
            background = Color(0xFFEEF1F7),
            surface = Color(0xFFFFFFFF),
            onBackground = Color(0xFF151B33),
            onSurface = Color(0xFF151B33),
            onSurfaceVariant = Color(0xFF5B6482),
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun NewsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current

    var news by remember { mutableStateOf(NewsRepo.cached(ctx)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("הכל") }

    fun refresh() {
        if (loading) return
        scope.launch {
            loading = true
            error = null
            try {
                val fresh = NewsRepo.fetchAll()
                if (fresh.isEmpty()) {
                    error = "לא הצלחתי לטעון חדשות. בדוק את החיבור לאינטרנט ונסה שוב."
                } else {
                    news = fresh
                    NewsRepo.saveCache(ctx, fresh)
                    NewsRepo.markSeen(ctx, fresh)
                }
            } catch (e: Exception) {
                error = "הטעינה נכשלה. משוך למטה כדי לנסות שוב."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    val shown = if (filter == "הכל") news else news.filter { it.category == filter }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = buildAnnotatedString {
                    append("חדשות ")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("אנימה") }
                },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(NewsRepo.CATEGORIES) { c ->
                    FilterChip(
                        selected = filter == c,
                        onClick = { filter = c },
                        label = { Text(c) },
                    )
                }
            }

            error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(16.dp),
                )
            }

            PullToRefreshBox(
                isRefreshing = loading,
                onRefresh = { refresh() },
                modifier = Modifier.weight(1f),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (shown.isEmpty() && !loading) {
                        item {
                            Text(
                                text = "אין כתבות להצגה. משוך למטה כדי לרענן.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(shown, key = { it.link }) { item ->
                        NewsCard(item) { uri.openUri(item.link) }
                    }
                }
            }
        }
    }
}

@Composable
fun NewsCard(item: NewsItem, onOpen: () -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = item.category,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = listOf(item.source, ago(item.date)).filter { it.isNotBlank() }.joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            if (item.summary.isNotBlank()) {
                Text(
                    text = item.summary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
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
