package com.musicanimator.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.musicanimator.app.audio.AudioEngine
import com.musicanimator.app.audio.CaptureService
import com.musicanimator.app.audio.OutputMixSource
import com.musicanimator.app.audio.RecordSource
import com.musicanimator.app.audio.SourceKind
import com.musicanimator.app.render.BarsScene
import com.musicanimator.app.render.MusicView
import com.musicanimator.app.render.ParticlesScene
import com.musicanimator.app.render.PhotoEffect
import com.musicanimator.app.render.PhotoInterval
import com.musicanimator.app.render.PhotoSettings
import com.musicanimator.app.render.PhotoTransition
import com.musicanimator.app.render.PhotosScene
import com.musicanimator.app.render.PresetBlend
import com.musicanimator.app.render.PresetInterval
import com.musicanimator.app.render.PresetMode
import com.musicanimator.app.render.RadialScene
import com.musicanimator.app.render.Scene
import com.musicanimator.app.render.WaveScene
import com.musicanimator.app.render.WinampPage
import com.musicanimator.app.render.WinampSettings
import com.musicanimator.app.render.WinampView
import kotlin.math.abs

/** Uma animação do menu: ou uma cena desenhada pela MusicView ou uma página do Winamp. */
private class SceneEntry(val label: Int, val scene: Scene? = null, val page: WinampPage? = null)

class MainActivity : Activity() {
    private lateinit var musicView: MusicView
    private lateinit var controls: View
    private lateinit var hint: TextView
    private lateinit var sceneButtons: List<Button>
    private lateinit var sourceButtons: Map<SourceKind, Button>

    private lateinit var library: PhotoLibrary
    private lateinit var photosScene: PhotosScene
    private lateinit var scenes: List<SceneEntry>
    private var winamp: WinampView? = null
    private var winampFailed = false
    private var dialog: Dialog? = null
    private var currentPreset = ""
    private lateinit var presetRow: View
    private lateinit var presetName: TextView
    private lateinit var randomButton: Button
    private var sceneIndex = 0
    private var source = SourceKind.OUTPUT

