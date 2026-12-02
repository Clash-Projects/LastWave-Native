package com.lastwave.app.ui.recap

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable.combinedClickable
import androidx.compose.foundation.lazy.horizontalPager
import androidx.compose.foundation.lazy.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.asAndroidBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.CircularProgressIndicator
import com.lastwave.app.data.recap.RecapUiState
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.recap.components.RecapSlideContent
import com.lastwave.app.ui.recap.components.RECAP_SLIDE_COUNT

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyRecapScreen(
    yearMonth: String?,
    onBack: () -> Unit,
    viewModel: MonthlyRecapViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val availableMonths by viewModel.availableMonths.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(initialPage = 0)
    val currentPage by pagerState.currentPageInt
    var paused by remember { mutableStateOf(false) }
    val captureLayers = remember { mutableMapOf<Int, GraphicsLayer>() }

    val initialMonth = yearMonth.takeIf(String::isNotBlank) ?: java.time.YearMonth.now(java.time.ZoneId.systemDefault()).toString()
    LaunchedEffect(initialMonth) {
        viewModel.selectMonth(initialMonth)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                modifier = Modifier.fillMaxWidth(),
                colors = MaterialTheme.topAppBarColors(),
                title = {
                    Text("Monthly Recap", style = MaterialTheme.typography.titleLarge)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { expanded = true }) {
                            Text(viewModel.selectedMonth.value ?: initialMonth, style = MaterialTheme.typography.labelLarge, overflow = TextOverflow.Ellipsis)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(text = { Text("Latest completed") }, onClick = {
                                expanded = false
                                viewModel.selectLatestCompleted()
                            })
                            availableMonths.forEach { month ->
                                DropdownMenuItem(text = { Text(month) }, onClick = {
                                    expanded = false
                                    viewModel.selectMonth(month)
                                })
                            }
                        }
                    }
                }
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (uiState) {
                RecapUiState.Loading -> {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        ExpressiveLoadingIndicator(message = "Preparing your recap")
                    }
                }
                RecapUiState.Locked -> {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Keep listening to unlock your monthly recap!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Play more tracks this month and your recap will appear here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                is RecapUiState.Empty -> {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No listens for ${uiState.yearMonth}", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Play some music and come back at month-end.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                is RecapUiState.Error -> {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(uiState.message, style = MaterialTheme.typography.bodyLarge)
                        Spacer(modifier = Modifier.height(16.dp))
                        TextButton(onClick = { viewModel.selectMonth(viewModel.selectedMonth.value ?: initialMonth) }) {
                            Text("Try again")
                        }
                    }
                }
                is RecapUiState.Data -> {
                    val recap = uiState.recap
                    Column(Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .combinedClickable(onLongClick = { paused = !paused }),
                        ) {
                            horizontalPager(
                                state = pagerState,
                                pageCount = RECAP_SLIDE_COUNT,
                                modifier = Modifier.fillMaxSize(),
                            ) { page ->
                                Box(Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer { captureLayers[page] = it },
                                    ) {
                                        com.lastwave.app.ui.recap.components.RecapSlideContent(page, recap)
                                    }
                                }
                            }
                            if (paused) {
                                Icon(Icons.Default.Pause, "Paused", modifier = Modifier.align(Alignment.Center).size(40.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, top = 8.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            repeat(RECAP_SLIDE_COUNT) { index ->
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(if (index == currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                        ) {
                            IconButton(onClick = { pagerState.scrollToPage(currentPage - 1) }, enabled = currentPage > 0) {
                                Icon(Icons.Default.ArrowBack, "Previous slide")
                            }
                            IconButton(onClick = { pagerState.scrollToPage(currentPage + 1) }, enabled = currentPage < RECAP_SLIDE_COUNT - 1) {
                                Icon(Icons.Default.ArrowForward, "Next slide")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            TextButton(
                                onClick = {
                                    captureLayers[currentPage]?.let { layer ->
                                        val bitmap = layer.toImageBitmap().asAndroidBitmap()
                                        viewModel.shareSlide(context, bitmap, "recap_${recap.yearMonth}_slide${currentPage + 1}")
                                    }
                                },
                                enabled = !isExporting,
                            ) {
                                if (isExporting) CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                else { Icon(Share, "Share card") }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            TextButton(
                                onClick = {
                                    captureLayers[currentPage]?.let { layer ->
                                        val bitmap = layer.toImageBitmap().asAndroidBitmap()
                                        viewModel.saveSlide(bitmap, "recap_${recap.yearMonth}_slide${currentPage + 1}")
                                    }
                                },
                                enabled = !isExporting,
                            ) {
                                if (isExporting) CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                else { Icon(Download, "Save to gallery") }
                            }
                        }
                    }
                }
            }
        }
    }
}
