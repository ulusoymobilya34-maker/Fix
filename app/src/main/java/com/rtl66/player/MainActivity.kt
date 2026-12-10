package com.rtl66.player

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(UnstableApi::class)
class MainActivity : AppCompatActivity() {

    private val repo = IptvRepository()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var exoPlayer: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var playerBox: FrameLayout
    private lateinit var headerContainer: LinearLayout
    private lateinit var rootLayout: LinearLayout

    // Üst Bar & Saat
    private lateinit var titleText: TextView
    private lateinit var subText: TextView
    private lateinit var clockText: TextView

    // Aktif Kanal & EPG Mini
    private lateinit var curNameText: TextView
    private lateinit var curCatText: TextView
    private lateinit var epgPrevText: TextView
    private lateinit var epgNowText: TextView
    private lateinit var epgNextText: TextView
    private lateinit var epgProgress: ProgressBar

    // Arama & Liste
    private lateinit var searchInput: EditText
    private lateinit var countBadge: TextView
    private lateinit var listView: ListView
    private lateinit var channelAdapter: ChannelListAdapter

    // Durum Değişkenleri
    private val allChannels = mutableListOf<ChannelItem>()
    private val visibleChannels = mutableListOf<ChannelItem>()
    private val savedSources = mutableListOf<SavedSource>()
    private val favIds = mutableSetOf<String>()
    private val hiddenCats = mutableSetOf<String>()
    private val epgCache = mutableMapOf<String, ChannelEpg>()

    private var xtreamCfg: XtreamConfig? = null
    private var subInfo = SubInfo()
    private var activeType: ContentType? = null
    private var selectedCategory: String = "ALL"
    private var onlyFavorites: Boolean = false
    private var compactMode: Boolean = false
    private var isFullscreen: Boolean = false
    private var isCinemaMode: Boolean = false
    private var isZoomFill: Boolean = false
    private var currentChannel: ChannelItem? = null
    private var currentUrl: String = ""
    private var bgColorHex: String = "#121212"
    private var pinCode: String = ""

    private var clockJob: Job? = null
    private var epgJob: Job? = null

    private val bgColors30 = listOf(
        "#121212", "#0B0F19", "#141824", "#18181B", "#1C1917", "#1F1618",
        "#131C1A", "#0F1E2E", "#191528", "#23192D", "#26171D", "#1B241C",
        "#242118", "#0D1B1E", "#1E1B2E", "#2B1926", "#18222F", "#241D1A",
        "#14211B", "#211824", "#090D16", "#27272A", "#1E293B", "#292524",
        "#172554", "#3B0764", "#450A0A", "#052E16", "#451A03", "#111827"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, true)

        loadLocalData()
        initExoPlayer()
        buildUi()
        startClockTicker()
        renderLists()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun roundBox(fillHex: String, strokeHex: String = "#3A3A3A", radiusDp: Int = 12): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun initExoPlayer() {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 90_000, 2_000, 4_000)
            .build()

        val okHttpFactory = OkHttpDataSource.Factory(repo.httpClient)
            .setUserAgent("RTL66Player/1.0 (Android)")

        exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(okHttpFactory))
            .setLoadControl(loadControl)
            .build().apply {
                playWhenReady = true
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        toast("Yayın hatası: ${error.errorCodeName}")
                    }
                })
            }
    }

    private fun buildUi() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(bgColorHex))
            setPadding(dp(10), dp(8), dp(10), 0)
        }

        headerContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 1. Üst Marka + Saat Satırı
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleText = TextView(this).apply {
            text = "RTL 66 Player"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#60A5FA"))
        }
        subText = TextView(this).apply {
            text = "Hazır • Yerel Android Motor"
            textSize = 11f
            setTextColor(Color.parseColor("#A1A1AA"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        brandCol.addView(titleText)
        brandCol.addView(subText)

        clockText = TextView(this).apply {
            text = "00:00:00"
            textSize = 13f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#F1F5F9"))
            background = roundBox("#1E1E1E", "#3A3A3A", 8)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        topRow.addView(brandCol)
        topRow.addView(clockText)
        headerContainer.addView(topRow)

        // 2. Video Player Kutusu (16:9)
        playerBox = FrameLayout(this).apply {
            background = roundBox("#000000", "#3A3A3A", 14)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(215)).apply {
                bottomMargin = dp(6)
            }
        }
        playerView = PlayerView(this).apply {
            player = exoPlayer
            useController = true
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        playerBox.addView(playerView)

        val overlayBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                topMargin = dp(8)
                rightMargin = dp(8)
            }
        }
        overlayBar.addView(makeChipBtn("Doldur", "#1E1E1E", "#FFFFFF") {
            isZoomFill = !isZoomFill
            playerView.resizeMode = if (isZoomFill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            toast(if (isZoomFill) "Ekran Dolduruldu" else "Orijinal Oran")
        })
        overlayBar.addView(makeChipBtn("Tam Ekran", "#2563EB", "#FFFFFF") { toggleFullscreen() }.apply {
            (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(6)
        })
        playerBox.addView(overlayBar)
        headerContainer.addView(playerBox)

        // 3. Aktif Kanal & EPG Mini Kutusu
        val infoBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBox("#1E1E1E", "#3A3A3A", 14)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        val infoTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        curNameText = TextView(this).apply {
            text = "Kanal Seçilmedi"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F1F5F9"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        curCatText = TextView(this).apply {
            text = "📁 GENEL"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F59E0B"))
            maxLines = 1
        }
        chTexts.addView(curNameText)
        chTexts.addView(curCatText)

        infoTop.addView(chTexts)
        infoTop.addView(makeChipBtn("◀", "#2B2B2B", "#F1F5F9") { stepChannel(-1) })
        infoTop.addView(makeChipBtn("▶", "#2B2B2B", "#F1F5F9") { stepChannel(1) }.apply {
            (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(4)
        })
        infoTop.addView(makeChipBtn("⊞", "#2B2B2B", "#F1F5F9") { showCategoryDialog() }.apply {
            (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(4)
        })
        infoBox.addView(infoTop)

        epgPrevText = makeEpgLine("ÖNCE --:-- • Önceki Program", "#A1A1AA")
        epgNowText = makeEpgLine("ŞİMDİ --:-- • Canlı Yayın", "#F59E0B")
        epgNextText = makeEpgLine("SONRA --:-- • Sıradaki Program", "#D4D4D8")
        epgProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 45
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)).apply {
                topMargin = dp(3)
                bottomMargin = dp(3)
            }
        }
        infoBox.addView(epgPrevText)
        infoBox.addView(epgNowText)
        infoBox.addView(epgProgress)
        infoBox.addView(epgNextText)
        headerContainer.addView(infoBox)

        // 4. 5'li Hızlı Eylem Çubuğu
        val actRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        val actions = listOf(
            "★ Favori" to { toggleFavoriteCurrent() },
            "📅 EPG" to { showEpgDialog() },
            "⛶ Tam Ekran" to { toggleFullscreen() },
            "🎬 Sinema" to { toggleCinemaMode() },
            "🔗 Kopyala" to { copyCurrentUrl() }
        )
        actions.forEachIndexed { idx, pair ->
            actRow.addView(makeGridBtn(pair.first, "#1E1E1E", "#F1F5F9", idx > 0, pair.second))
        }
        headerContainer.addView(actRow)

        // 5. Renkli İçerik Türü Pill Satırı
        val pillRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        pillRow1.addView(makeGridBtn("Kategoriler", "#F59E0B", "#111827", false) { showCategoryDialog() })
        pillRow1.addView(makeGridBtn("Giriş Listesi", "#10B981", "#111827", true) { showListsDialog() })
        pillRow1.addView(makeGridBtn("Canlı TV", "#FDE68A", "#111827", true) { toggleContentType(ContentType.LIVE) })
        pillRow1.addView(makeGridBtn("Filmler", "#7F1D1D", "#FECACA", true) { toggleContentType(ContentType.VOD) })
        pillRow1.addView(makeGridBtn("Diziler", "#4C1D95", "#EDE9FE", true) { toggleContentType(ContentType.SERIES) })
        headerContainer.addView(pillRow1)

        // 6. Radyo + Mod + Üyelik + Ayarlar Satırı
        val pillRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        pillRow2.addView(makeGridBtn("Radyo", "#155E75", "#CFFAFE", false) { toggleContentType(ContentType.RADIO) })
        pillRow2.addView(makeGridBtn("☰ Mod", "#1E1E1E", "#F1F5F9", true) { showModeDialog() })
        pillRow2.addView(makeGridBtn("🪪 Üyelik", "#1E1E1E", "#F1F5F9", true) { showSubInfoDialog() })
        pillRow2.addView(makeGridBtn("⚙ Ayarlar", "#1E1E1E", "#F1F5F9", true) { showSettingsDialog() })
        headerContainer.addView(pillRow2)

        // 7. Arama Kutusu + Kanal Sayacı
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBox("#1E1E1E", "#3A3A3A", 12)
            setPadding(dp(10), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        searchInput = EditText(this).apply {
            hint = "🔍 Kanal veya kategori ara..."
            textSize = 13f
            setTextColor(Color.parseColor("#F1F5F9"))
            setHintTextColor(Color.parseColor("#A1A1AA"))
            background = null
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { applyFilters() }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        countBadge = TextView(this).apply {
            text = "0"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#60A5FA"))
            background = roundBox("#2B2B2B", "#3A3A3A", 8)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        searchRow.addView(searchInput)
        searchRow.addView(countBadge)
        headerContainer.addView(searchRow)

        rootLayout.addView(headerContainer)

        // 8. Kanal Listesi (ListView)
        channelAdapter = ChannelListAdapter(this, visibleChannels, favIds) { ch ->
            toggleFavorite(ch.id)
        }
        listView = ListView(this).apply {
            divider = null
            dividerHeight = dp(6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            setOnItemClickListener { _, _, position, _ ->
                val item = visibleChannels.getOrNull(position) ?: return@setOnItemClickListener
                playChannel(item)
            }
        }
        rootLayout.addView(listView)

        setContentView(rootLayout)
    }

    private fun makeChipBtn(label: String, bgHex: String, fgHex: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(fgHex))
            background = roundBox(bgHex, "#3A3A3A", 8)
            setPadding(dp(9), dp(6), dp(9), dp(6))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnClickListener { onClick() }
        }
    }

    private fun makeGridBtn(label: String, bgHex: String, fgHex: String, leftGap: Boolean, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.parseColor(fgHex))
            background = roundBox(bgHex, "#3A3A3A", 10)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (leftGap) leftMargin = dp(5)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeEpgLine(initial: String, colorHex: String): TextView {
        return TextView(this).apply {
            text = initial
            textSize = 11f
            setTextColor(Color.parseColor(colorHex))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        }
    }

    private fun playChannel(item: ChannelItem) {
        if (item.type == ContentType.SERIES) {
            openSeriesEpisodes(item)
            return
        }
        if (item.url.isEmpty()) {
            toast("Bu kanal için yayın adresi bulunamadı")
            return
        }
        currentChannel = item
        currentUrl = item.url
        curNameText.text = item.name
        curCatText.text = "📁 ${item.group}"
        channelAdapter.activeId = item.id
        channelAdapter.notifyDataSetChanged()

        exoPlayer?.apply {
            stop()
            setMediaItem(MediaItem.fromUri(Uri.parse(item.url)))
            prepare()
            playWhenReady = true
        }

        val cached = epgCache[item.id] ?: repo.buildFallbackEpg(item)
        bindMiniEpg(cached)
        epgJob?.cancel()
        epgJob = scope.launch {
            val fresh = repo.fetchShortEpg(xtreamCfg, item)
            epgCache[item.id] = fresh
            if (currentChannel?.id == item.id) {
                bindMiniEpg(fresh)
            }
        }
    }

    private fun bindMiniEpg(epg: ChannelEpg) {
        epgPrevText.text = "ÖNCE ${epg.prev.timeRange} • ${epg.prev.title}"
        epgNowText.text = "ŞİMDİ ${epg.now.timeRange} • ${epg.now.title}"
        epgNextText.text = "SONRA ${epg.next.timeRange} • ${epg.next.title}"
        if (epg.now.startMs > 0 && epg.now.endMs > epg.now.startMs) {
            val pct = (((System.currentTimeMillis() - epg.now.startMs).toFloat() / (epg.now.endMs - epg.now.startMs)) * 100).toInt().coerceIn(5, 100)
            epgProgress.progress = pct
        } else {
            epgProgress.progress = 45
        }
    }

    private fun openSeriesEpisodes(series: ChannelItem) {
        val cfg = xtreamCfg ?: return toast("Dizi bölümleri için Xtream bağlantısı gerekir")
        toast("Bölümler yükleniyor...")
        scope.launch {
            runCatching { repo.fetchSeriesEpisodes(cfg, series.seriesId) }
                .onSuccess { episodes ->
                    if (episodes.isEmpty()) {
                        toast("Bölüm bulunamadı")
                        return@onSuccess
                    }
                    val labels = episodes.map { it.first }.toTypedArray()
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(series.name)
                        .setItems(labels) { _, which ->
                            val (epTitle, epUrl) = episodes[which]
                            curNameText.text = "${series.name} • $epTitle"
                            curCatText.text = "📁 ${series.group}"
                            currentUrl = epUrl
                            exoPlayer?.apply {
                                stop()
                                setMediaItem(MediaItem.fromUri(Uri.parse(epUrl)))
                                prepare()
                                playWhenReady = true
                            }
                        }
                        .setNegativeButton("Kapat", null)
                        .show()
                }
                .onFailure { toast("Bölüm hatası: ${it.message}") }
        }
    }

    private fun showListsDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }

        val titleIn = EditText(this).apply { hint = "Liste adı (isteğe bağlı)" }
        val m3uIn = EditText(this).apply { hint = "M3U veya Xtream linki (http://.../get.php?...)" }
        val loadM3uBtn = Button(this).apply { text = "+ M3U / Link Kaydet ve Yükle" }

        val hostIn = EditText(this).apply { hint = "Xtream Sunucu (http://host:port)" }
        val userIn = EditText(this).apply { hint = "Kullanıcı adı" }
        val passIn = EditText(this).apply {
            hint = "Şifre"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val loadXtBtn = Button(this).apply { text = "⚡ Xtream Kaydet ve Bağlan" }

        container.addView(titleIn)
        container.addView(m3uIn)
        container.addView(loadM3uBtn)
        container.addView(hostIn)
        container.addView(userIn)
        container.addView(passIn)
        container.addView(loadXtBtn)

        if (savedSources.isNotEmpty()) {
            val savedLbl = TextView(this).apply {
                text = "📌 Kayıtlı Listeler (Tıkla Yükle)"
                setPadding(0, dp(10), 0, dp(4))
                setTypeface(null, Typeface.BOLD)
            }
            container.addView(savedLbl)
            savedSources.forEach { src ->
                val rowBtn = Button(this).apply {
                    text = "▶ ${src.title}"
                }
                container.addView(rowBtn)
                rowBtn.setOnClickListener { loadFromSavedSource(src) }
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Giriş Listesi")
            .setView(ScrollView(this).apply { addView(container) })
            .setNegativeButton("Kapat", null)
            .create()

        loadM3uBtn.setOnClickListener {
            val u = m3uIn.text.toString().trim()
            if (u.isEmpty()) return@setOnClickListener toast("Link girin")
            val src = SavedSource("lst_${System.currentTimeMillis()}", "url", titleIn.text.toString().ifEmpty { "M3U Liste" }, url = u)
            saveSource(src)
            dialog.dismiss()
            loadFromSavedSource(src)
        }

        loadXtBtn.setOnClickListener {
            var h = hostIn.text.toString().trim()
            val u = userIn.text.toString().trim()
            val p = passIn.text.toString().trim()
            if (h.isEmpty() || u.isEmpty() || p.isEmpty()) return@setOnClickListener toast("Tüm Xtream alanlarını doldurun")
            if (!h.startsWith("http://") && !h.startsWith("https://")) h = "http://$h"
            val src = SavedSource("xt_${System.currentTimeMillis()}", "xtream", titleIn.text.toString().ifEmpty { "XTREAM • $u" }, host = h, user = u, pass = p)
            saveSource(src)
            dialog.dismiss()
            loadFromSavedSource(src)
        }

        dialog.show()
    }

    private fun loadFromSavedSource(src: SavedSource) {
        subText.text = "⬇ İndiriliyor..."
        scope.launch {
            runCatching {
                if (src.kind == "xtream") {
                    val cfg = XtreamConfig(src.host, src.user, src.pass)
                    val (items, info) = repo.loadXtream(cfg) { pct ->
                        subText.text = "⬇ Yükleniyor %$pct"
                    }
                    xtreamCfg = cfg
                    subInfo = info
                    saveLocalData()
                    applyChannelList(items, src.title)
                } else {
                    val extracted = repo.extractXtreamFromUrl(src.url)
                    if (extracted != null) {
                        val (items, info) = repo.loadXtream(extracted) { pct ->
                            subText.text = "⬇ Yükleniyor %$pct"
                        }
                        xtreamCfg = extracted
                        subInfo = info
                        saveLocalData()
                        applyChannelList(items, src.title)
                    } else {
                        val raw = repo.fetchText(src.url)
                        val items = repo.parseM3U(raw)
                        if (items.isEmpty()) throw Exception("M3U içinde kanal bulunamadı")
                        xtreamCfg = null
                        applyChannelList(items, src.title)
                    }
                }
            }.onFailure {
                subText.text = "Hata: ${it.message}"
                toast("Yükleme hatası: ${it.message}")
            }
        }
    }

    private fun applyChannelList(items: List<ChannelItem>, listName: String) {
        allChannels.clear()
        allChannels.addAll(items)
        epgCache.clear()
        selectedCategory = "ALL"
        activeType = null
        onlyFavorites = false
        subText.text = "$listName • ${items.size} içerik yüklendi"
        applyFilters()
        visibleChannels.firstOrNull { it.type != ContentType.SERIES && it.url.isNotEmpty() }?.let {
            playChannel(it)
        }
    }

    private fun applyFilters() {
        val q = searchInput.text.toString().trim().lowercase(Locale.ROOT)
        visibleChannels.clear()
        allChannels.forEach { ch ->
            if (hiddenCats.contains(ch.group)) return@forEach
            if (onlyFavorites && !favIds.contains(ch.id)) return@forEach
            if (activeType != null && ch.type != activeType) return@forEach
            if (selectedCategory != "ALL" && ch.group != selectedCategory) return@forEach
            if (q.isNotEmpty() && !ch.name.lowercase(Locale.ROOT).contains(q) && !ch.group.lowercase(Locale.ROOT).contains(q)) return@forEach
            visibleChannels.add(ch)
        }
        visibleChannels.sortBy { ch ->
            val u = "${ch.group} ${ch.name}".uppercase(Locale.ROOT)
            if (u.startsWith("TR") || u.contains("[TR]") || u.contains("TÜRK") || u.contains("TURK")) 0 else 1
        }
        countBadge.text = visibleChannels.size.toString()
        channelAdapter.notifyDataSetChanged()
    }

    private fun showCategoryDialog() {
        val counts = linkedMapOf<String, Int>()
        allChannels.forEach { ch ->
            if (!hiddenCats.contains(ch.group) && (activeType == null || ch.type == activeType)) {
                counts[ch.group] = (counts[ch.group] ?: 0) + 1
            }
        }
        val sortedCats = counts.keys.sortedBy { g ->
            val u = g.uppercase(Locale.ROOT)
            if (u.startsWith("TR") || u.contains("[TR]") || u.contains("TÜRK")) "0_$g" else "1_$g"
        }
        val items = mutableListOf("Tümü (${counts.values.sum()})")
        sortedCats.forEach { g -> items.add("$g (${counts[g]})") }

        AlertDialog.Builder(this)
            .setTitle("Kategoriler")
            .setItems(items.toTypedArray()) { _, which ->
                selectedCategory = if (which == 0) "ALL" else sortedCats[which - 1]
                applyFilters()
            }
            .show()
    }

    private fun showModeDialog() {
        val modes = arrayOf(
            "📋 Standart Liste Görünümü",
            "▤ Kompakt Liste Görünümü",
            "★ Sadece Favori Kanallar",
            "🌐 Tüm İçeriklere Dön"
        )
        AlertDialog.Builder(this)
            .setTitle("Kanal Modu")
            .setItems(modes) { _, which ->
                when (which) {
                    0 -> { onlyFavorites = false; compactMode = false; channelAdapter.compact = false }
                    1 -> { compactMode = true; channelAdapter.compact = true }
                    2 -> { onlyFavorites = !onlyFavorites }
                    3 -> { onlyFavorites = false; selectedCategory = "ALL"; activeType = null; searchInput.setText("") }
                }
                applyFilters()
            }
            .show()
    }

    private fun showSubInfoDialog() {
        val msg = "Durum: ${subInfo.status}\n" +
            "Başlama Tarihi: ${subInfo.startDate}\n" +
            "Bitiş Tarihi: ${subInfo.endDate}\n" +
            "Kaç Kişilik (Max): ${subInfo.maxConnections}\n" +
            "Online Olanlar: ${subInfo.activeConnections}"

        AlertDialog.Builder(this)
            .setTitle("🪪 Üyelik Tarihi & Bağlantı")
            .setMessage(msg)
            .setPositiveButton("Kapat", null)
            .show()
    }

    private fun showEpgDialog() {
        val ch = currentChannel ?: return toast("Önce bir kanal seçin")
        val epg = epgCache[ch.id] ?: repo.buildFallbackEpg(ch)
        val rows = if (epg.allRows.isNotEmpty()) {
            epg.allRows.map { "${it.timeRange} • ${it.title}" }.toTypedArray()
        } else {
            arrayOf(
                "ÖNCE: ${epg.prev.timeRange} • ${epg.prev.title}",
                "ŞİMDİ: ${epg.now.timeRange} • ${epg.now.title}",
                "SONRA: ${epg.next.timeRange} • ${epg.next.title}"
            )
        }
        AlertDialog.Builder(this)
            .setTitle("EPG • ${ch.name}")
            .setItems(rows, null)
            .setPositiveButton("Kapat", null)
            .show()
    }

    private fun showSettingsDialog() {
        if (pinCode.isNotEmpty()) {
            val pinIn = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                hint = "PIN Kodu"
            }
            AlertDialog.Builder(this)
                .setTitle("🔒 Ayarlar Kilitli")
                .setView(pinIn)
                .setPositiveButton("Aç") { _, _ ->
                    if (pinIn.text.toString() == pinCode) openSettingsMenu()
                    else toast("Hatalı PIN")
                }
                .setNegativeButton("İptal", null)
                .show()
        } else {
            openSettingsMenu()
        }
    }

    private fun openSettingsMenu() {
        val opts = arrayOf(
            "🎨 Arka Plan Rengi Değiştir (30 Renk)",
            "🙈 Kategori Gizle / Göster",
            "🔒 Ayar Kilidi (PIN Belirle / Kaldır)",
            "★ Tüm Favorileri Temizle",
            "🗑 Kayıtlı Listeleri Sıfırla"
        )
        AlertDialog.Builder(this)
            .setTitle("RTL 66 Player Ayarları")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> showBgColorPicker()
                    1 -> showCategoryHideManager()
                    2 -> showPinDialog()
                    3 -> { favIds.clear(); saveLocalData(); applyFilters(); toast("Favoriler temizlendi") }
                    4 -> { savedSources.clear(); allChannels.clear(); visibleChannels.clear(); saveLocalData(); applyFilters(); toast("Tüm kayıtlar sıfırlandı") }
                }
            }
            .show()
    }

    private fun showBgColorPicker() {
        val names = bgColors30.mapIndexed { idx, hex -> "Tema Renk ${idx + 1} ($hex)" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Arka Plan Rengi (30 Renk)")
            .setItems(names) { _, which ->
                bgColorHex = bgColors30[which]
                rootLayout.setBackgroundColor(Color.parseColor(bgColorHex))
                saveLocalData()
            }
            .show()
    }

    private fun showCategoryHideManager() {
        val groups = allChannels.map { it.group }.distinct().sorted()
        if (groups.isEmpty()) return toast("Henüz kategori yok")
        val checked = BooleanArray(groups.size) { hiddenCats.contains(groups[it]) }
        AlertDialog.Builder(this)
            .setTitle("Gizlenecek Kategorileri Seçin")
            .setMultiChoiceItems(groups.toTypedArray(), checked) { _, which, isChecked ->
                if (isChecked) hiddenCats.add(groups[which]) else hiddenCats.remove(groups[which])
            }
            .setPositiveButton("Kaydet") { _, _ ->
                saveLocalData()
                applyFilters()
            }
            .show()
    }

    private fun showPinDialog() {
        val input = EditText(this).apply {
            hint = "Yeni PIN (Boş bırakırsanız kilit kalkar)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("🔒 Ayar Kilidi PIN")
            .setView(input)
            .setPositiveButton("Kaydet") { _, _ ->
                pinCode = input.text.toString().trim()
                saveLocalData()
                toast(if (pinCode.isEmpty()) "Kilit kaldırıldı" else "PIN kaydedildi")
            }
            .show()
    }

    private fun toggleContentType(type: ContentType) {
        activeType = if (activeType == type) null else type
        selectedCategory = "ALL"
        applyFilters()
    }

    private fun toggleFavorite(id: String) {
        if (favIds.contains(id)) {
            favIds.remove(id)
            toast("Favorilerden çıkarıldı")
        } else {
            favIds.add(id)
            toast("Favorilere eklendi")
        }
        saveLocalData()
        channelAdapter.notifyDataSetChanged()
    }

    private fun toggleFavoriteCurrent() {
        val id = currentChannel?.id ?: return toast("Aktif kanal yok")
        toggleFavorite(id)
    }

    private fun stepChannel(delta: Int) {
        val playable = visibleChannels.filter { it.type != ContentType.SERIES && it.url.isNotEmpty() }
        if (playable.isEmpty()) return
        val curIdx = playable.indexOfFirst { it.id == currentChannel?.id }
        val nextIdx = if (curIdx == -1) 0 else (curIdx + delta + playable.size) % playable.size
        playChannel(playable[nextIdx])
    }

    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (isFullscreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            listView.visibility = View.GONE
            for (i in 0 until headerContainer.childCount) {
                val child = headerContainer.getChildAt(i)
                child.visibility = if (child === playerBox) View.VISIBLE else View.GONE
            }
            playerBox.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
            listView.visibility = View.VISIBLE
            for (i in 0 until headerContainer.childCount) {
                headerContainer.getChildAt(i).visibility = View.VISIBLE
            }
            playerBox.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(215)).apply {
                bottomMargin = dp(6)
            }
        }
    }

    private fun toggleCinemaMode() {
        isCinemaMode = !isCinemaMode
        listView.visibility = if (isCinemaMode) View.GONE else View.VISIBLE
        toast(if (isCinemaMode) "Sinema modu açık" else "Sinema modu kapalı")
    }

    private fun copyCurrentUrl() {
        if (currentUrl.isEmpty()) return toast("Aktif yayın linki yok")
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("StreamURL", currentUrl))
        toast("Yayın linki kopyalandı")
    }

    private fun startClockTicker() {
        clockJob = scope.launch {
            val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            while (isActive) {
                clockText.text = fmt.format(Date())
                delay(1000)
            }
        }
    }

    private fun saveSource(src: SavedSource) {
        savedSources.removeAll { (src.url.isNotEmpty() && it.url == src.url) || (src.kind == "xtream" && it.host == src.host && it.user == src.user) }
        savedSources.add(0, src)
        saveLocalData()
    }

    private fun saveLocalData() {
        val prefs = getSharedPreferences("rtl66_prefs", MODE_PRIVATE)
        val arr = JSONArray()
        savedSources.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id); put("kind", s.kind); put("title", s.title)
                put("url", s.url); put("host", s.host); put("user", s.user); put("pass", s.pass)
            })
        }
        prefs.edit()
            .putString("saved_lists", arr.toString())
            .putStringSet("fav_ids", favIds)
            .putStringSet("hidden_cats", hiddenCats)
            .putString("bg_color", bgColorHex)
            .putString("pin_code", pinCode)
            .putString("sub_status", subInfo.status)
            .putString("sub_start", subInfo.startDate)
            .putString("sub_end", subInfo.endDate)
            .putString("sub_max", subInfo.maxConnections)
            .putString("sub_act", subInfo.activeConnections)
            .apply()
    }

    private fun loadLocalData() {
        val prefs = getSharedPreferences("rtl66_prefs", MODE_PRIVATE)
        bgColorHex = prefs.getString("bg_color", "#121212") ?: "#121212"
        pinCode = prefs.getString("pin_code", "") ?: ""
        favIds.addAll(prefs.getStringSet("fav_ids", emptySet()) ?: emptySet())
        hiddenCats.addAll(prefs.getStringSet("hidden_cats", emptySet()) ?: emptySet())
        subInfo = SubInfo(
            status = prefs.getString("sub_status", "Bilinmiyor") ?: "Bilinmiyor",
            startDate = prefs.getString("sub_start", "--.--.----") ?: "--.--.----",
            endDate = prefs.getString("sub_end", "--.--.----") ?: "--.--.----",
            maxConnections = prefs.getString("sub_max", "--") ?: "--",
            activeConnections = prefs.getString("sub_act", "--") ?: "--"
        )
        runCatching {
            val arr = JSONArray(prefs.getString("saved_lists", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                savedSources.add(
                    SavedSource(
                        o.optString("id"), o.optString("kind"), o.optString("title"),
                        o.optString("url"), o.optString("host"), o.optString("user"), o.optString("pass")
                    )
                )
            }
        }
    }

    private fun renderLists() {
        if (savedSources.isNotEmpty()) {
            loadFromSavedSource(savedSources.first())
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { stepChannel(-1); return true }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { stepChannel(1); return true }
        if (keyCode == KeyEvent.KEYCODE_BACK && isFullscreen) { toggleFullscreen(); return true }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        clockJob?.cancel()
        epgJob?.cancel()
        scope.cancel()
        exoPlayer?.release()
        exoPlayer = null
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
