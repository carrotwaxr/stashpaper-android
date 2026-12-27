package com.stashpaper.android

import android.app.Activity
import android.app.StatusBarManager
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import kotlin.concurrent.thread

class SettingsActivity : Activity() {
    private lateinit var store: Store
    private lateinit var column: LinearLayout
    private lateinit var status: TextView
    private lateinit var sfw: Switch
    private lateinit var url: EditText
    private lateinit var key: EditText
    private lateinit var query: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        val pad = (20 * resources.displayMetrics.density).toInt()
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val scroll = ScrollView(this).apply { addView(column) }
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsets.CONSUMED
        }
        setContentView(scroll)
        actionBar?.hide()
        val light = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        val bars = APPEARANCE_LIGHT_STATUS_BARS or APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (light) bars else 0, bars)

        status = add(TextView(this))
        button("Set as live wallpaper") {
            startActivity(
                Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(this, PaperService::class.java),
                ),
            )
        }
        button("Next picture") {
            store.advance()
            PaperService.update()
        }

        heading("SFW mode")
        sfw = switch("Show the SFW wallpaper", store.sfw) { Sfw.set(this, it) }
        button("Choose the SFW image") {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), PICK)
        }
        button("Add the Quick Settings tile") {
            getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(this, SfwTile::class.java), getString(R.string.sfw_mode),
                Icon.createWithResource(this, R.drawable.ic_tile), mainExecutor,
            ) {}
        }
        button("Add the home screen widget") {
            AppWidgetManager.getInstance(this)
                .requestPinAppWidget(ComponentName(this, SfwWidget::class.java), null, null)
        }

        heading("Stash")
        url = field("Server URL, e.g. http://host:9999", store.url, InputType.TYPE_TEXT_VARIATION_URI)
        key = field("API key (blank if Stash has no login)", store.apiKey, InputType.TYPE_TEXT_VARIATION_PASSWORD)
        query = field("Query filter (same JSON as desktop StashPaper)", store.query, InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        query.typeface = Typeface.MONOSPACE
        query.textSize = 13f
        choice("Minimum size", MinResolution.entries.map { it.label to it.name }, store.minResolution.name) {
            putString("min_resolution", it)
        }
        button("Save and sync") { saveAndSync() }

        heading("Rotation")
        switch("New picture on every unlock", store.onUnlock) { on -> store.edit { putBoolean("on_unlock", on) } }
        choice(
            "Timer",
            listOf("Off" to 0, "1 minute" to 1, "5 minutes" to 5, "15 minutes" to 15, "30 minutes" to 30, "1 hour" to 60, "4 hours" to 240, "Daily" to 1440),
            store.timerMinutes,
        ) { putInt("timer_minutes", it) }

        heading("Sync")
        switch("Only on WiFi", store.wifiOnly) { on -> store.edit { putBoolean("wifi_only", on) } }
        choice("Images per sync", listOf(10, 20, 30, 50).map { "$it" to it }, store.setSize) { putInt("set_size", it) }
        choice("New set every", listOf(1, 3, 6, 12, 24).map { "$it h" to it }, store.syncHours) { putInt("sync_hours", it) }
    }

    override fun onResume() {
        super.onResume()
        sfw.isChecked = store.sfw
        showStatus()
    }

    @Deprecated("The replacement needs androidx")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode == PICK && resultCode == RESULT_OK && uri != null) Sfw.setImage(this, uri)
    }

    private fun showStatus() {
        status.text = store.status.ifEmpty { "Not set up yet: enter your Stash server below" }
    }

    private fun saveAndSync() {
        try {
            val address = Query.normalizeUrl(url.text.toString())
            Query.parse(query.text.toString())
            store.edit {
                putString("url", address)
                putString("api_key", key.text.toString().trim())
                putString("query", query.text.toString())
            }
            url.setText(address)
        } catch (e: PaperException) {
            status.text = e.message
            return
        }
        // Pressing the button is a request to sync now, so it skips the WiFi rule
        status.text = "Syncing..."
        val app = applicationContext
        thread {
            Sync.run(app)
            runOnUiThread { showStatus() }
        }
    }

    // View helpers

    private fun <T : View> add(view: T): T {
        column.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return view
    }

    private fun label(text: String) = add(TextView(this)).apply { this.text = text }

    private fun heading(text: String) = label(text).apply {
        textSize = 20f
        setPadding(0, (24 * resources.displayMetrics.density).toInt(), 0, 0)
    }

    private fun button(text: String, onClick: () -> Unit) = add(Button(this)).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun switch(text: String, value: Boolean, onChange: (Boolean) -> Unit) = add(Switch(this)).apply {
        this.text = text
        minHeight = (48 * resources.displayMetrics.density).toInt()
        isChecked = value
        setOnCheckedChangeListener { _, on ->
            onChange(on)
            PaperService.update()
        }
    }

    private fun field(text: String, value: String, type: Int): EditText {
        label(text)
        return add(EditText(this)).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or type
            setText(value)
        }
    }

    private fun <T> choice(
        text: String,
        options: List<Pair<String, T>>,
        value: T,
        save: android.content.SharedPreferences.Editor.(T) -> Unit,
    ) {
        label(text)
        add(Spinner(this)).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, options.map { it.first },
            )
            var selected = options.indexOfFirst { it.second == value }.coerceAtLeast(0)
            setSelection(selected)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (position == selected) return
                    selected = position
                    store.edit { save(options[position].second) }
                    SyncJob.schedule(this@SettingsActivity, force = true)
                    PaperService.update()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
    }

    private companion object {
        const val PICK = 1
    }
}
