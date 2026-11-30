package com.bolpik.studio.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bolpik.studio.data.BolpikRepository
import com.bolpik.studio.data.PresetsCatalog
import com.bolpik.studio.data.ProjectsStorage
import com.bolpik.studio.engine.BackgroundRemover
import com.bolpik.studio.engine.ImageProcessor
import com.bolpik.studio.engine.ObjectInpainter
import com.bolpik.studio.engine.PixelEffectsEngine
import com.bolpik.studio.engine.SubjectConfidenceMask
import com.bolpik.studio.model.AdjustmentParam
import com.bolpik.studio.model.AdjustmentsState
import com.bolpik.studio.model.AppliedCropStep
import com.bolpik.studio.model.BackgroundRemovalState
import com.bolpik.studio.model.BolpikProject
import com.bolpik.studio.model.BrushType
import com.bolpik.studio.model.CollageSlotItem
import com.bolpik.studio.model.CollageTemplate
import com.bolpik.studio.model.CropAspectRatio
import com.bolpik.studio.model.CropRectNorm
import com.bolpik.studio.model.CurveChannel
import com.bolpik.studio.model.CurvePoint
import com.bolpik.studio.model.CurvesState
import com.bolpik.studio.model.DrawStroke
import com.bolpik.studio.model.EditorDocumentSnapshot
import com.bolpik.studio.model.EditorHistoryEntry
import com.bolpik.studio.model.EditorToolTab
import com.bolpik.studio.model.EffectsState
import com.bolpik.studio.model.ExportFormat
import com.bolpik.studio.model.FilterCategory
import com.bolpik.studio.model.FrameConfig
import com.bolpik.studio.model.FrameStyle
import com.bolpik.studio.model.HslAdjustment
import com.bolpik.studio.model.HslChannel
import com.bolpik.studio.model.HslState
import com.bolpik.studio.model.LightLeakStyle
import com.bolpik.studio.model.MaskBrushStroke
import com.bolpik.studio.model.MaskType
import com.bolpik.studio.model.NormPoint
import com.bolpik.studio.model.ObjectMaskStroke
import com.bolpik.studio.model.ObjectRemovalOperation
import com.bolpik.studio.model.PresetRecipe
import com.bolpik.studio.model.ProjectEditState
import com.bolpik.studio.model.RetouchState
import com.bolpik.studio.model.SamplePhoto
import com.bolpik.studio.model.SavedExportItem
import com.bolpik.studio.model.SelectiveMaskLayer
import com.bolpik.studio.model.StickerKind
import com.bolpik.studio.model.StickerLayer
import com.bolpik.studio.model.TextFontStyle
import com.bolpik.studio.model.TextLayer
import com.bolpik.studio.model.TransformState
import com.bolpik.studio.model.WhiteBalanceState
import com.bolpik.studio.model.defaultCurvePoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class EditorUiState(
    val activeProjectId: String? = null,
    val projectTitle: String = "Proyecto",
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
    val originalBitmap: Bitmap? = null,
    val workingBitmap: Bitmap? = null,
    val gradedPreviewBitmap: Bitmap? = null,
    val appliedCrops: List<AppliedCropStep> = emptyList(),
    val adjustments: AdjustmentsState = AdjustmentsState(),
    val selectedAdjParam: AdjustmentParam = AdjustmentParam.EXPOSURE,
    val whiteBalance: WhiteBalanceState = WhiteBalanceState(),
    val isSamplingNeutral: Boolean = false,
    val curves: CurvesState = CurvesState(),
    val selectedCurveChannel: CurveChannel = CurveChannel.RGB,
    val hsl: HslState = HslState(),
    val selectedHslChannel: HslChannel = HslChannel.RED,
    val effects: EffectsState = EffectsState(),
    val retouch: RetouchState = RetouchState(),
    val selectiveMasks: List<SelectiveMaskLayer> = emptyList(),
    val selectedMaskId: String? = null,
    val isMaskBrushErasing: Boolean = false,
    val showMaskOverlay: Boolean = true,
    val bgRemoval: BackgroundRemovalState = BackgroundRemovalState(),
    val hasBgMask: Boolean = false,
    val isRemovingBackground: Boolean = false,
    val isObjectRemovalMode: Boolean = false,
    val objectRemovals: List<ObjectRemovalOperation> = emptyList(),
    val pendingObjectMaskStrokes: List<ObjectMaskStroke> = emptyList(),
    val objectBrushSizeNorm: Float = 0.055f,
    val isObjectBrushErasing: Boolean = false,
    val isRemovingObject: Boolean = false,
    val activeFilterId: String = "original",
    val filterIntensity: Float = 1f,
    val filterThumbnails: Map<String, Bitmap> = emptyMap(),
    val cropAspect: CropAspectRatio = CropAspectRatio.FREE,
    val cropRect: CropRectNorm = CropRectNorm(),
    val transform: TransformState = TransformState(),
    val strokes: List<DrawStroke> = emptyList(),
    val activeBrushType: BrushType = BrushType.NORMAL,
    val activeBrushColor: Long = 0xFF10E88A,
    val activeBrushSizeNorm: Float = 0.018f,
    val activeBrushOpacity: Float = 1f,
    val textLayers: List<TextLayer> = emptyList(),
    val selectedTextId: String? = null,
    val stickerLayers: List<StickerLayer> = emptyList(),
    val selectedStickerId: String? = null,
    val frameConfig: FrameConfig = FrameConfig(),
    val activeToolTab: EditorToolTab = EditorToolTab.ADJUST,
    val isComparing: Boolean = false,
    val splitPosition: Float = 0.5f,
    val historyEntries: List<EditorHistoryEntry> = emptyList(),
    val historyIndex: Int = 0,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isBusy: Boolean = false,
    val lastAutoSavedMillis: Long = 0L,
    val statusMessage: String? = null
)

data class ExportUiState(
    val targetProjectId: String? = null,
    val targetProjectName: String = "Proyecto",
    val previewBitmap: Bitmap? = null,
    val format: ExportFormat = ExportFormat.JPEG,
    val quality: Int = 92,
    val addWatermark: Boolean = false,
    val estimatedSizeBytes: Long = 0L,
    val isExporting: Boolean = false,
    val savedItem: SavedExportItem? = null
)

data class CollageUiState(
    val template: CollageTemplate = CollageTemplate.FOUR_GRID,
    val slots: List<CollageSlotItem> = List(6) { CollageSlotItem(index = it) },
    val spacingNorm: Float = 0.022f,
    val cornerRadiusNorm: Float = 0.025f,
    val bgColorArgb: Long = 0xFF101814,
    val aspectRatio: Float = 1f,
    val isBusy: Boolean = false
)

data class PresetsUiState(
    val selectedCategory: FilterCategory = FilterCategory.ALL,
    val previewBitmap: Bitmap? = null,
    val previewTitle: String = "Neón Nocturno",
    val selectedSampleId: String? = null,
    val previewUri: Uri? = null,
    val selectedRecipeId: String? = null
)

