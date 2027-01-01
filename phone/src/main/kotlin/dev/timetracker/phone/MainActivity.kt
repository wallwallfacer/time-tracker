package dev.timetracker.phone

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.gms.wearable.Wearable
import dev.timetracker.core.Block
import dev.timetracker.core.MergePreview
import dev.timetracker.core.ViewMode
import dev.timetracker.core.deriveBlocks
import dev.timetracker.core.mergePreviews
import dev.timetracker.phone.data.AppDatabase
import dev.timetracker.phone.data.LocalBackup
import dev.timetracker.phone.data.PointRepository
import dev.timetracker.phone.sync.LatestPublisher
import dev.timetracker.phone.sync.PointItemConsumer
import dev.timetracker.phone.ui.AppLanguage
import dev.timetracker.phone.ui.AppThemes
import dev.timetracker.phone.ui.LabelSheet
import dev.timetracker.phone.ui.LabelSheetViewModel
import dev.timetracker.phone.ui.MergeSheet
import dev.timetracker.phone.ui.OverviewScreen
import dev.timetracker.phone.ui.formatBlockRange
import dev.timetracker.phone.ui.SettingsScreen
import dev.timetracker.phone.ui.SettingsViewModel
import dev.timetracker.phone.ui.ThemeChoice
import dev.timetracker.phone.ui.ThemePrefs
import dev.timetracker.phone.ui.ThemeViewModel
import dev.timetracker.phone.ui.TimeTrackerTheme
import dev.timetracker.phone.ui.resolveDark
import dev.timetracker.phone.ui.TimelineScreen
import dev.timetracker.phone.ui.TimelineViewModel
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** AppCompatActivity so the in-app language applies below Android 13 too. */
class MainActivity : AppCompatActivity() {
    private val zone = ZoneId.systemDefault()

    private val viewModel: TimelineViewModel by viewModels {
        viewModelFactory {
            initializer {
                TimelineViewModel(
                    PointRepository(AppDatabase.get(applicationContext)),
                    LatestPublisher(Wearable.getDataClient(applicationContext)),
                    zone,
                    System::currentTimeMillis,
                )
            }
        }
    }

    private val labelViewModel: LabelSheetViewModel by viewModels {
        viewModelFactory {
            initializer {
                LabelSheetViewModel(
                    PointRepository(AppDatabase.get(applicationContext)),
                    LatestPublisher(Wearable.getDataClient(applicationContext)),
                    System::currentTimeMillis,
                )
            }
        }
    }

    private val settingsViewModel: SettingsViewModel by viewModels {
        viewModelFactory {
            initializer {
                SettingsViewModel(
                    PointRepository(AppDatabase.get(applicationContext)), zone,
                    LatestPublisher(Wearable.getDataClient(applicationContext)), System::currentTimeMillis,
                )
            }
        }
    }

