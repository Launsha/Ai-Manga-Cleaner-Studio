package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.MangaCleanerViewModel
import com.example.ui.screens.CleanScreen
import com.example.ui.screens.CompareScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MangaBackground
import com.example.ui.theme.MangaCleanerTheme
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant

object Routes {
    const val CLEAN = "bersihkan"
    const val HISTORY = "riwayat"
    const val SETTINGS = "pengaturan"
    const val COMPARE = "bandingkan/{pageId}"
    const val EDITOR = "editor/{pageId}"
    const val READER = "baca/{jobId}?pageId={pageId}"

    fun compareRoute(pageId: Long) = "bandingkan/$pageId"
    fun editorRoute(pageId: Long) = "editor/$pageId"
    fun readerRoute(jobId: Long, pageId: Long? = null): String {
        val focus = pageId ?: -1L
        return "baca/$jobId?pageId=$focus"
    }
}

private data class BottomNavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(MangaBackground.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(MangaSurface.toArgb())
        )
        setContent {
            MangaCleanerTheme {
                MangaCleanerApp()
            }
        }
    }
}

@Composable
fun MangaCleanerApp(
    viewModel: MangaCleanerViewModel = viewModel()
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val effectiveMode by viewModel.effectiveMode.collectAsStateWithLifecycle()
    val batchState by viewModel.batchState.collectAsStateWithLifecycle()
    val activeJob by viewModel.activeJob.collectAsStateWithLifecycle()
    val historyJobs by viewModel.historyJobs.collectAsStateWithLifecycle()
    val isRecomposingBlock by viewModel.isRecomposingBlock.collectAsStateWithLifecycle()
    val resultVersion by viewModel.resultVersion.collectAsStateWithLifecycle()
    val editorFonts by viewModel.editorFonts.collectAsStateWithLifecycle()
    val googleFontNotice by viewModel.googleFontNotice.collectAsStateWithLifecycle()
    val isExportingTranslation by viewModel.isExportingTranslation.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val tabs = remember {
        listOf(
            BottomNavTab(
                route = Routes.CLEAN,
                labelRes = R.string.nav_clean,
                selectedIcon = Icons.Filled.AutoFixHigh,
                unselectedIcon = Icons.Outlined.AutoFixHigh,
                testTag = "nav_tab_bersihkan"
            ),
            BottomNavTab(
                route = Routes.HISTORY,
                labelRes = R.string.nav_history,
                selectedIcon = Icons.Filled.History,
                unselectedIcon = Icons.Outlined.History,
                testTag = "nav_tab_riwayat"
            ),
            BottomNavTab(
                route = Routes.SETTINGS,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Filled.Tune,
                unselectedIcon = Icons.Outlined.Tune,
                testTag = "nav_tab_pengaturan"
            )
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isFullScreenRoute =
        currentDestination?.route?.startsWith("bandingkan") == true ||
            currentDestination?.route?.startsWith("editor") == true ||
            currentDestination?.route?.startsWith("baca") == true

    val sharePage: (List<String>) -> Unit = { paths ->
        val intent = viewModel.buildShareIntent(paths)
        if (intent != null) {
            context.startActivity(Intent.createChooser(intent, "Bagikan hasil MangaCleaner"))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && !isFullScreenRoute

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = if (isFullScreenRoute) WindowInsets(0) else WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && !isFullScreenRoute) {
                    NavigationBar(
                        containerColor = MangaSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MangaPrimary,
                                    selectedTextColor = MangaPrimary,
                                    indicatorColor = MangaPrimaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MangaSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MangaPrimary,
                                    selectedTextColor = MangaPrimary,
                                    indicatorColor = MangaPrimaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.CLEAN,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(Routes.CLEAN) {
                        CleanScreen(
                            settings = settings,
                            selectedMode = effectiveMode,
                            batchState = batchState,
                            activeJob = activeJob,
                            resultVersion = resultVersion,
                            parseBlocks = { page -> viewModel.parseBlocks(page) },
                            onSelectMode = viewModel::setMode,
                            onImagesPicked = viewModel::onImagesPicked,
                            onStartBatch = viewModel::startBatch,
                            onCancelBatch = viewModel::cancelBatch,
                            onRetryFailed = { viewModel.retryFailed() },
                            onClearQueue = viewModel::clearActiveQueue,
                            onOpenCompare = { pageId ->
                                navController.navigate(Routes.compareRoute(pageId))
                            },
                            onOpenEditor = { pageId ->
                                navController.navigate(Routes.editorRoute(pageId))
                            },
                            onSavePage = viewModel::savePageToGallery,
                            onSharePage = { page ->
                                page.resultPath?.let { sharePage(listOf(it)) }
                            },
                            onSaveAllDone = viewModel::saveJobPagesToGallery,
                            onNavigateToSettings = {
                                navController.navigate(Routes.SETTINGS) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }

                    composable(Routes.HISTORY) {
                        HistoryScreen(
                            jobs = historyJobs,
                            onOpenCompare = { pageId ->
                                navController.navigate(Routes.compareRoute(pageId))
                            },
                            onOpenEditor = { pageId ->
                                navController.navigate(Routes.editorRoute(pageId))
                            },
                            onOpenReader = { jobId ->
                                navController.navigate(Routes.readerRoute(jobId))
                            },
                            onLoadInCleaner = { job ->
                                viewModel.openJobInCleaner(job)
                                navController.navigate(Routes.CLEAN) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onRetryJob = { jobId ->
                                viewModel.retryFailed(jobId)
                                navController.navigate(Routes.CLEAN) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onSaveAllPages = viewModel::saveJobPagesToGallery,
                            onExportTranslatedJob = viewModel::exportAllEditedPagesInJob,
                            onDeleteJob = viewModel::deleteJob
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            onSaveApiKey = viewModel::saveApiKey,
                            onSaveGeminiModel = viewModel::saveGeminiModel,
                            onSelectDefaultMode = viewModel::saveDefaultMode,
                            onSelectMaxImageSize = viewModel::saveMaxImageSize
                        )
                    }

                    composable(
                        route = Routes.COMPARE,
                        arguments = listOf(navArgument("pageId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val pageId = backStackEntry.arguments?.getLong("pageId") ?: -1L
                        val pageFlow = remember(pageId) { viewModel.observePage(pageId) }
                        val page by pageFlow.collectAsStateWithLifecycle(initialValue = null)
                        val blocks = remember(page?.blocksJson) { viewModel.parseBlocks(page) }

                        CompareScreen(
                            page = page,
                            blocks = blocks,
                            isRecomposing = isRecomposingBlock,
                            resultVersion = resultVersion,
                            onToggleBlock = { blockId ->
                                if (pageId > 0) viewModel.toggleTextBlock(pageId, blockId)
                            },
                            onOpenEditor = { targetPageId ->
                                navController.navigate(Routes.editorRoute(targetPageId))
                            },
                            onSave = viewModel::savePageToGallery,
                            onShare = { p ->
                                p.resultPath?.let { sharePage(listOf(it)) }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = Routes.EDITOR,
                        arguments = listOf(navArgument("pageId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val pageId = backStackEntry.arguments?.getLong("pageId") ?: -1L
                        val pageFlow = remember(pageId) { viewModel.observePage(pageId) }
                        val page by pageFlow.collectAsStateWithLifecycle(initialValue = null)
                        val ocrBlocks = remember(page?.ocrBlocksJson) { viewModel.parseOcrBlocks(page) }
                        val detectedBlocks = remember(page?.blocksJson) { viewModel.parseBlocks(page) }
                        val initialLayers = remember(page?.id) { viewModel.parseTextLayers(page) }

                        EditorScreen(
                            page = page,
                            initialLayers = initialLayers,
                            ocrBlocks = ocrBlocks,
                            detectedBlocks = detectedBlocks,
                            fonts = editorFonts,
                            googleFontNotice = googleFontNotice,
                            fontManager = viewModel.fontManager,
                            isExporting = isExportingTranslation,
                            onPersistLayers = viewModel::autosaveTextLayers,
                            onImportFont = viewModel::importCustomFont,
                            onExportCurrentPage = viewModel::exportTranslatedPage,
                            onExportAllEditedPages = viewModel::exportAllEditedPagesInJob,
                            onOpenReader = { jobId, focusPageId ->
                                navController.navigate(Routes.readerRoute(jobId, focusPageId))
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = Routes.READER,
                        arguments = listOf(
                            navArgument("jobId") { type = NavType.LongType },
                            navArgument("pageId") {
                                type = NavType.LongType
                                defaultValue = -1L
                            }
                        )
                    ) { backStackEntry ->
                        val jobId = backStackEntry.arguments?.getLong("jobId") ?: -1L
                        val focusPageId = backStackEntry.arguments?.getLong("pageId")?.takeIf { it > 0L }
                        val jobFlow = remember(jobId) { viewModel.observeJob(jobId) }
                        val jobWithPages by jobFlow.collectAsStateWithLifecycle(initialValue = null)

                        ReaderScreen(
                            jobWithPages = jobWithPages,
                            initialFocusPageId = focusPageId,
                            fontManager = viewModel.fontManager,
                            parseLayers = { p -> viewModel.parseTextLayers(p) },
                            onSaveScrollPosition = viewModel::saveReaderScrollPosition,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