class BolpikViewModel @JvmOverloads constructor(
    application: Application,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : AndroidViewModel(application) {

    private val repository = BolpikRepository(application.applicationContext)
    private val projectsStorage = ProjectsStorage(application.applicationContext)
    private val editorSessionPrefs = application.applicationContext.getSharedPreferences(
        "bolpik_editor_session",
        Context.MODE_PRIVATE
    )
    private val appContext get() = getApplication<Application>().applicationContext

    val darkroomMode: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()

    val appLanguage: StateFlow<String> = repository.appLanguageFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "es")

    val customPresets: StateFlow<List<PresetRecipe>> = repository.customPresetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exportsHistory: StateFlow<List<SavedExportItem>> = repository.exportsHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _projects = MutableStateFlow<List<BolpikProject>>(emptyList())
    val projects: StateFlow<List<BolpikProject>> = _projects.asStateFlow()

    private val _isStartupReady = MutableStateFlow(false)
    val isStartupReady: StateFlow<Boolean> = _isStartupReady.asStateFlow()

    private val _editorState = MutableStateFlow(EditorUiState())
    val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

    private val _exportState = MutableStateFlow(ExportUiState())
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _collageState = MutableStateFlow(CollageUiState())
    val collageState: StateFlow<CollageUiState> = _collageState.asStateFlow()

    private val _presetsState = MutableStateFlow(PresetsUiState())
    val presetsState: StateFlow<PresetsUiState> = _presetsState.asStateFlow()

    private val historyTimeline = mutableListOf<EditorHistoryEntry>()
    private var historyCursor = -1
    private var pendingContinuousLabels: Pair<String, String>? = null
    private var cachedBgMask: SubjectConfidenceMask? = null
    private var pixelRenderJob: Job? = null
    private var autoSaveJob: Job? = null
    private val autoSaveMutex = Mutex()
    private var restoreSessionJob: Job? = null
    private var presetsPreloaded = false
    private var collagePreloaded = false

    companion object {
        private const val KEY_ACTIVE_PROJECT_ID = "active_editor_project_id"
        private const val KEY_ACTIVE_TOOL_TAB = "active_editor_tool_tab"
        private const val KEY_SELECTED_ADJ_PARAM = "active_editor_adj_param"
    }

    init {
        refreshProjects()
    }

    fun refreshProjects() {
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    projectsStorage.loadProjects()
                }
                _projects.value = loaded
            } finally {
                _isStartupReady.value = true
            }
        }
    }

    fun ensurePresetsPreloaded() {
        if (presetsPreloaded || _presetsState.value.previewBitmap != null) return
        presetsPreloaded = true
        viewModelScope.launch {
            val firstSample = PresetsCatalog.samplePhotos.first()
            val sampleBmp = withContext(Dispatchers.IO) {
                ImageProcessor.decodeDrawableBitmap(appContext, firstSample.drawableRes, 900)
            }
            if (sampleBmp != null) {
                _presetsState.update { current ->
                    if (current.previewBitmap != null) current
                    else current.copy(
                        previewBitmap = sampleBmp,
                        previewTitle = firstSample.title,
                        selectedSampleId = firstSample.id,
                        previewUri = null,
                        selectedRecipeId = current.selectedRecipeId ?: PresetsCatalog.builtInRecipes.first().id
                    )
                }
            }
        }
    }

    fun ensureCollagePreloaded() {
        if (collagePreloaded || _collageState.value.slots.any { it.bitmap != null }) return
        collagePreloaded = true
        viewModelScope.launch {
            val collageSamples = withContext(Dispatchers.IO) {
                PresetsCatalog.samplePhotos.mapNotNull { sample ->
                    ImageProcessor.decodeDrawableBitmap(appContext, sample.drawableRes, 800)?.let {
                        sample.title to it
                    }
                }
            }
            if (collageSamples.isNotEmpty()) {
                _collageState.update { current ->
                    if (current.slots.any { it.bitmap != null }) current
                    else {
                        val updatedSlots = current.slots.mapIndexed { idx, slot ->
                            if (idx < collageSamples.size) {
                                slot.copy(
                                    bitmap = collageSamples[idx].second,
                                    label = collageSamples[idx].first
                                )
                            } else {
                                slot
                            }
                        }
                        current.copy(slots = updatedSlots)
                    }
                }
            }
        }
    }

    private fun saveEditorSession(
        projectId: String?,
        tab: EditorToolTab = _editorState.value.activeToolTab,
        adjParam: AdjustmentParam = _editorState.value.selectedAdjParam
    ) {
        if (projectId == null) {
            savedStateHandle.remove<String>(KEY_ACTIVE_PROJECT_ID)
            savedStateHandle.remove<String>(KEY_ACTIVE_TOOL_TAB)
            savedStateHandle.remove<String>(KEY_SELECTED_ADJ_PARAM)
            editorSessionPrefs.edit().clear().apply()
        } else {
            savedStateHandle[KEY_ACTIVE_PROJECT_ID] = projectId
            savedStateHandle[KEY_ACTIVE_TOOL_TAB] = tab.name
            savedStateHandle[KEY_SELECTED_ADJ_PARAM] = adjParam.name
            editorSessionPrefs.edit()
                .putString(KEY_ACTIVE_PROJECT_ID, projectId)
                .putString(KEY_ACTIVE_TOOL_TAB, tab.name)
                .putString(KEY_SELECTED_ADJ_PARAM, adjParam.name)
                .apply()
        }
    }

    fun exitEditor() {
        flushAutoSaveNow()
        saveEditorSession(null)
    }

    fun restoreActiveEditorIfNeeded(onRestoreFailed: () -> Unit = {}) {
        val current = _editorState.value
        val working = current.workingBitmap
        val hasValidBitmaps = working != null &&
            !working.isRecycled &&
            current.originalBitmap?.isRecycled != true &&
            current.gradedPreviewBitmap?.isRecycled != true
        if (hasValidBitmaps || current.isBusy) return
        if (restoreSessionJob?.isActive == true) return

        val savedId = current.activeProjectId
            ?: savedStateHandle.get<String>(KEY_ACTIVE_PROJECT_ID)
            ?: editorSessionPrefs.getString(KEY_ACTIVE_PROJECT_ID, null)
        if (savedId.isNullOrBlank()) {
            onRestoreFailed()
            return
        }

        val tabName = savedStateHandle.get<String>(KEY_ACTIVE_TOOL_TAB)
            ?: editorSessionPrefs.getString(KEY_ACTIVE_TOOL_TAB, null)
        val restoredTab = EditorToolTab.entries.firstOrNull { it.name == tabName } ?: EditorToolTab.ADJUST

        val adjName = savedStateHandle.get<String>(KEY_SELECTED_ADJ_PARAM)
            ?: editorSessionPrefs.getString(KEY_SELECTED_ADJ_PARAM, null)
        val restoredAdj = AdjustmentParam.entries.firstOrNull { it.name == adjName } ?: AdjustmentParam.EXPOSURE

        restoreSessionJob = viewModelScope.launch {
            _editorState.update { it.copy(isBusy = true) }
            val project = withContext(Dispatchers.IO) {
                projectsStorage.loadProjects().firstOrNull { it.id == savedId }
            }
            if (project != null) {
                openProjectInEditor(project, initialTab = restoredTab) {
                    _editorState.update { it.copy(selectedAdjParam = restoredAdj) }
                }
            } else {
                saveEditorSession(null)
                _editorState.update { it.copy(isBusy = false) }
                onRestoreFailed()
            }
        }
    }

    fun setAppLanguage(langCode: String) {
        viewModelScope.launch {
            repository.setAppLanguage(langCode)
        }
    }

    fun toggleLanguage() {
        val next = if (appLanguage.value == "es") "en" else "es"
        setAppLanguage(next)
    }

    fun openUriInEditor(
        uri: Uri,
        title: String? = null,
        initialTab: EditorToolTab = EditorToolTab.ADJUST,
        initialRecipe: PresetRecipe? = null,
        onOpened: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _editorState.update { it.copy(isBusy = true, statusMessage = null) }
            val bmp = withContext(Dispatchers.IO) {
                ImageProcessor.decodeUriBitmap(appContext, uri, 4096)
            }
            if (bmp != null) {
                val defaultName = title ?: "Foto ${SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date())}"
                openOrCreateProjectForBitmap(
                    suggestedName = defaultName,
                    bitmap = bmp,
                    initialTab = initialTab,
                    initialRecipe = initialRecipe
                )
                onOpened()
            } else {
                _editorState.update {
                    it.copy(isBusy = false, statusMessage = "No se pudo cargar la imagen seleccionada")
                }
            }
        }
    }

    fun openSampleInEditor(
        sample: SamplePhoto,
        initialTab: EditorToolTab = EditorToolTab.ADJUST,
        initialRecipe: PresetRecipe? = null
    ) {
        viewModelScope.launch {
            _editorState.update { it.copy(isBusy = true, statusMessage = null) }
            val bmp = withContext(Dispatchers.IO) {
                ImageProcessor.decodeDrawableBitmap(appContext, sample.drawableRes, 2400)
            }
            if (bmp != null) {
                openOrCreateProjectForBitmap(
                    suggestedName = sample.title,
                    bitmap = bmp,
                    initialTab = initialTab,
                    initialRecipe = initialRecipe
                )
            } else {
                _editorState.update { it.copy(isBusy = false, statusMessage = "No se pudo abrir la imagen") }
            }
        }
    }

    fun openProjectInEditor(
        project: BolpikProject,
        initialTab: EditorToolTab = EditorToolTab.ADJUST,
        onOpened: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _editorState.update { it.copy(isBusy = true, statusMessage = null) }
            val loaded = withContext(Dispatchers.IO) {
                val origFull = projectsStorage.loadOriginalBitmap(project) ?: return@withContext null
                val origPreview = ImageProcessor.scaleDownIfNeeded(origFull, 1280)
                val editState = projectsStorage.loadEditState(project.id)
                val mask = projectsStorage.loadBgMask(project.id)
                val (workingPreview, _) = ImageProcessor.applyCropsWithObjectRemovals(
                    source = origPreview,
                    appliedCrops = editState.appliedCrops,
                    objectRemovals = editState.objectRemovals
                )
                if (origFull !== origPreview && !origFull.isRecycled) origFull.recycle()
                LoadedProjectBundle(origPreview, workingPreview, editState, mask, project.width, project.height)
            }
            if (loaded != null) {
                cachedBgMask = loaded.bgMask
                initializeEditorFromProject(
                    project = project,
                    sourceWidth = loaded.sourceWidth.takeIf { it > 0 } ?: loaded.originalPreview.width,
                    sourceHeight = loaded.sourceHeight.takeIf { it > 0 } ?: loaded.originalPreview.height,
                    originalPreview = loaded.originalPreview,
                    workingPreview = loaded.workingPreview,
                    editState = loaded.editState,
                    initialTab = initialTab
                )
                onOpened()
            } else {
                _editorState.update {
                    it.copy(isBusy = false, statusMessage = "No se encontró el archivo original del proyecto")
                }
            }
        }
    }

    private data class LoadedProjectBundle(
        val originalPreview: Bitmap,
        val workingPreview: Bitmap,
        val editState: ProjectEditState,
        val bgMask: SubjectConfidenceMask?,
        val sourceWidth: Int,
        val sourceHeight: Int
    )

    private suspend fun openOrCreateProjectForBitmap(
        suggestedName: String,
        bitmap: Bitmap,
        initialTab: EditorToolTab,
        initialRecipe: PresetRecipe?
    ) {
        val signature = withContext(Dispatchers.Default) {
            projectsStorage.computeBitmapSignature(bitmap)
        }
        val existing = withContext(Dispatchers.IO) {
            projectsStorage.findBySourceHash(signature)
        }

        if (existing != null) {
            val loaded = withContext(Dispatchers.IO) {
                val origFull = projectsStorage.loadOriginalBitmap(existing) ?: bitmap
                val origPreview = ImageProcessor.scaleDownIfNeeded(origFull, 1280)
                val editState = projectsStorage.loadEditState(existing.id)
                val mask = projectsStorage.loadBgMask(existing.id)
                val (workingPreview, _) = ImageProcessor.applyCropsWithObjectRemovals(
                    source = origPreview,
                    appliedCrops = editState.appliedCrops,
                    objectRemovals = editState.objectRemovals
                )
                if (origFull !== origPreview && origFull !== bitmap && !origFull.isRecycled) origFull.recycle()
                LoadedProjectBundle(origPreview, workingPreview, editState, mask, existing.width, existing.height)
            }
            if (bitmap !== loaded.originalPreview && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            val finalState = if (initialRecipe != null) {
                loaded.editState.copy(
                    adjustments = initialRecipe.adjustments,
                    filterId = initialRecipe.filterId,
                    filterIntensity = initialRecipe.filterIntensity
                )
            } else loaded.editState

            cachedBgMask = loaded.bgMask
            initializeEditorFromProject(
                project = existing,
                sourceWidth = loaded.sourceWidth.takeIf { it > 0 } ?: loaded.originalPreview.width,
                sourceHeight = loaded.sourceHeight.takeIf { it > 0 } ?: loaded.originalPreview.height,
                originalPreview = loaded.originalPreview,
                workingPreview = loaded.workingPreview,
                editState = finalState,
                initialTab = initialTab
            )
            if (initialRecipe != null) {
                flushAutoSaveNow()
            }
            refreshProjects()
            return
        }

        // Create new project immediately preserving full original resolution on disk
        val fullW = bitmap.width
        val fullH = bitmap.height
        val created = withContext(Dispatchers.IO) {
            projectsStorage.createProject(
                name = suggestedName,
                sourceHash = signature,
                originalBitmap = bitmap
            )
        }
        val previewBmp = withContext(Dispatchers.Default) {
            ImageProcessor.scaleDownIfNeeded(bitmap, 1280)
        }
        if (previewBmp !== bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        val initialEditState = if (initialRecipe != null) {
            ProjectEditState(
                adjustments = initialRecipe.adjustments,
                filterId = initialRecipe.filterId,
                filterIntensity = initialRecipe.filterIntensity
            )
        } else ProjectEditState()

        cachedBgMask = null
        initializeEditorFromProject(
            project = created,
            sourceWidth = fullW,
            sourceHeight = fullH,
            originalPreview = previewBmp,
            workingPreview = previewBmp,
            editState = initialEditState,
            initialTab = initialTab
        )
        if (initialRecipe != null) {
            flushAutoSaveNow()
        } else {
            refreshProjects()
        }
    }

    private suspend fun initializeEditorFromProject(
        project: BolpikProject,
        sourceWidth: Int,
        sourceHeight: Int,
        originalPreview: Bitmap,
        workingPreview: Bitmap,
        editState: ProjectEditState,
        initialTab: EditorToolTab
    ) {
        pixelRenderJob?.cancel()
        pendingContinuousLabels = null

        val activeObjectRemovals = editState.objectRemovals.filter { it.cropStepIndex >= editState.appliedCrops.size }
        val initialGraded = withContext(Dispatchers.Default) {
            if (PixelEffectsEngine.hasPixelWork(
                    curves = editState.curves,
                    hsl = editState.hsl,
                    effects = editState.effects,
                    retouch = editState.retouch,
                    selectiveMasks = editState.selectiveMasks,
                    bgMask = cachedBgMask,
                    bgRemoval = editState.bgRemoval,
                    objectRemovals = activeObjectRemovals
                )
            ) {
                PixelEffectsEngine.processPixelPipeline(
                    source = workingPreview,
                    curves = editState.curves,
                    hsl = editState.hsl,
                    effects = editState.effects,
                    retouch = editState.retouch,
                    selectiveMasks = editState.selectiveMasks,
                    bgMask = cachedBgMask,
                    bgRemoval = editState.bgRemoval,
                    objectRemovals = activeObjectRemovals
                )
            } else null
        }

        _editorState.value = EditorUiState(
            activeProjectId = project.id,
            projectTitle = project.name,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            originalBitmap = originalPreview,
            workingBitmap = workingPreview,
            gradedPreviewBitmap = initialGraded,
            appliedCrops = editState.appliedCrops,
            adjustments = editState.adjustments,
            whiteBalance = editState.whiteBalance,
            curves = editState.curves,
            hsl = editState.hsl,
            effects = editState.effects,
            retouch = editState.retouch,
            selectiveMasks = editState.selectiveMasks,
            selectedMaskId = editState.selectiveMasks.firstOrNull()?.id,
            bgRemoval = editState.bgRemoval,
            hasBgMask = cachedBgMask != null,
            objectRemovals = editState.objectRemovals,
            pendingObjectMaskStrokes = emptyList(),
            activeFilterId = editState.filterId,
            filterIntensity = editState.filterIntensity,
            strokes = editState.strokes,
            textLayers = editState.textLayers,
            stickerLayers = editState.stickerLayers,
            frameConfig = editState.frameConfig,
            activeToolTab = initialTab,
            lastAutoSavedMillis = project.updatedAtMillis,
            isBusy = false
        )

        saveEditorSession(
            projectId = project.id,
            tab = initialTab,
            adjParam = _editorState.value.selectedAdjParam
        )
        resetHistoryTimeline(currentSnapshot())

        val thumbs = withContext(Dispatchers.Default) {
            PresetsCatalog.filters.associate { filter ->
                filter.id to ImageProcessor.renderFilterThumbnail(workingPreview, filter.id, 140)
            }
        }
        _editorState.update { it.copy(filterThumbnails = thumbs) }
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(350)
            performAutoSave()
        }
    }

    fun flushAutoSaveNow() {
        autoSaveJob?.cancel()
        viewModelScope.launch(NonCancellable) {
            performAutoSave()
        }
    }

    private suspend fun performAutoSave(markExported: Boolean = false) {
        autoSaveMutex.withLock {
            val state = _editorState.value
            val projectId = state.activeProjectId ?: return
            val working = state.workingBitmap ?: return
            if (working.isRecycled) return

            val editState = ProjectEditState(
                appliedCrops = state.appliedCrops,
                adjustments = state.adjustments,
                whiteBalance = state.whiteBalance,
                curves = state.curves,
                hsl = state.hsl,
                effects = state.effects,
                retouch = state.retouch,
                selectiveMasks = state.selectiveMasks,
                bgRemoval = state.bgRemoval,
                objectRemovals = state.objectRemovals,
                filterId = state.activeFilterId,
                filterIntensity = state.filterIntensity,
                strokes = state.strokes,
                textLayers = state.textLayers,
                stickerLayers = state.stickerLayers,
                frameConfig = state.frameConfig
            )

            val activeObjectRemovals = state.objectRemovals.filter { it.cropStepIndex >= state.appliedCrops.size }
            val updatedList = withContext(Dispatchers.IO + NonCancellable) {
                val scaled = ImageProcessor.scaleDownIfNeeded(working, 540)
                val previewComposite = ImageProcessor.renderFinalComposite(
                    context = appContext,
                    source = scaled,
                    adjustments = state.adjustments,
                    filterId = state.activeFilterId,
                    filterIntensity = state.filterIntensity,
                    strokes = state.strokes,
                    textLayers = state.textLayers,
                    stickerLayers = state.stickerLayers,
                    frameConfig = state.frameConfig,
                    addWatermark = false,
                    whiteBalance = state.whiteBalance,
                    curves = state.curves,
                    hsl = state.hsl,
                    effects = state.effects,
                    retouch = state.retouch,
                    selectiveMasks = state.selectiveMasks,
                    bgMask = cachedBgMask,
                    bgRemoval = state.bgRemoval,
                    objectRemovals = activeObjectRemovals
                )
                if (scaled !== working && !scaled.isRecycled) {
                    scaled.recycle()
                }
                val savedList = projectsStorage.saveProjectStateAndPreview(
                    projectId = projectId,
                    editState = editState,
                    renderedPreviewBitmap = previewComposite,
                    markExported = markExported
                )
                if (previewComposite !== working && previewComposite !== scaled && !previewComposite.isRecycled) {
                    previewComposite.recycle()
                }
                savedList
            }
            _projects.value = updatedList
            _editorState.update { it.copy(lastAutoSavedMillis = System.currentTimeMillis()) }
        }
    }

    private fun scheduleGradedPreviewRender(debounceMs: Long = 16L) {
        pixelRenderJob?.cancel()
        pixelRenderJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val state = _editorState.value
            val working = state.workingBitmap ?: return@launch
            val activeObjectRemovals = state.objectRemovals.filter { it.cropStepIndex >= state.appliedCrops.size }
            if (!PixelEffectsEngine.hasPixelWork(
                    curves = state.curves,
                    hsl = state.hsl,
                    effects = state.effects,
                    retouch = state.retouch,
                    selectiveMasks = state.selectiveMasks,
                    bgMask = cachedBgMask,
                    bgRemoval = state.bgRemoval,
                    objectRemovals = activeObjectRemovals
                )
            ) {
                _editorState.update { it.copy(gradedPreviewBitmap = null) }
                return@launch
            }
            val rendered = withContext(Dispatchers.Default) {
                PixelEffectsEngine.processPixelPipeline(
                    source = working,
                    curves = state.curves,
                    hsl = state.hsl,
                    effects = state.effects,
                    retouch = state.retouch,
                    selectiveMasks = state.selectiveMasks,
                    bgMask = cachedBgMask,
                    bgRemoval = state.bgRemoval,
                    objectRemovals = activeObjectRemovals
                )
            }
            _editorState.update { it.copy(gradedPreviewBitmap = rendered) }
        }
    }

    private fun currentSnapshot(): EditorDocumentSnapshot {
        val s = _editorState.value
        return EditorDocumentSnapshot(
            workingBitmap = s.workingBitmap,
            appliedCrops = s.appliedCrops,
            adjustments = s.adjustments,
            whiteBalance = s.whiteBalance,
            curves = s.curves,
            hsl = s.hsl,
            effects = s.effects,
            retouch = s.retouch,
            selectiveMasks = s.selectiveMasks,
            bgRemoval = s.bgRemoval,
            objectRemovals = s.objectRemovals,
            pendingObjectMaskStrokes = s.pendingObjectMaskStrokes,
            filterId = s.activeFilterId,
            filterIntensity = s.filterIntensity,
            strokes = s.strokes,
            textLayers = s.textLayers,
            stickerLayers = s.stickerLayers,
            frameConfig = s.frameConfig
        )
    }

    private fun resetHistoryTimeline(initialSnapshot: EditorDocumentSnapshot) {
        historyTimeline.clear()
        historyTimeline.add(
            EditorHistoryEntry(
                labelEs = "Original",
                labelEn = "Original",
                snapshot = initialSnapshot
            )
        )
        historyCursor = 0
        syncHistoryState()
    }

    private fun pushHistoryStep(labelEs: String, labelEn: String) {
        val current = currentSnapshot()
        if (historyCursor in historyTimeline.indices && historyTimeline[historyCursor].snapshot == current) {
            return
        }
        if (historyCursor < historyTimeline.lastIndex) {
            historyTimeline.subList(historyCursor + 1, historyTimeline.size).clear()
        }
        historyTimeline.add(
            EditorHistoryEntry(
                labelEs = labelEs,
                labelEn = labelEn,
                snapshot = current
            )
        )
        if (historyTimeline.size > 35) {
            historyTimeline.removeAt(0)
        }
        historyCursor = historyTimeline.lastIndex
        syncHistoryState()
    }

    private fun applySnapshot(snapshot: EditorDocumentSnapshot) {
        _editorState.update {
            it.copy(
                workingBitmap = snapshot.workingBitmap,
                appliedCrops = snapshot.appliedCrops,
                adjustments = snapshot.adjustments,
                whiteBalance = snapshot.whiteBalance,
                curves = snapshot.curves,
                hsl = snapshot.hsl,
                effects = snapshot.effects,
                retouch = snapshot.retouch,
                selectiveMasks = snapshot.selectiveMasks,
                selectedMaskId = if (snapshot.selectiveMasks.any { m -> m.id == it.selectedMaskId }) it.selectedMaskId
                                 else snapshot.selectiveMasks.firstOrNull()?.id,
                bgRemoval = snapshot.bgRemoval,
                objectRemovals = snapshot.objectRemovals,
                pendingObjectMaskStrokes = snapshot.pendingObjectMaskStrokes,
                activeFilterId = snapshot.filterId,
                filterIntensity = snapshot.filterIntensity,
                strokes = snapshot.strokes,
                textLayers = snapshot.textLayers,
                stickerLayers = snapshot.stickerLayers,
                frameConfig = snapshot.frameConfig,
                selectedTextId = null,
                selectedStickerId = null,
                isSamplingNeutral = false
            )
        }
        syncHistoryState()
        scheduleGradedPreviewRender(debounceMs = 0L)
        scheduleAutoSave()
    }

    private fun syncHistoryState() {
        _editorState.update {
            it.copy(
                historyEntries = historyTimeline.toList(),
                historyIndex = historyCursor,
                canUndo = historyCursor > 0,
                canRedo = historyCursor in 0 until historyTimeline.lastIndex
            )
        }
    }

    fun undo() {
        flushPendingContinuousEdit()
        if (historyCursor <= 0) return
        historyCursor--
        applySnapshot(historyTimeline[historyCursor].snapshot)
    }

    fun redo() {
        flushPendingContinuousEdit()
        if (historyCursor >= historyTimeline.lastIndex) return
        historyCursor++
        applySnapshot(historyTimeline[historyCursor].snapshot)
    }

    fun jumpToHistoryStep(index: Int) {
        flushPendingContinuousEdit()
        if (index !in historyTimeline.indices || index == historyCursor) return
        historyCursor = index
        applySnapshot(historyTimeline[index].snapshot)
    }

    fun resetAllEdits() {
        val orig = _editorState.value.originalBitmap ?: return
        _editorState.update {
            it.copy(
                workingBitmap = orig,
                gradedPreviewBitmap = null,
                appliedCrops = emptyList(),
                adjustments = AdjustmentsState(),
                whiteBalance = WhiteBalanceState(),
                isSamplingNeutral = false,
                curves = CurvesState(),
                hsl = HslState(),
                effects = EffectsState(),
                retouch = RetouchState(),
                selectiveMasks = emptyList(),
                selectedMaskId = null,
                bgRemoval = BackgroundRemovalState(),
                objectRemovals = emptyList(),
                pendingObjectMaskStrokes = emptyList(),
                isObjectBrushErasing = false,
                activeFilterId = "original",
                filterIntensity = 1f,
                cropAspect = CropAspectRatio.FREE,
                cropRect = CropRectNorm(),
                transform = TransformState(),
                strokes = emptyList(),
                textLayers = emptyList(),
                stickerLayers = emptyList(),
                frameConfig = FrameConfig(),
                selectedTextId = null,
                selectedStickerId = null,
                statusMessage = "Ediciones restablecidas"
            )
        }
        pushHistoryStep("Restablecer todo", "Reset all")
        regenerateFilterThumbnails(orig)
        scheduleAutoSave()
    }

    fun selectToolTab(tab: EditorToolTab) {
        flushPendingContinuousEdit()
        _editorState.update {
            it.copy(
                activeToolTab = tab,
                isSamplingNeutral = false,
                selectedTextId = if (tab == EditorToolTab.TEXT) it.selectedTextId else null,
                selectedStickerId = if (tab == EditorToolTab.STICKERS) it.selectedStickerId else null
            )
        }
        saveEditorSession(_editorState.value.activeProjectId, tab, _editorState.value.selectedAdjParam)
    }

    fun toggleCompareMode() {
        _editorState.update { it.copy(isComparing = !it.isComparing, isSamplingNeutral = false) }
    }

    fun updateSplitPosition(pos: Float) {
        _editorState.update { it.copy(splitPosition = pos.coerceIn(0.05f, 0.95f)) }
    }

    // --- History Continuous Helpers ---
    private fun flushPendingContinuousEdit() {
        val pending = pendingContinuousLabels
        pendingContinuousLabels = null
        if (pending != null) {
            pushHistoryStep(pending.first, pending.second)
        }
    }

    fun commitContinuousEdit() {
        val pending = pendingContinuousLabels ?: ("Ajuste fino" to "Fine adjustment")
        pendingContinuousLabels = null
        pushHistoryStep(pending.first, pending.second)
        scheduleAutoSave()
    }

    // --- Adjustments ---
    fun selectAdjustmentParam(param: AdjustmentParam) {
        _editorState.update { it.copy(selectedAdjParam = param) }
        saveEditorSession(_editorState.value.activeProjectId, _editorState.value.activeToolTab, param)
    }

    fun updateAdjustmentValue(param: AdjustmentParam, value: Float) {
        val en = when (param) {
            AdjustmentParam.EXPOSURE -> "Exposure"
            AdjustmentParam.BRIGHTNESS -> "Brightness"
            AdjustmentParam.CONTRAST -> "Contrast"
            AdjustmentParam.SATURATION -> "Saturation"
            AdjustmentParam.TEMPERATURE -> "Temperature"
            AdjustmentParam.TINT -> "Tint"
            AdjustmentParam.FADE -> "Fade"
            AdjustmentParam.VIGNETTE -> "Vignette"
        }
        pendingContinuousLabels = param.label to en
        _editorState.update { state ->
            val adj = state.adjustments
            val wb = state.whiteBalance
            when (param) {
                AdjustmentParam.EXPOSURE -> state.copy(adjustments = adj.copy(exposure = value))
                AdjustmentParam.BRIGHTNESS -> state.copy(adjustments = adj.copy(brightness = value))
                AdjustmentParam.CONTRAST -> state.copy(adjustments = adj.copy(contrast = value))
                AdjustmentParam.SATURATION -> state.copy(adjustments = adj.copy(saturation = value))
                AdjustmentParam.TEMPERATURE -> state.copy(
                    whiteBalance = wb.copy(temperature = value.coerceIn(-100f, 100f))
                )
                AdjustmentParam.TINT -> state.copy(
                    whiteBalance = wb.copy(tint = value.coerceIn(-100f, 100f))
                )
                AdjustmentParam.FADE -> state.copy(adjustments = adj.copy(fade = value))
                AdjustmentParam.VIGNETTE -> state.copy(adjustments = adj.copy(vignette = value))
            }
        }
    }

    fun resetCurrentAdjustmentParam() {
        val param = _editorState.value.selectedAdjParam
        _editorState.update { state ->
            val adj = state.adjustments
            val wb = state.whiteBalance
            when (param) {
                AdjustmentParam.EXPOSURE -> state.copy(adjustments = adj.copy(exposure = 0f))
                AdjustmentParam.BRIGHTNESS -> state.copy(adjustments = adj.copy(brightness = 0f))
                AdjustmentParam.CONTRAST -> state.copy(adjustments = adj.copy(contrast = 0f))
                AdjustmentParam.SATURATION -> state.copy(adjustments = adj.copy(saturation = 0f))
                AdjustmentParam.TEMPERATURE -> state.copy(
                    whiteBalance = wb.copy(
                        temperature = 0f,
                        neutralPoint = if (wb.tint == 0f) null else wb.neutralPoint
                    )
                )
                AdjustmentParam.TINT -> state.copy(
                    whiteBalance = wb.copy(
                        tint = 0f,
                        neutralPoint = if (wb.temperature == 0f) null else wb.neutralPoint
                    )
                )
                AdjustmentParam.FADE -> state.copy(adjustments = adj.copy(fade = 0f))
                AdjustmentParam.VIGNETTE -> state.copy(adjustments = adj.copy(vignette = 0f))
            }
        }
        pushHistoryStep("Restablecer ${param.label}", "Reset ${param.name.lowercase()}")
        scheduleAutoSave()
    }

    fun resetAllAdjustments() {
        val current = _editorState.value
        if (!current.adjustments.hasChanges && !current.whiteBalance.hasChanges && !current.isSamplingNeutral) {
            return
        }
        pendingContinuousLabels = null
        _editorState.update {
            it.copy(
                adjustments = AdjustmentsState(),
                whiteBalance = WhiteBalanceState(),
                isSamplingNeutral = false,
                statusMessage = if (appLanguage.value == "en") "Adjustments reset" else "Ajustes restablecidos"
            )
        }
        pushHistoryStep("Restablecer ajustes", "Reset adjustments")
        scheduleAutoSave()
    }

    // --- White Balance ---
    fun updateWhiteBalance(temperature: Float = _editorState.value.whiteBalance.temperature, tint: Float = _editorState.value.whiteBalance.tint) {
        pendingContinuousLabels = "Balance de blancos" to "White balance"
        _editorState.update {
            it.copy(
                whiteBalance = it.whiteBalance.copy(
                    temperature = temperature.coerceIn(-100f, 100f),
                    tint = tint.coerceIn(-100f, 100f)
                )
            )
        }
    }

    fun resetWhiteBalance() {
        _editorState.update { it.copy(whiteBalance = WhiteBalanceState(), isSamplingNeutral = false) }
        pushHistoryStep("Restablecer B. Blancos", "Reset White Balance")
        scheduleAutoSave()
    }

    fun toggleNeutralPicker() {
        _editorState.update { it.copy(isSamplingNeutral = !it.isSamplingNeutral) }
    }

    fun pickNeutralAt(normPoint: NormPoint) {
        val bmp = _editorState.value.gradedPreviewBitmap ?: _editorState.value.workingBitmap ?: return
        viewModelScope.launch {
            val (temp, tint) = withContext(Dispatchers.Default) {
                PixelEffectsEngine.sampleNeutralWhiteBalance(bmp, normPoint)
            }
            _editorState.update { state ->
                val nextParam = if (state.selectedAdjParam == AdjustmentParam.TINT) {
                    AdjustmentParam.TINT
                } else {
                    AdjustmentParam.TEMPERATURE
                }
                state.copy(
                    whiteBalance = WhiteBalanceState(
                        temperature = temp,
                        tint = tint,
                        neutralPoint = normPoint
                    ),
                    selectedAdjParam = nextParam,
                    isSamplingNeutral = false,
                    statusMessage = "Punto neutro aplicado"
                )
            }
            pushHistoryStep("Selector neutro", "Neutral eyedropper")
            scheduleAutoSave()
        }
    }

    // --- Curves ---
    fun selectCurveChannel(channel: CurveChannel) {
        _editorState.update { it.copy(selectedCurveChannel = channel) }
    }

    fun updateCurvePoints(channel: CurveChannel, points: List<CurvePoint>) {
        pendingContinuousLabels = "Curva ${channel.label}" to "${channel.name} curve"
        _editorState.update { it.copy(curves = it.curves.withPoints(channel, points)) }
        scheduleGradedPreviewRender()
    }

    fun updateCurvesTonal(
        shadows: Float = _editorState.value.curves.shadows,
        midtones: Float = _editorState.value.curves.midtones,
        highlights: Float = _editorState.value.curves.highlights
    ) {
        pendingContinuousLabels = "Curvas tonales" to "Tonal curves"
        _editorState.update {
            it.copy(
                curves = it.curves.copy(
                    shadows = shadows.coerceIn(-100f, 100f),
                    midtones = midtones.coerceIn(-100f, 100f),
                    highlights = highlights.coerceIn(-100f, 100f)
                )
            )
        }
        scheduleGradedPreviewRender()
    }

    fun resetCurveChannel(channel: CurveChannel? = null) {
        val target = channel ?: _editorState.value.selectedCurveChannel
        _editorState.update { state ->
            val next = if (channel == null && _editorState.value.selectedCurveChannel == CurveChannel.RGB) {
                CurvesState()
            } else {
                state.curves.withPoints(target, defaultCurvePoints())
            }
            state.copy(curves = next)
        }
        pushHistoryStep("Restablecer curva ${target.label}", "Reset ${target.name} curve")
        scheduleGradedPreviewRender(0L)
        scheduleAutoSave()
    }

    // --- HSL ---
    fun selectHslChannel(channel: HslChannel) {
        _editorState.update { it.copy(selectedHslChannel = channel) }
    }

    fun updateHslChannel(
        channel: HslChannel,
        hue: Float? = null,
        saturation: Float? = null,
        luminance: Float? = null
    ) {
        pendingContinuousLabels = "HSL ${channel.labelEs}" to "HSL ${channel.labelEn}"
        _editorState.update { state ->
            val cur = state.hsl.get(channel)
            val updated = cur.copy(
                hue = (hue ?: cur.hue).coerceIn(-100f, 100f),
                saturation = (saturation ?: cur.saturation).coerceIn(-100f, 100f),
                luminance = (luminance ?: cur.luminance).coerceIn(-100f, 100f)
            )
            state.copy(hsl = state.hsl.withChannel(channel, updated))
        }
        scheduleGradedPreviewRender()
    }

    fun resetHslChannel(channel: HslChannel = _editorState.value.selectedHslChannel) {
        _editorState.update { state ->
            state.copy(hsl = state.hsl.withChannel(channel, HslAdjustment()))
        }
        pushHistoryStep("Restablecer HSL ${channel.labelEs}", "Reset HSL ${channel.labelEn}")
        scheduleGradedPreviewRender(0L)
        scheduleAutoSave()
    }

    // --- Effects ---
    fun updateEffects(
        blur: Float = _editorState.value.effects.blur,
        vignette: Float = _editorState.value.effects.vignette,
        grain: Float = _editorState.value.effects.grain,
        sharpness: Float = _editorState.value.effects.sharpness,
        lightLeakStyle: LightLeakStyle = _editorState.value.effects.lightLeakStyle,
        lightLeakIntensity: Float = _editorState.value.effects.lightLeakIntensity,
        discreteCommit: Boolean = false
    ) {
        val next = EffectsState(
            blur = blur.coerceIn(0f, 100f),
            vignette = vignette.coerceIn(0f, 100f),
            grain = grain.coerceIn(0f, 100f),
            sharpness = sharpness.coerceIn(0f, 100f),
            lightLeakStyle = lightLeakStyle,
            lightLeakIntensity = lightLeakIntensity.coerceIn(0f, 100f)
        )
        pendingContinuousLabels = "Efectos" to "Effects"
        _editorState.update { it.copy(effects = next) }
        scheduleGradedPreviewRender()
        if (discreteCommit) {
            pendingContinuousLabels = null
            pushHistoryStep("Iluminación: ${lightLeakStyle.labelEs}", "Light leak: ${lightLeakStyle.labelEn}")
            scheduleAutoSave()
        }
    }

    // --- Retouch ---
    fun updateRetouch(
        skinSmooth: Float = _editorState.value.retouch.skinSmooth,
        clarity: Float = _editorState.value.retouch.clarity,
        shadowLift: Float = _editorState.value.retouch.shadowLift,
        highlightRecover: Float = _editorState.value.retouch.highlightRecover
    ) {
        pendingContinuousLabels = "Retoque" to "Retouch"
        _editorState.update {
            it.copy(
                retouch = RetouchState(
                    skinSmooth = skinSmooth.coerceIn(0f, 100f),
                    clarity = clarity.coerceIn(0f, 100f),
                    shadowLift = shadowLift.coerceIn(0f, 100f),
                    highlightRecover = highlightRecover.coerceIn(0f, 100f)
                )
            )
        }
        scheduleGradedPreviewRender()
    }

    fun resetRetouch() {
        _editorState.update { it.copy(retouch = RetouchState()) }
        pushHistoryStep("Restablecer retoque", "Reset retouch")
        scheduleGradedPreviewRender(0L)
        scheduleAutoSave()
    }

    // --- Selective Masks ---
    fun addSelectiveMask(type: MaskType) {
        val existingCount = _editorState.value.selectiveMasks.size + 1
        val layer = SelectiveMaskLayer(
            name = "${type.labelEs} $existingCount",
            type = type
        )
        _editorState.update {
            it.copy(
                selectiveMasks = it.selectiveMasks + layer,
                selectedMaskId = layer.id,
                isMaskBrushErasing = false,
                showMaskOverlay = true
            )
        }
        pushHistoryStep("Nueva máscara ${type.labelEs}", "New ${type.labelEn} mask")
        scheduleGradedPreviewRender(0L)
        scheduleAutoSave()
    }

    fun selectMask(maskId: String?) {
        _editorState.update { it.copy(selectedMaskId = maskId, isMaskBrushErasing = false) }
    }

    fun toggleMaskBrushEraser() {
        _editorState.update { it.copy(isMaskBrushErasing = !it.isMaskBrushErasing) }
    }

    fun toggleMaskOverlay() {
        _editorState.update { it.copy(showMaskOverlay = !it.showMaskOverlay) }
    }

    fun updateSelectedMask(discreteCommit: Boolean = false, transform: (SelectiveMaskLayer) -> SelectiveMaskLayer) {
        val targetId = _editorState.value.selectedMaskId ?: return
        if (!discreteCommit) {
            pendingContinuousLabels = "Máscara selectiva" to "Selective mask"
        }
        _editorState.update { state ->
            state.copy(
                selectiveMasks = state.selectiveMasks.map { m ->
                    if (m.id == targetId) transform(m) else m
                }
            )
        }
        scheduleGradedPreviewRender()
        if (discreteCommit) {
            pushHistoryStep("Máscara selectiva", "Selective mask")
            scheduleAutoSave()
        }
    }

    fun addMaskBrushStroke(points: List<NormPoint>) {
        if (points.size < 2) return
        val state = _editorState.value
        val targetId = state.selectedMaskId ?: return
        val mask = state.selectiveMasks.firstOrNull { it.id == targetId } ?: return
        val stroke = MaskBrushStroke(
            points = points,
            sizeNorm = mask.brushSizeNorm,
            isEraser = state.isMaskBrushErasing
        )
        _editorState.update { s ->
            s.copy(
                selectiveMasks = s.selectiveMasks.map { m ->
                    if (m.id == targetId) m.copy(brushStrokes = m.brushStrokes + stroke) else m
                }
            )
        }
        pushHistoryStep("Trazo de máscara", "Mask brush stroke")
        scheduleGradedPreviewRender(0L)
        scheduleAutoSave()
    }

    fun deleteSelectedMask() {
        val targetId = _editorState.value.selectedMaskId ?: return
        _editorState.update { state ->
            val remaining = state.selectiveMasks.filterNot { it.id == targetId }
            state.copy(
                selectiveMasks = remaining,
                selectedMaskId = remaining.firstOrNull()?.id
            )
        }
        pushHistoryStep("Eliminar máscara", "Delete mask")
        scheduleGradedPreviewRender(0L)
        scheduleAutoSave()
    }

    // --- Remove Background (ML Kit Subject Segmentation) ---
    fun removeBackgroundWithMlKit() {
        val state = _editorState.value
        val working = state.workingBitmap ?: return
        val existingMask = cachedBgMask
        if (existingMask != null) {
            _editorState.update {
                it.copy(
                    bgRemoval = it.bgRemoval.copy(enabled = true),
                    hasBgMask = true
                )
            }
            pushHistoryStep("Quitar fondo", "Remove background")
            scheduleGradedPreviewRender(0L)
            scheduleAutoSave()
            return
        }

        viewModelScope.launch {
            _editorState.update { it.copy(isRemovingBackground = true, statusMessage = null) }
            val result = runCatching {
                BackgroundRemover.segmentSubject(working, maxAnalysisDim = 1024)
            }
            result.onSuccess { mask ->
                cachedBgMask = mask
                state.activeProjectId?.let { pid ->
                    withContext(Dispatchers.IO) {
                        projectsStorage.saveBgMask(pid, mask)
                    }
                }
                _editorState.update {
                    it.copy(
                        isRemovingBackground = false,
                        hasBgMask = true,
                        bgRemoval = it.bgRemoval.copy(enabled = true),
                        statusMessage = "Fondo eliminado con ML Kit"
                    )
                }
                pushHistoryStep("Quitar fondo (ML Kit)", "Remove BG (ML Kit)")
                scheduleGradedPreviewRender(0L)
                scheduleAutoSave()
            }.onFailure { err ->
                _editorState.update {
                    it.copy(
                        isRemovingBackground = false,
                        statusMessage = err.message ?: "No se pudo separar el sujeto"
                    )
                }
            }
        }
    }

    fun restoreBackground() {
        _editorState.update {
            it.copy(bgRemoval = it.bgRemoval.copy(enabled = false))
        }
        pushHistoryStep("Restaurar fondo", "Restore background")
        scheduleGradedPreviewRender(0L)
        scheduleAutoSave()
    }

    fun resegmentBackground() {
        cachedBgMask = null
        _editorState.value.activeProjectId?.let { pid ->
            viewModelScope.launch(Dispatchers.IO) { projectsStorage.deleteBgMask(pid) }
        }
        _editorState.update { it.copy(hasBgMask = false) }
        removeBackgroundWithMlKit()
    }

    fun updateBgRemovalParams(
        threshold: Float = _editorState.value.bgRemoval.threshold,
        feather: Float = _editorState.value.bgRemoval.feather
    ) {
        pendingContinuousLabels = "Refinar recorte de fondo" to "Refine BG cutout"
        _editorState.update {
            it.copy(
                bgRemoval = it.bgRemoval.copy(
                    threshold = threshold.coerceIn(0.15f, 0.85f),
                    feather = feather.coerceIn(0f, 100f)
                )
            )
        }
        scheduleGradedPreviewRender()
    }

    // --- Object Removal (Local Hybrid Inpainting) ---
    fun setObjectRemovalMode(enabled: Boolean) {
        _editorState.update {
            it.copy(
                isObjectRemovalMode = enabled,
                isObjectBrushErasing = if (enabled) it.isObjectBrushErasing else false
            )
        }
    }

    fun setObjectBrushSizeNorm(sizeNorm: Float) {
        _editorState.update { it.copy(objectBrushSizeNorm = sizeNorm.coerceIn(0.015f, 0.14f)) }
    }

    fun setObjectBrushErasing(erasing: Boolean) {
        _editorState.update { it.copy(isObjectBrushErasing = erasing) }
    }

    fun addObjectMaskStroke(points: List<NormPoint>) {
        if (points.isEmpty()) return
        val state = _editorState.value
        val stroke = ObjectMaskStroke(
            points = points,
            sizeNorm = state.objectBrushSizeNorm,
            isEraser = state.isObjectBrushErasing
        )
        _editorState.update {
            it.copy(pendingObjectMaskStrokes = it.pendingObjectMaskStrokes + stroke)
        }
        val labelEs = if (state.isObjectBrushErasing) "Borrar selección de objeto" else "Seleccionar objeto"
        val labelEn = if (state.isObjectBrushErasing) "Erase object mask" else "Select object"
        pushHistoryStep(labelEs, labelEn)
    }

    fun clearPendingObjectMask() {
        if (_editorState.value.pendingObjectMaskStrokes.isEmpty()) return
        _editorState.update {
            it.copy(pendingObjectMaskStrokes = emptyList(), isObjectBrushErasing = false)
        }
        pushHistoryStep("Limpiar selección", "Clear object mask")
    }

    fun applyObjectRemoval() {
        val state = _editorState.value
        val working = state.workingBitmap ?: return
        val pending = state.pendingObjectMaskStrokes
        if (!ObjectInpainter.hasPositiveStrokes(pending)) {
            _editorState.update {
                it.copy(
                    statusMessage = if (appLanguage.value == "en") {
                        "Paint over the object you want to remove first"
                    } else {
                        "Pinta primero sobre el objeto que deseas eliminar"
                    }
                )
            }
            return
        }

        val newOp = ObjectRemovalOperation(
            strokes = pending,
            feather = 30f,
            cropStepIndex = state.appliedCrops.size
        )
        val activeOps = state.objectRemovals.filter { it.cropStepIndex >= state.appliedCrops.size } + newOp

        viewModelScope.launch {
            _editorState.update { it.copy(isRemovingObject = true, statusMessage = null) }
            try {
                withContext(Dispatchers.Default) {
                    ObjectInpainter.inpaintToPixels(working, activeOps)
                }
                _editorState.update {
                    it.copy(
                        objectRemovals = it.objectRemovals + newOp,
                        pendingObjectMaskStrokes = emptyList(),
                        isObjectBrushErasing = false,
                        isRemovingObject = false,
                        statusMessage = if (appLanguage.value == "en") {
                            "Object removed locally"
                        } else {
                            "Objeto eliminado con reconstrucción local"
                        }
                    )
                }
                pushHistoryStep("Eliminar objeto", "Remove object")
                scheduleGradedPreviewRender(0L)
                scheduleAutoSave()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _editorState.update {
                    it.copy(
                        isRemovingObject = false,
                        statusMessage = e.message ?: if (appLanguage.value == "en") {
                            "Could not remove the selected object"
                        } else {
                            "No se pudo procesar la eliminación del objeto"
                        }
                    )
                }
            }
        }
    }

    fun restoreLastObjectRemoval() {
        val state = _editorState.value
        if (state.objectRemovals.isEmpty()) return
        val removed = state.objectRemovals.last()
        val remaining = state.objectRemovals.dropLast(1)
        if (removed.cropStepIndex < state.appliedCrops.size && state.originalBitmap != null) {
            val orig = state.originalBitmap
            viewModelScope.launch {
                _editorState.update { it.copy(isRemovingObject = true) }
                val (rebuiltWorking, _) = withContext(Dispatchers.Default) {
                    ImageProcessor.applyCropsWithObjectRemovals(orig, state.appliedCrops, remaining)
                }
                _editorState.update {
                    it.copy(
                        workingBitmap = rebuiltWorking,
                        objectRemovals = remaining,
                        isRemovingObject = false,
                        statusMessage = if (appLanguage.value == "en") "Object restored" else "Objeto restaurado"
                    )
                }
                pushHistoryStep("Restaurar objeto", "Restore object")
                scheduleGradedPreviewRender(0L)
                scheduleAutoSave()
            }
        } else {
            _editorState.update {
                it.copy(
                    objectRemovals = remaining,
                    statusMessage = if (appLanguage.value == "en") "Object restored" else "Objeto restaurado"
                )
            }
            pushHistoryStep("Restaurar objeto", "Restore object")
            scheduleGradedPreviewRender(0L)
            scheduleAutoSave()
        }
    }

    // --- Filters ---
    fun selectFilter(filterId: String) {
        if (_editorState.value.activeFilterId == filterId) return
        val filterName = PresetsCatalog.findFilter(filterId).name
        _editorState.update {
            it.copy(
                activeFilterId = filterId,
                filterIntensity = if (filterId == "original") 1f else 0.9f
            )
        }
        pushHistoryStep("Filtro: $filterName", "Filter: $filterName")
        scheduleAutoSave()
    }

    fun updateFilterIntensity(intensity: Float) {
        pendingContinuousLabels = "Intensidad de filtro" to "Filter intensity"
        _editorState.update { it.copy(filterIntensity = intensity.coerceIn(0f, 1f)) }
    }

    // --- Crop & Transform ---
    fun selectCropAspect(aspect: CropAspectRatio) {
        val bmp = _editorState.value.workingBitmap ?: return
        val ratio = aspect.ratio
        if (ratio == null) {
            _editorState.update { it.copy(cropAspect = aspect, cropRect = CropRectNorm()) }
            return
        }
        val imgAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
        val newRect = if (imgAspect > ratio) {
            val targetNormW = (ratio / imgAspect).coerceIn(0.1f, 1f)
            val margin = (1f - targetNormW) / 2f
            CropRectNorm(left = margin, top = 0f, right = 1f - margin, bottom = 1f)
        } else {
            val targetNormH = (imgAspect / ratio).coerceIn(0.1f, 1f)
            val margin = (1f - targetNormH) / 2f
            CropRectNorm(left = 0f, top = margin, right = 1f, bottom = 1f - margin)
        }
        _editorState.update { it.copy(cropAspect = aspect, cropRect = newRect) }
    }

    fun updateCropRect(rect: CropRectNorm) {
        _editorState.update { it.copy(cropRect = rect) }
    }

    fun rotate90(clockwise: Boolean = true) {
        _editorState.update { state ->
            val delta = if (clockwise) 90 else 270
            val nextRot = (state.transform.rotationQuarterTurns + delta) % 360
            state.copy(transform = state.transform.copy(rotationQuarterTurns = nextRot))
        }
    }

    fun updateStraighten(degrees: Float) {
        _editorState.update {
            it.copy(transform = it.transform.copy(straightenDegrees = degrees.coerceIn(-45f, 45f)))
        }
    }

    fun toggleFlipHorizontal() {
        _editorState.update {
            it.copy(transform = it.transform.copy(flipHorizontal = !it.transform.flipHorizontal))
        }
    }

    fun toggleFlipVertical() {
        _editorState.update {
            it.copy(transform = it.transform.copy(flipVertical = !it.transform.flipVertical))
        }
    }

    fun resetCropAndTransform() {
        _editorState.update {
            it.copy(
                cropAspect = CropAspectRatio.FREE,
                cropRect = CropRectNorm(),
                transform = TransformState()
            )
        }
    }

    fun applyCropAndTransform() {
        val state = _editorState.value
        val src = state.workingBitmap ?: return
        val hasCropOrTransform = !state.cropRect.isFull ||
            state.transform.rotationQuarterTurns != 0 ||
            state.transform.straightenDegrees != 0f ||
            state.transform.flipHorizontal ||
            state.transform.flipVertical
        if (!hasCropOrTransform) return

        val step = AppliedCropStep(cropRect = state.cropRect, transform = state.transform)
        val preCropRemovals = state.objectRemovals.filter { it.cropStepIndex == state.appliedCrops.size }
        viewModelScope.launch {
            _editorState.update { it.copy(isBusy = true) }
            val result = withContext(Dispatchers.Default) {
                val baseForCrop = if (preCropRemovals.isNotEmpty()) {
                    ObjectInpainter.inpaintBitmap(src, preCropRemovals)
                } else src
                val cropped = ImageProcessor.applyCropAndTransform(baseForCrop, state.cropRect, state.transform)
                if (baseForCrop !== src && !baseForCrop.isRecycled) {
                    baseForCrop.recycle()
                }
                cropped
            }
            cachedBgMask = null
            _editorState.update {
                it.copy(
                    workingBitmap = result,
                    appliedCrops = it.appliedCrops + step,
                    pendingObjectMaskStrokes = emptyList(),
                    bgRemoval = it.bgRemoval.copy(enabled = false),
                    hasBgMask = false,
                    cropAspect = CropAspectRatio.FREE,
                    cropRect = CropRectNorm(),
                    transform = TransformState(),
                    isBusy = false,
                    statusMessage = "Recorte aplicado"
                )
            }
            pushHistoryStep("Recorte y transformación", "Crop & transform")
            scheduleGradedPreviewRender(0L)
            regenerateFilterThumbnails(result)
            scheduleAutoSave()
        }
    }

    private fun regenerateFilterThumbnails(bitmap: Bitmap) {
        viewModelScope.launch {
            val thumbs = withContext(Dispatchers.Default) {
                PresetsCatalog.filters.associate { filter ->
                    filter.id to ImageProcessor.renderFilterThumbnail(bitmap, filter.id, 140)
                }
            }
            _editorState.update { it.copy(filterThumbnails = thumbs) }
        }
    }

    // --- Brush / Draw ---
    fun setBrushType(type: BrushType) {
        _editorState.update { it.copy(activeBrushType = type) }
    }

    fun setBrushColor(colorArgb: Long) {
        _editorState.update { it.copy(activeBrushColor = colorArgb) }
    }

    fun setBrushSizeNorm(sizeNorm: Float) {
        _editorState.update { it.copy(activeBrushSizeNorm = sizeNorm.coerceIn(0.005f, 0.06f)) }
    }

    fun setBrushOpacity(opacity: Float) {
        _editorState.update { it.copy(activeBrushOpacity = opacity.coerceIn(0.15f, 1f)) }
    }

    fun addDrawStroke(stroke: DrawStroke) {
        if (stroke.points.size < 2) return
        _editorState.update { it.copy(strokes = it.strokes + stroke) }
        pushHistoryStep("Trazo de pincel", "Brush stroke")
        scheduleAutoSave()
    }

    fun clearAllStrokes() {
        if (_editorState.value.strokes.isEmpty()) return
        _editorState.update { it.copy(strokes = emptyList()) }
        pushHistoryStep("Limpiar trazos", "Clear strokes")
        scheduleAutoSave()
    }

    // --- Text Layers ---
    fun addTextLayer(
        text: String,
        colorArgb: Long,
        backgroundArgb: Long?,
        fontStyle: TextFontStyle
    ) {
        if (text.isBlank()) return
        val layer = TextLayer(
            text = text.trim(),
            colorArgb = colorArgb,
            backgroundArgb = backgroundArgb,
            fontStyle = fontStyle
        )
        _editorState.update {
            it.copy(
                textLayers = it.textLayers + layer,
                selectedTextId = layer.id
            )
        }
        pushHistoryStep("Añadir texto", "Add text")
        scheduleAutoSave()
    }

    fun selectTextLayer(id: String?) {
        _editorState.update { it.copy(selectedTextId = id, selectedStickerId = null) }
    }

    fun updateTextLayerTransform(id: String, dxNorm: Float, dyNorm: Float, scaleDelta: Float, rotationDelta: Float) {
        pendingContinuousLabels = "Mover texto" to "Transform text"
        _editorState.update { state ->
            val updated = state.textLayers.map { layer ->
                if (layer.id == id) {
                    layer.copy(
                        xNorm = (layer.xNorm + dxNorm).coerceIn(0.05f, 0.95f),
                        yNorm = (layer.yNorm + dyNorm).coerceIn(0.05f, 0.95f),
                        scale = (layer.scale * scaleDelta).coerceIn(0.4f, 3.5f),
                        rotationDeg = layer.rotationDeg + rotationDelta
                    )
                } else layer
            }
            state.copy(textLayers = updated)
        }
    }

    fun updateTextLayerStyle(
        id: String,
        text: String,
        colorArgb: Long,
        backgroundArgb: Long?,
        fontStyle: TextFontStyle
    ) {
        _editorState.update { state ->
            state.copy(
                textLayers = state.textLayers.map {
                    if (it.id == id) {
                        it.copy(
                            text = text.trim(),
                            colorArgb = colorArgb,
                            backgroundArgb = backgroundArgb,
                            fontStyle = fontStyle
                        )
                    } else it
                }
            )
        }
        pushHistoryStep("Editar texto", "Edit text")
        scheduleAutoSave()
    }

    fun deleteTextLayer(id: String) {
        _editorState.update { state ->
            state.copy(
                textLayers = state.textLayers.filterNot { it.id == id },
                selectedTextId = if (state.selectedTextId == id) null else state.selectedTextId
            )
        }
        pushHistoryStep("Eliminar texto", "Delete text")
        scheduleAutoSave()
    }

    // --- Sticker Layers ---
    fun addStickerLayer(kind: StickerKind, colorArgb: Long) {
        val layer = StickerLayer(
            kind = kind,
            colorArgb = colorArgb
        )
        _editorState.update {
            it.copy(
                stickerLayers = it.stickerLayers + layer,
                selectedStickerId = layer.id
            )
        }
        pushHistoryStep("Sticker: ${kind.label}", "Sticker: ${kind.label}")
        scheduleAutoSave()
    }

    fun selectStickerLayer(id: String?) {
        _editorState.update { it.copy(selectedStickerId = id, selectedTextId = null) }
    }

    fun updateStickerTransform(id: String, dxNorm: Float, dyNorm: Float, scaleDelta: Float, rotationDelta: Float) {
        pendingContinuousLabels = "Mover sticker" to "Transform sticker"
        _editorState.update { state ->
            val updated = state.stickerLayers.map { layer ->
                if (layer.id == id) {
                    layer.copy(
                        xNorm = (layer.xNorm + dxNorm).coerceIn(0.05f, 0.95f),
                        yNorm = (layer.yNorm + dyNorm).coerceIn(0.05f, 0.95f),
                        scale = (layer.scale * scaleDelta).coerceIn(0.4f, 3.5f),
                        rotationDeg = layer.rotationDeg + rotationDelta
                    )
                } else layer
            }
            state.copy(stickerLayers = updated)
        }
    }

    fun deleteStickerLayer(id: String) {
        _editorState.update { state ->
            state.copy(
                stickerLayers = state.stickerLayers.filterNot { it.id == id },
                selectedStickerId = if (state.selectedStickerId == id) null else state.selectedStickerId
            )
        }
        pushHistoryStep("Eliminar sticker", "Delete sticker")
        scheduleAutoSave()
    }

    // --- Frames ---
    fun selectFrameStyle(style: FrameStyle) {
        _editorState.update {
            it.copy(frameConfig = it.frameConfig.copy(style = style))
        }
        pushHistoryStep("Marco: ${style.label}", "Frame: ${style.label}")
        scheduleAutoSave()
    }

    fun updateFrameThickness(thicknessNorm: Float) {
        pendingContinuousLabels = "Grosor de marco" to "Frame width"
        _editorState.update {
            it.copy(frameConfig = it.frameConfig.copy(thicknessNorm = thicknessNorm.coerceIn(0.02f, 0.14f)))
        }
    }

    fun updateFrameColor(colorArgb: Long) {
        _editorState.update {
            it.copy(frameConfig = it.frameConfig.copy(colorArgb = colorArgb))
        }
        pushHistoryStep("Color de marco", "Frame color")
        scheduleAutoSave()
    }

    // --- Save Current Look as Custom Preset ---
    fun saveCurrentLookAsPreset(name: String) {
        val state = _editorState.value
        val recipe = PresetRecipe(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Mi Preset" },
            subtitle = "Filtro ${PresetsCatalog.findFilter(state.activeFilterId).name} • Personalizado",
            category = FilterCategory.CUSTOM,
            filterId = state.activeFilterId,
            filterIntensity = state.filterIntensity,
            adjustments = state.adjustments,
            isCustom = true
        )
        viewModelScope.launch {
            repository.saveCustomPreset(recipe)
            _editorState.update { it.copy(statusMessage = "Preset '${recipe.name}' guardado") }
        }
    }

    fun deleteCustomPreset(presetId: String) {
        viewModelScope.launch {
            repository.deleteCustomPreset(presetId)
        }
    }

    // --- Presets Lab Screen ---
    fun selectPresetCategory(category: FilterCategory) {
        _presetsState.update { it.copy(selectedCategory = category) }
    }

    fun selectPresetRecipe(recipeId: String) {
        _presetsState.update { it.copy(selectedRecipeId = recipeId) }
    }

    fun setPresetsPreviewFromSample(sample: SamplePhoto) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                ImageProcessor.decodeDrawableBitmap(appContext, sample.drawableRes, 900)
            }
            if (bmp != null) {
                _presetsState.update {
                    it.copy(
                        previewBitmap = bmp,
                        previewTitle = sample.title,
                        selectedSampleId = sample.id,
                        previewUri = null
                    )
                }
            }
        }
    }

    fun setPresetsPreviewFromUri(uri: Uri) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                ImageProcessor.decodeUriBitmap(appContext, uri, 900)
            }
            if (bmp != null) {
                _presetsState.update {
                    it.copy(
                        previewBitmap = bmp,
                        previewTitle = "Foto propia",
                        selectedSampleId = null,
                        previewUri = uri
                    )
                }
            }
        }
    }

    fun openPresetsPreviewInEditor(recipe: PresetRecipe, onOpened: () -> Unit) {
        val ps = _presetsState.value
        viewModelScope.launch {
            val fullBmp = withContext(Dispatchers.IO) {
                when {
                    ps.previewUri != null -> ImageProcessor.decodeUriBitmap(appContext, ps.previewUri, 1600)
                    ps.selectedSampleId != null -> {
                        val sample = PresetsCatalog.samplePhotos.firstOrNull { it.id == ps.selectedSampleId }
                            ?: PresetsCatalog.samplePhotos.first()
                        ImageProcessor.decodeDrawableBitmap(appContext, sample.drawableRes, 1600)
                    }
                    else -> ps.previewBitmap ?: ImageProcessor.decodeDrawableBitmap(
                        appContext,
                        PresetsCatalog.samplePhotos.first().drawableRes,
                        1600
                    )
                }
            }
            if (fullBmp != null) {
                openOrCreateProjectForBitmap(
                    suggestedName = "${ps.previewTitle} (${recipe.name})",
                    bitmap = fullBmp,
                    initialTab = EditorToolTab.FILTERS,
                    initialRecipe = recipe
                )
                onOpened()
            }
        }
    }

    // --- Project Management Actions (Long Press Menu) ---
    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                projectsStorage.renameProject(projectId, newName)
            }
            _projects.value = updated
            if (_editorState.value.activeProjectId == projectId) {
                _editorState.update { it.copy(projectTitle = newName.trim()) }
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                projectsStorage.deleteProject(projectId)
            }
            _projects.value = updated
            if (_editorState.value.activeProjectId == projectId) {
                _editorState.update { it.copy(activeProjectId = null) }
                saveEditorSession(null)
            }
        }
    }

    fun prepareExportForProject(project: BolpikProject, onReady: () -> Unit) {
        viewModelScope.launch {
            val editState = withContext(Dispatchers.IO) { projectsStorage.loadEditState(project.id) }
            val desiredFormat = if (editState.bgRemoval.enabled) ExportFormat.PNG else _exportState.value.format
            _exportState.update {
                it.copy(
                    targetProjectId = project.id,
                    targetProjectName = project.name,
                    format = desiredFormat,
                    isExporting = true,
                    savedItem = null
                )
            }
            val rendered = renderProjectComposite(project, addWatermark = _exportState.value.addWatermark)
            if (rendered != null) {
                val size = withContext(Dispatchers.Default) {
                    ImageProcessor.estimateSizeBytes(rendered, _exportState.value.format, _exportState.value.quality)
                }
                _exportState.update {
                    it.copy(
                        previewBitmap = rendered,
                        estimatedSizeBytes = size,
                        isExporting = false
                    )
                }
                onReady()
            } else {
                _exportState.update { it.copy(isExporting = false) }
            }
        }
    }

    suspend fun createShareUriForProject(project: BolpikProject): Uri? {
        val editState = withContext(Dispatchers.IO) { projectsStorage.loadEditState(project.id) }
        val format = if (editState.bgRemoval.enabled) ExportFormat.PNG else ExportFormat.JPEG
        val rendered = renderProjectComposite(project, addWatermark = false) ?: return null
        return withContext(Dispatchers.IO) {
            ImageProcessor.createShareUri(appContext, rendered, format, 94)
        }
    }

    private suspend fun renderProjectComposite(project: BolpikProject, addWatermark: Boolean): Bitmap? {
        return withContext(Dispatchers.Default) {
            val orig = projectsStorage.loadOriginalBitmap(project) ?: return@withContext null
            val editState = projectsStorage.loadEditState(project.id)
            val mask = projectsStorage.loadBgMask(project.id)
            val (working, remainingRemovals) = ImageProcessor.applyCropsWithObjectRemovals(
                source = orig,
                appliedCrops = editState.appliedCrops,
                objectRemovals = editState.objectRemovals
            )
            val composite = ImageProcessor.renderFinalComposite(
                context = appContext,
                source = working,
                adjustments = editState.adjustments,
                filterId = editState.filterId,
                filterIntensity = editState.filterIntensity,
                strokes = editState.strokes,
                textLayers = editState.textLayers,
                stickerLayers = editState.stickerLayers,
                frameConfig = editState.frameConfig,
                addWatermark = addWatermark,
                whiteBalance = editState.whiteBalance,
                curves = editState.curves,
                hsl = editState.hsl,
                effects = editState.effects,
                retouch = editState.retouch,
                selectiveMasks = editState.selectiveMasks,
                bgMask = mask,
                bgRemoval = editState.bgRemoval,
                objectRemovals = remainingRemovals
            )
            if (working !== orig && !working.isRecycled) working.recycle()
            if (orig !== composite && !orig.isRecycled) orig.recycle()
            composite
        }
    }

    // --- Export Studio (Full Original Resolution Preserved!) ---
    fun prepareExportPreview() {
        val state = _editorState.value
        val fallbackSrc = state.workingBitmap ?: return
        val desiredFormat = if (state.bgRemoval.enabled) ExportFormat.PNG else _exportState.value.format
        viewModelScope.launch {
            _exportState.update {
                it.copy(
                    targetProjectId = state.activeProjectId,
                    targetProjectName = state.projectTitle,
                    format = desiredFormat,
                    isExporting = true,
                    savedItem = null
                )
            }
            val rendered = withContext(Dispatchers.Default) {
                val activeProj = state.activeProjectId?.let { pid -> _projects.value.firstOrNull { it.id == pid } }
                val fullOrig = activeProj?.let { projectsStorage.loadOriginalBitmap(it) }
                val fullWorking: Bitmap
                val remainingRemovals: List<ObjectRemovalOperation>
                if (fullOrig != null) {
                    val pair = ImageProcessor.applyCropsWithObjectRemovals(
                        source = fullOrig,
                        appliedCrops = state.appliedCrops,
                        objectRemovals = state.objectRemovals
                    )
                    fullWorking = pair.first
                    remainingRemovals = pair.second
                } else {
                    fullWorking = fallbackSrc
                    remainingRemovals = state.objectRemovals.filter { it.cropStepIndex >= state.appliedCrops.size }
                }
                val result = ImageProcessor.renderFinalComposite(
                    context = appContext,
                    source = fullWorking,
                    adjustments = state.adjustments,
                    filterId = state.activeFilterId,
                    filterIntensity = state.filterIntensity,
                    strokes = state.strokes,
                    textLayers = state.textLayers,
                    stickerLayers = state.stickerLayers,
                    frameConfig = state.frameConfig,
                    addWatermark = _exportState.value.addWatermark,
                    whiteBalance = state.whiteBalance,
                    curves = state.curves,
                    hsl = state.hsl,
                    effects = state.effects,
                    retouch = state.retouch,
                    selectiveMasks = state.selectiveMasks,
                    bgMask = cachedBgMask,
                    bgRemoval = state.bgRemoval,
                    objectRemovals = remainingRemovals
                )
                if (fullOrig != null) {
                    if (fullWorking !== fullOrig && !fullWorking.isRecycled) fullWorking.recycle()
                    if (!fullOrig.isRecycled) fullOrig.recycle()
                }
                result
            }
            val size = withContext(Dispatchers.Default) {
                ImageProcessor.estimateSizeBytes(
                    rendered,
                    _exportState.value.format,
                    _exportState.value.quality
                )
            }
            _exportState.update {
                it.copy(
                    previewBitmap = rendered,
                    estimatedSizeBytes = size,
                    isExporting = false
                )
            }
        }
    }

    fun setExportFormat(format: ExportFormat) {
        _exportState.update { it.copy(format = format, savedItem = null) }
        recalculateExportSize()
    }

    fun setExportQuality(quality: Int) {
        _exportState.update { it.copy(quality = quality.coerceIn(50, 100), savedItem = null) }
        recalculateExportSize()
    }

    fun setExportWatermark(enabled: Boolean) {
        _exportState.update { it.copy(addWatermark = enabled, savedItem = null) }
        val targetId = _exportState.value.targetProjectId
        val activeId = _editorState.value.activeProjectId
        if (targetId != null && targetId != activeId) {
            val targetProj = _projects.value.firstOrNull { it.id == targetId }
            if (targetProj != null) {
                prepareExportForProject(targetProj) {}
                return
            }
        }
        prepareExportPreview()
    }

    private fun recalculateExportSize() {
        val bmp = _exportState.value.previewBitmap ?: return
        viewModelScope.launch {
            val size = withContext(Dispatchers.Default) {
                ImageProcessor.estimateSizeBytes(bmp, _exportState.value.format, _exportState.value.quality)
            }
            _exportState.update { it.copy(estimatedSizeBytes = size) }
        }
    }

    fun saveExportToGallery() {
        val exp = _exportState.value
        val bmp = exp.previewBitmap ?: return
        val title = exp.targetProjectName.ifBlank { "Bolpik" }.replace(" ", "_")
        viewModelScope.launch {
            _exportState.update { it.copy(isExporting = true) }
            val saved = withContext(Dispatchers.IO) {
                ImageProcessor.saveBitmapToGallery(
                    context = appContext,
                    bitmap = bmp,
                    format = exp.format,
                    quality = exp.quality,
                    displayName = "Bolpik_$title"
                )
            }
            if (saved != null) {
                repository.recordExport(saved)
                val targetId = exp.targetProjectId
                if (targetId != null) {
                    if (_editorState.value.activeProjectId == targetId && _editorState.value.workingBitmap != null) {
                        performAutoSave(markExported = true)
                    } else {
                        val updated = withContext(Dispatchers.IO + NonCancellable) {
                            projectsStorage.markProjectExported(targetId)
                        }
                        _projects.value = updated
                    }
                }
            }
            _exportState.update { it.copy(isExporting = false, savedItem = saved) }
        }
    }

    suspend fun createShareUriForCurrentExport(): Uri? {
        val exp = _exportState.value
        val bmp = exp.previewBitmap ?: return null
        return withContext(Dispatchers.IO) {
            ImageProcessor.createShareUri(appContext, bmp, exp.format, exp.quality)
        }
    }

    // --- Collage Studio ---
    fun setCollageTemplate(template: CollageTemplate) {
        _collageState.update { it.copy(template = template) }
    }

    fun setCollageSpacing(spacingNorm: Float) {
        _collageState.update { it.copy(spacingNorm = spacingNorm.coerceIn(0f, 0.06f)) }
    }

    fun setCollageCornerRadius(radiusNorm: Float) {
        _collageState.update { it.copy(cornerRadiusNorm = radiusNorm.coerceIn(0f, 0.08f)) }
    }

    fun setCollageBackgroundColor(colorArgb: Long) {
        _collageState.update { it.copy(bgColorArgb = colorArgb) }
    }

    fun setCollageAspectRatio(ratio: Float) {
        _collageState.update { it.copy(aspectRatio = ratio) }
    }

    fun setCollageSlotUri(slotIndex: Int, uri: Uri) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                ImageProcessor.decodeUriBitmap(appContext, uri, 900)
            }
            if (bmp != null) {
                _collageState.update { state ->
                    val updated = state.slots.map {
                        if (it.index == slotIndex) it.copy(bitmap = bmp, label = "Foto ${slotIndex + 1}", panX = 0f, panY = 0f)
                        else it
                    }
                    state.copy(slots = updated)
                }
            }
        }
    }

    fun setCollageMultipleUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _collageState.update { it.copy(isBusy = true) }
            val decoded = withContext(Dispatchers.IO) {
                uris.take(6).mapNotNull { uri -> ImageProcessor.decodeUriBitmap(appContext, uri, 900) }
            }
            _collageState.update { state ->
                val updated = state.slots.mapIndexed { index, slot ->
                    if (index < decoded.size) {
                        slot.copy(bitmap = decoded[index], label = "Foto ${index + 1}", panX = 0f, panY = 0f)
                    } else slot
                }
                state.copy(slots = updated, isBusy = false)
            }
        }
    }

    fun panCollageSlot(slotIndex: Int, dx: Float, dy: Float) {
        _collageState.update { state ->
            val updated = state.slots.map { slot ->
                if (slot.index == slotIndex) {
                    slot.copy(
                        panX = (slot.panX + dx).coerceIn(-1f, 1f),
                        panY = (slot.panY + dy).coerceIn(-1f, 1f)
                    )
                } else slot
            }
            state.copy(slots = updated)
        }
    }

    fun renderCollageAndOpenInEditor(onReady: () -> Unit) {
        val c = _collageState.value
        viewModelScope.launch {
            _collageState.update { it.copy(isBusy = true) }
            val rendered = withContext(Dispatchers.Default) {
                ImageProcessor.renderCollageBitmap(
                    slots = c.slots,
                    template = c.template,
                    spacingNorm = c.spacingNorm,
                    cornerRadiusNorm = c.cornerRadiusNorm,
                    bgColorArgb = c.bgColorArgb,
                    aspectRatio = c.aspectRatio,
                    targetWidth = 1440
                )
            }
            _collageState.update { it.copy(isBusy = false) }
            openOrCreateProjectForBitmap(
                suggestedName = "Collage ${c.template.label}",
                bitmap = rendered,
                initialTab = EditorToolTab.FILTERS,
                initialRecipe = null
            )
            onReady()
        }
    }

    fun saveCollageToGallery(onSaved: (SavedExportItem?) -> Unit) {
        val c = _collageState.value
        viewModelScope.launch {
            _collageState.update { it.copy(isBusy = true) }
            val rendered = withContext(Dispatchers.Default) {
                ImageProcessor.renderCollageBitmap(
                    slots = c.slots,
                    template = c.template,
                    spacingNorm = c.spacingNorm,
                    cornerRadiusNorm = c.cornerRadiusNorm,
                    bgColorArgb = c.bgColorArgb,
                    aspectRatio = c.aspectRatio,
                    targetWidth = 1600
                )
            }
            val saved = withContext(Dispatchers.IO) {
                ImageProcessor.saveBitmapToGallery(
                    context = appContext,
                    bitmap = rendered,
                    format = ExportFormat.JPEG,
                    quality = 94,
                    displayName = "Bolpik_Collage"
                )
            }
            if (saved != null) {
                repository.recordExport(saved)
            }
            _collageState.update { it.copy(isBusy = false) }
            onSaved(saved)
        }
    }

    fun clearStatusMessage() {
        _editorState.update { it.copy(statusMessage = null) }
    }
}