    private val themeViewModel: ThemeViewModel by viewModels {
        viewModelFactory {
            initializer {
                val prefs = ThemePrefs(applicationContext)
                // Read once before the first frame so a saved theme does not flash Rail at startup.
                val initial = runBlocking { ThemeChoice(AppThemes.byId(prefs.themeId.first()), prefs.mode.first()) }
                ThemeViewModel(prefs, initial)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            runCatching { PointItemConsumer.sweep(applicationContext) }
                .onFailure { Log.w(TAG, "Failed to sweep leftover watch points", it) }
        }
    }

    override fun onStop() {
        super.onStop()
        LocalBackup.schedule(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val choice by themeViewModel.choice.collectAsStateWithLifecycle()
            val dark = resolveDark(choice.mode, choice.theme, isSystemInDarkTheme())
            // Transparent system bars that follow the app's light/dark surface; every screen pads itself via Scaffold.
            DisposableEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                onDispose {}
            }
            TimeTrackerTheme(dark, choice.theme) {
                var screen by rememberSaveable { mutableStateOf("timeline") }
                if (screen == "settings") {
                    BackHandler { screen = "timeline" }
                    SettingsScreen(
                        settingsViewModel, zone, onBack = { screen = "timeline" },
                        choice = choice, onTheme = themeViewModel::setTheme, onMode = themeViewModel::setMode,
                        language = remember { AppLanguage.chosen() }, onLanguage = AppLanguage::choose,
                    )
                    return@TimeTrackerTheme
                }
                val mode by viewModel.mode.collectAsStateWithLifecycle()
                if (mode != ViewMode.DAY) {
                    BackHandler { viewModel.setMode(ViewMode.DAY) }
                    // Null only for the first frame after switching, before the overview is computed.
                    viewModel.overview.collectAsStateWithLifecycle().value?.let {
                        OverviewScreen(
                            state = it,
                            zone = zone,
                            onPrev = viewModel::previous,
                            onNext = viewModel::next,
                            onCurrent = viewModel::current,
                            onMode = viewModel::setMode,
                            onOpenDay = viewModel::openDay,
                            onFocus = viewModel::toggleFocus,
                            onSettings = { screen = "settings" },
                        )
                    }
                    return@TimeTrackerTheme
                }
                val state by viewModel.state.collectAsStateWithLifecycle()
                val points by labelViewModel.points.collectAsStateWithLifecycle()
                val tags by labelViewModel.tags.collectAsStateWithLifecycle()
                var selectedId by remember { mutableStateOf<String?>(null) }
                var mergingId by remember { mutableStateOf<String?>(null) }
                // One snackbar for every merge/delete (row long-press and the sheet), so both offer undo.
                val snackbar = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                val deletedMessage = stringResource(R.string.deleted_point)
                val unlabeledLabel = stringResource(R.string.unlabeled)
                val undoLabel = stringResource(R.string.undo)
                fun deleteWithUndo(block: Block) {
                    val removed = block.start
                    viewModel.deletePoint(removed)
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val result = snackbar.showSnackbar(deletedMessage, undoLabel, duration = SnackbarDuration.Short)
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(removed)
                    }
                }
                fun mergeWithUndo(block: Block, preview: MergePreview, message: String) {
                    viewModel.merge(block, preview.direction)
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val result = snackbar.showSnackbar(message, undoLabel, duration = SnackbarDuration.Short)
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoMerge(block, preview.direction)
                    }
                }
                TimelineScreen(
                    state = state,
                    zone = zone,
                    onPrev = viewModel::previous,
                    onNext = viewModel::next,
                    onToday = viewModel::current,
                    onMode = viewModel::setMode,
                    onMark = viewModel::mark,
                    onRowClick = { selectedId = it.start.id },
                    onDeleteRow = { mergingId = it.start.id },
                    onSettings = { screen = "settings" },
                    snackbar = snackbar,
                )
                // Re-derive from the latest points so the sheet follows edits; dismiss if the block vanished.
                selectedId?.let { id ->
                    val block = deriveBlocks(points, System.currentTimeMillis()).firstOrNull { it.start.id == id }
                    if (block == null) {
                        LaunchedEffect(id) { selectedId = null }
                    } else {
                        LabelSheet(
                            block, labelViewModel, zone,
                            onDeleteStart = {
                                selectedId = null
                                mergingId = it.start.id
                            },
                            onDismiss = { selectedId = null },
                        )
                    }
                }
                mergingId?.let { id ->
                    val now = System.currentTimeMillis()
                    val block = deriveBlocks(points, now).firstOrNull { it.start.id == id }
                    if (block == null) {
                        LaunchedEffect(id) { mergingId = null }
                    } else {
                        val previews = mergePreviews(points, block, now)
                        val tagsById = remember(tags) { tags.associateBy { it.id } }
                        val mergedMessages = previews.associate { preview ->
                            val survivorLabel = tagsById[preview.survivorAfter.start.tagId]?.name ?: unlabeledLabel
                            val afterRange = formatBlockRange(preview.survivorAfter, zone)
                            preview.direction to stringResource(R.string.merged_result, survivorLabel, afterRange)
                        }
                        MergeSheet(
                            block = block,
                            previews = previews,
                            tags = tags,
                            zone = zone,
                            onMerge = { preview ->
                                mergingId = null
                                mergeWithUndo(block, preview, mergedMessages.getValue(preview.direction))
                            },
                            onDeleteOnly = {
                                mergingId = null
                                deleteWithUndo(block)
                            },
                            onDismiss = { mergingId = null },
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