    private val prefs by lazy { getPreferences(MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private val hideControls = Runnable { showControls(false) }
    private val refreshHint = object : Runnable {
        override fun run() {
            updateHint()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        musicView = findViewById(R.id.music_view)
        controls = findViewById(R.id.controls)
        hint = findViewById(R.id.hint)

        library = PhotoLibrary(applicationContext)
        photosScene = PhotosScene(library, PhotoSettings.load(prefs))
        presetRow = findViewById(R.id.preset_row)
        presetName = findViewById(R.id.preset_name)
        scenes = listOf(
            SceneEntry(WinampPage.MILKDROP.label, page = WinampPage.MILKDROP),
            SceneEntry(WinampPage.AVS.label, page = WinampPage.AVS),
            SceneEntry(R.string.scene_radial, RadialScene()),
            SceneEntry(R.string.scene_bars, BarsScene()),
            SceneEntry(R.string.scene_wave, WaveScene()),
            SceneEntry(R.string.scene_particles, ParticlesScene()),
            SceneEntry(R.string.scene_photos, photosScene),
        )

        val sceneRow = findViewById<LinearLayout>(R.id.scene_row)
        sceneButtons = scenes.mapIndexed { i, entry -> addChip(sceneRow, entry.label) { chooseScene(i) } }

        val sourceRow = findViewById<LinearLayout>(R.id.source_row)
        sourceButtons = mapOf(
            SourceKind.OUTPUT to addChip(sourceRow, R.string.source_output) { chooseSource(SourceKind.OUTPUT) },
            SourceKind.PLAYBACK to addChip(sourceRow, R.string.source_playback) { chooseSource(SourceKind.PLAYBACK) },
            SourceKind.MICROPHONE to addChip(sourceRow, R.string.source_microphone) {
                chooseSource(SourceKind.MICROPHONE)
            },
        )
        findViewById<View>(R.id.next_preset).setOnClickListener {
            winamp?.nextPreset()
            scheduleHide()
        }
        randomButton = findViewById(R.id.random)
        randomButton.setOnClickListener {
            toggleRandom()
            scheduleHide()
        }
        findViewById<View>(R.id.winamp_settings).setOnClickListener { configureWinamp() }
        findViewById<View>(R.id.open_gallery).setOnClickListener { openGallery() }
        findViewById<Button>(R.id.about).apply {
            text = getString(R.string.version, BuildConfig.VERSION_NAME)
            setOnClickListener { showAbout() }
        }
        findViewById<View>(R.id.pick_photos).setOnClickListener { pickPhotos() }
        findViewById<View>(R.id.photo_settings).setOnClickListener { configurePhotos() }

        // A captura sobrevive à atividade; as outras fontes recomeçam a partir da preferência.
        source = if (AudioEngine.kind == SourceKind.PLAYBACK) SourceKind.PLAYBACK
        else SourceKind.entries.find { it.name == prefs.getString(KEY_SOURCE, null) } ?: SourceKind.OUTPUT
        markSource()
        showScene(prefs.getInt(KEY_SCENE, 0).coerceIn(scenes.indices))

        setUpGestures()
        setUpInsets()
        showControls(true)
        if (savedInstanceState == null && !hasAudioPermission()) requestAudioPermission()
    }

    override fun onStart() {
        super.onStart()
        musicView.active = true
        winamp?.onResume()
        startSource()
        handler.post(refreshHint)
    }

    override fun onStop() {
        musicView.active = false
        winamp?.onPause()
        handler.removeCallbacks(refreshHint)
        // A captura fica ativa para não voltar a pedir autorização ao mudar de música.
        if (source != SourceKind.PLAYBACK) AudioEngine.stop()
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        library.close()
        winamp?.dispose()
        if (isFinishing) CaptureService.stop(this)
        super.onDestroy()
    }

    // --- Som ---

    private fun hasAudioPermission() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestAudioPermission() =
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)

    private fun chooseSource(kind: SourceKind) {
        if (!hasAudioPermission()) {
            requestAudioPermission()
            return
        }
        if (kind == SourceKind.PLAYBACK) {
            requestCapture()
            return
        }
        if (source == SourceKind.PLAYBACK) {
            AudioEngine.stop()
            CaptureService.stop(this)
        }
        source = kind
        prefs.edit().putString(KEY_SOURCE, kind.name).apply()
        markSource()
        startSource()
    }

    private fun startSource() {
        if (!hasAudioPermission()) return
        when (source) {
            SourceKind.OUTPUT -> AudioEngine.start(source) { OutputMixSource() }
            SourceKind.MICROPHONE -> AudioEngine.start(source) { RecordSource.microphone() }
            SourceKind.PLAYBACK -> Unit // gerida pelo CaptureService
        }
    }

    private fun requestCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        launch(intent, REQUEST_CAPTURE)
    }

    private fun markSource() = sourceButtons.forEach { (kind, button) -> button.isSelected = kind == source }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode != REQUEST_AUDIO || results.isEmpty()) return
        if (hasAudioPermission()) {
            startSource()
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            // Recusada de vez: o sistema já não mostra o pedido, só resta a página da app.
            Toast.makeText(this, R.string.permission_settings, Toast.LENGTH_LONG).show()
            launch(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                REQUEST_SETTINGS,
            )
        }
    }

    private fun updateHint() {
        val message = when {
            !hasAudioPermission() -> R.string.hint_permission
            scenes[sceneIndex].scene === photosScene && library.isEmpty -> R.string.hint_no_photos
            scenes[sceneIndex].scene === photosScene && library.isBroken -> R.string.hint_broken_photos
            scenes[sceneIndex].page != null && winampFailed -> R.string.hint_winamp
            AudioEngine.status == AudioEngine.Status.FAILED -> R.string.hint_failed
            AudioEngine.status == AudioEngine.Status.STOPPED -> R.string.hint_stopped
            AudioEngine.silentForMs < 4000 -> null
            source == SourceKind.MICROPHONE -> R.string.hint_quiet
            !getSystemService(AudioManager::class.java).isMusicActive -> R.string.hint_play
            else -> R.string.hint_blocked
        }
        hint.visibility = if (message == null) View.GONE else View.VISIBLE
        if (message != null) hint.setText(message)
    }

    // --- Cenas e fotos ---

    private fun chooseScene(index: Int) {
        showScene(index)
        prefs.edit().putInt(KEY_SCENE, index).apply()
        if (scenes[index].scene === photosScene && library.isEmpty) pickPhotos()
    }

    private fun showScene(index: Int) {
        sceneIndex = index
        musicView.scene = scenes[index].scene
        showWinamp(scenes[index].page)
        sceneButtons.forEachIndexed { i, button -> button.isSelected = i == index }
        updateHint()
    }

    /** O WebView gasta memória e GPU, por isso só existe enquanto está à vista. */
    private fun showWinamp(page: WinampPage?) {
        presetRow.visibility = if (page != null) View.VISIBLE else View.GONE
        if (winamp?.page == page) return
        winamp?.dispose()
        winamp = null
        if (page == null) return
        winampFailed = false
        presetName.text = ""
        currentPreset = prefs.getString(KEY_PRESET + page.folder, null).orEmpty()
        // Até à 1.3 só se guardava o efeito quando estava fixo.
        val settings = WinampSettings.load(
            prefs, page, if (currentPreset.isEmpty()) PresetMode.RANDOM else PresetMode.FIXED,
        )
        val start = if (settings.mode == PresetMode.RANDOM) "" else currentPreset
        randomButton.isSelected = settings.mode == PresetMode.RANDOM
        settings.save(prefs, page)
        val root = findViewById<FrameLayout>(R.id.root)
        winamp = WinampView(this, page, settings, start, onPreset = {
            currentPreset = it
            presetName.text = it
            prefs.edit().putString(KEY_PRESET + page.folder, it).apply()
        }, onFailure = {
            winampFailed = true
            winamp?.dispose()
            winamp = null
            updateHint()
        }).also { root.addView(it, 0) }
    }

    private fun openGallery() {
        val view = winamp ?: return
        showControls(false)
        view.onPause() // deixa a GPU livre enquanto a galeria a tapa
        dialog = PresetGallery(this, view.page, currentPreset) { name ->
            // Quem escolhe um efeito quer ficar com ele.
            applyWinamp(view, view.options.copy(mode = PresetMode.FIXED))
            view.showPreset(name)
        }.also {
            it.setOnDismissListener { if (winamp === view && musicView.active) view.onResume() }
            it.show()
        }
    }

    private fun applyWinamp(view: WinampView, settings: WinampSettings) {
        view.options = settings
        settings.save(prefs, view.page)
        randomButton.isSelected = settings.mode == PresetMode.RANDOM
    }

    /** Liga o modo aleatório ou, se já estava ligado, fica no efeito atual. */
    private fun toggleRandom() {
        val view = winamp ?: return
        val random = view.options.mode == PresetMode.RANDOM
        applyWinamp(view, view.options.copy(mode = if (random) PresetMode.FIXED else PresetMode.RANDOM))
    }

    private fun configureWinamp() {
        val view = winamp ?: return
        showControls(false)
        val now = view.options
        dialog = OptionsDialog(this)
            .row(R.string.label_mode, PresetMode.entries, now.mode, { it.label }) {
                applyWinamp(view, view.options.copy(mode = it))
            }
            .row(R.string.label_preset_interval, PresetInterval.entries, now.interval, { it.label }) {
                applyWinamp(view, view.options.copy(interval = it))
            }
            .apply {
                if (view.page != WinampPage.MILKDROP) return@apply
                row(R.string.label_transition, PresetBlend.entries, now.blend, { it.label }) {
                    applyWinamp(view, view.options.copy(blend = it))
                }
            }
            .also { it.show() }
    }

    private fun configurePhotos() {
        // As opções só fazem sentido com as fotos à vista.
        chooseScene(scenes.indexOfFirst { it.scene === photosScene })
        if (library.isEmpty) return
        showControls(false)
        fun apply(settings: PhotoSettings) {
            photosScene.settings = settings
            settings.save(prefs)
        }
        val now = photosScene.settings
        dialog = OptionsDialog(this)
            .row(R.string.label_effect, PhotoEffect.entries, now.effect, { it.label }) {
                apply(photosScene.settings.copy(effect = it))
            }
            .row(R.string.label_interval, PhotoInterval.entries, now.interval, { it.label }) {
                apply(photosScene.settings.copy(interval = it))
            }
            .row(R.string.label_transition, PhotoTransition.entries, now.transition, { it.label }) {
                apply(photosScene.settings.copy(transition = it))
            }
            .row(
                R.string.label_bars, listOf(true, false), now.bars,
                { if (it) R.string.bars_on else R.string.bars_off },
            ) { apply(photosScene.settings.copy(bars = it)) }
            .also { it.show() }
    }

    private fun pickPhotos() {
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES)
                .setType("image/*")
                .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, minOf(MAX_PHOTOS, MediaStore.getPickImagesMaxLimit()))
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        launch(intent, REQUEST_PHOTOS)
    }

    private fun launch(intent: Intent, request: Int) {
        try {
            startActivityForResult(intent, request)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.not_supported, Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_CAPTURE -> {
                source = SourceKind.PLAYBACK
                markSource()
                CaptureService.start(this, data)
            }
            REQUEST_PHOTOS -> {
                val clip = data.clipData
                val chosen = if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri } else listOfNotNull(data.data)
                if (chosen.isEmpty()) return
                library.select(chosen.take(MAX_PHOTOS))
                photosScene.reset()
                chooseScene(scenes.indexOfFirst { it.scene === photosScene })
            }
        }
    }

    // --- Interface ---

    private fun showAbout() {
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setMessage(getString(R.string.about_text, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
            .setPositiveButton(R.string.close, null)
            .setNeutralButton(R.string.about_site) { _, _ -> openSite() }
            .show()
    }

    private fun openSite() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SITE)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.not_supported, Toast.LENGTH_LONG).show()
        }
    }

    private fun addChip(row: LinearLayout, label: Int, onClick: () -> Unit): Button {
        val chip = layoutInflater.inflate(R.layout.chip, row, false) as Button
        chip.setText(label)
        chip.setOnClickListener {
            onClick()
            scheduleHide()
        }
        row.addView(chip)
        return chip
    }

    private fun setUpGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onSingleTapUp(e: MotionEvent): Boolean = musicView.performClick()

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (abs(vx) < abs(vy)) return false
                val step = if (vx < 0) 1 else -1
                val next = (sceneIndex + step).mod(scenes.size)
                showScene(next)
                prefs.edit().putInt(KEY_SCENE, next).apply()
                return true
            }
        })
        musicView.setOnClickListener { showControls(controls.visibility != View.VISIBLE) }
        musicView.setOnTouchListener { _, event -> detector.onTouchEvent(event) }
    }

    private fun setUpInsets() {
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        drawBehindSystemBars(window, findViewById(R.id.overlay))
    }

    private fun showControls(show: Boolean) {
        controls.visibility = if (show) View.VISIBLE else View.GONE
        setSystemBars(show)
        if (show) scheduleHide() else handler.removeCallbacks(hideControls)
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideControls)
        handler.postDelayed(hideControls, 6000)
    }

    private fun setSystemBars(show: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            // O controlador só existe depois de a janela ter decorView.
            val controller = window.decorView.windowInsetsController ?: return
            controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (show) controller.show(WindowInsets.Type.systemBars()) else controller.hide(WindowInsets.Type.systemBars())
        } else {
            val layout = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            val hidden = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (show) layout else layout or hidden
        }
    }

    private companion object {
        const val KEY_SCENE = "scene_index_v3" // mudar quando muda a ordem das cenas
        const val KEY_PRESET = "preset_"
        const val SITE = "https://david12345.github.io/MusicAnimator/"
        const val KEY_SOURCE = "source"
        const val MAX_PHOTOS = 100
        const val REQUEST_AUDIO = 1
        const val REQUEST_CAPTURE = 2
        const val REQUEST_PHOTOS = 3
        const val REQUEST_SETTINGS = 4
    }
}
