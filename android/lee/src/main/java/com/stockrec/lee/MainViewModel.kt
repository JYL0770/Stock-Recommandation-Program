package com.stockrec.lee

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stockrec.core.StockInfo
import com.stockrec.core.StockSeries
import com.stockrec.core.lee.LeeResult
import com.stockrec.core.lee.LeeScanSummary
import com.stockrec.core.lee.Rebound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** 내 주식 한 종목의 평가 결과 */
data class MyStock(
    val region: Region,
    val info: StockInfo,
    val result: LeeResult? = null,
    val error: String? = null,
    val loading: Boolean = false,
) {
    val key get() = "${region.name}:${info.ticker}"
}

data class UiState(
    val settings: Settings = Settings(),
    val loading: Boolean = false,
    val progress: Float = 0f,
    val progressText: String = "",
    val error: String? = null,
    val asOf: LocalDate? = null,
    val nStocks: Int = 0,
    val failed: List<String> = emptyList(),
    val fetchedAt: Long? = null,
    val fromCache: Boolean = false,
    val universeNote: String = "",
    val loadedRegion: Region? = null,
    /** 종목별 판정 (정렬됨) */
    val results: List<LeeResult> = emptyList(),
    val computing: Boolean = false,
    val scan: LeeScanSummary? = null,
    val myStocks: List<MyStock> = emptyList(),
    val mySymbols: Map<Region, List<StockInfo>> = emptyMap(),
    val myEvaluatedAt: Long? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    private val repo = LeeRepository(app)
    private val symbolsMutex = Mutex()

    private val _state = MutableStateFlow(UiState(settings = store.load()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var series: List<StockSeries> = emptyList()
    private var mySeries: Map<String, StockSeries> = emptyMap()
    private var loadedKey: String? = null
    private var loadJob: Job? = null
    private var computeJob: Job? = null
    private var myJob: Job? = null

    init {
        reload(force = false)
        _state.update { st -> st.copy(myStocks = st.settings.myStocks.mapNotNull(::parseKey)) }
        evaluateMyStocks()
    }

    fun resultFor(ticker: String): LeeResult? =
        _state.value.results.firstOrNull { it.info.ticker == ticker } ?: _state.value.myStocks.firstOrNull { it.info.ticker == ticker }?.result

    // ------------------------------------------------------------ 데이터
    fun reload(force: Boolean) {
        loadJob?.cancel()
        computeJob?.cancel()
        val s = _state.value.settings
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(loading = true, error = null, progress = 0f, progressText = "불러오는 중...",
                    results = if (it.loadedRegion == s.region) it.results else emptyList())
            }
            try {
                val res = if (s.source == DataSource.DEMO) repo.demo(s.region) else repo.live(s, force) { done, total, msg ->
                    _state.update { it.copy(progress = done.toFloat() / total, progressText = "$msg ($done/$total)") }
                }
                series = res.series
                loadedKey = s.universeKey()
                _state.update {
                    it.copy(
                        loading = false, asOf = res.series.mapNotNull { s -> s.bars.lastOrNull()?.date }.maxOrNull(),
                        nStocks = res.series.size, failed = res.failed, fetchedAt = res.fetchedAt, fromCache = res.fromCache,
                        universeNote = res.universeNote, loadedRegion = s.region, scan = res.scan,
                    )
                }
                recompute()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.toString()) }
            }
        }
    }

    private fun recompute() {
        computeJob?.cancel()
        val params = _state.value.settings.params
        val list = series
        _state.update { it.copy(computing = true) }
        computeJob = viewModelScope.launch {
            val results = withContext(Dispatchers.Default) { Rebound.sort(list.mapNotNull { runCatching { Rebound.evaluate(it, params) }.getOrNull() }) }
            _state.update { it.copy(results = results, computing = false) }
        }
    }

    // ------------------------------------------------------------ 내 주식
    private fun parseKey(k: String): MyStock? {
        val (r, t) = k.split(':', limit = 2).takeIf { it.size == 2 } ?: return null
        val region = runCatching { Region.valueOf(r) }.getOrNull() ?: return null
        return MyStock(region, StockInfo(t, t, ""))
    }

    fun loadSymbols() {
        if (_state.value.mySymbols.size == Region.entries.size) return
        viewModelScope.launch { ensureSymbols() }
    }

    private suspend fun ensureSymbols() = symbolsMutex.withLock {
        if (_state.value.mySymbols.size == Region.entries.size) return@withLock
        val m = withContext(Dispatchers.IO) { Region.entries.associateWith { repo.symbols(it) } }
        _state.update { st ->
            st.copy(mySymbols = m, myStocks = st.myStocks.map { ms ->
                if (ms.info.name != ms.info.ticker) ms
                else m[ms.region]?.firstOrNull { it.ticker == ms.info.ticker }?.let { ms.copy(info = it) } ?: ms
            })
        }
    }

    fun searchSymbols(q: String, limit: Int = 12): List<Pair<Region, StockInfo>> {
        val query = q.trim()
        if (query.isEmpty()) return emptyList()
        val up = query.uppercase()
        val all = _state.value.mySymbols.flatMap { (r, list) -> list.map { r to it } }
        val exact = all.filter { it.second.ticker.equals(up, true) }
        val prefix = all.filter { it.second.ticker.startsWith(up) && it !in exact }
        val name = all.filter { it.second.name.contains(query, ignoreCase = true) && it !in exact && it !in prefix }
            .sortedBy { it.second.name.length }
        return (exact + prefix + name).take(limit)
    }

    fun addMyStock(region: Region, info: StockInfo) {
        val ms = MyStock(region, info)
        if (_state.value.myStocks.any { it.key == ms.key }) return
        _state.update { it.copy(myStocks = it.myStocks + ms) }
        saveMyStocks()
        evaluateMyStocks(only = ms.key)
    }

    fun addMyKeys(keys: List<String>) = keys.mapNotNull { parseKey(it.trim()) }.forEach { addMyStock(it.region, it.info) }

    fun removeMyStock(key: String) {
        _state.update { it.copy(myStocks = it.myStocks.filterNot { m -> m.key == key }) }
        saveMyStocks()
    }

    private fun saveMyStocks() {
        val s = _state.value.settings.copy(myStocks = _state.value.myStocks.map { it.key })
        store.save(s)
        _state.update { it.copy(settings = s) }
    }

    /** 내 주식 평가 (only: 특정 종목만) — 최신 시세로 */
    fun evaluateMyStocks(only: String? = null, refetch: Boolean = true) {
        val targets = _state.value.myStocks.filter { only == null || it.key == only }
        if (targets.isEmpty()) return
        val params = _state.value.settings.params
        _state.update { st -> st.copy(myStocks = st.myStocks.map { if (targets.any { t -> t.key == it.key }) it.copy(loading = true, error = null) else it }) }
        val prev = myJob.takeIf { only != null }
        if (only == null) myJob?.cancel()
        val job = viewModelScope.launch {
            prev?.join()
            ensureSymbols()
            for (t in targets) {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val cached = mySeries[t.key].takeIf { !refetch }
                        val series = cached ?: run {
                            val s = repo.fetchOne(t.region, t.info.ticker)
                            val known = _state.value.mySymbols[t.region]?.firstOrNull { it.ticker == t.info.ticker }
                            val info = when {
                                t.region == Region.US -> if (s.info.market == "US" && known != null) s.info.copy(market = known.market) else s.info
                                known != null -> known.copy(name = s.info.name.takeIf { it != t.info.ticker } ?: known.name)
                                else -> StockInfo(t.info.ticker, s.info.name, t.info.market.ifEmpty { "KOSPI" })
                            }
                            StockSeries(info, s.bars).also { mySeries = mySeries + (t.key to it) }
                        }
                        Rebound.evaluate(series, params) ?: throw IllegalStateException("시세가 너무 짧습니다 (${series.bars.size}일)")
                    }
                }
                _state.update { st ->
                    st.copy(myStocks = st.myStocks.map {
                        if (it.key != t.key) it
                        else res.fold(
                            { r -> it.copy(info = r.info, result = r, error = null, loading = false) },
                            { e -> it.copy(error = e.message ?: e.toString(), loading = false) },
                        )
                    })
                }
            }
            _state.update { it.copy(myEvaluatedAt = System.currentTimeMillis()) }
        }
        if (only == null) myJob = job
    }

    // ------------------------------------------------------------ 설정
    fun updateSettings(transform: (Settings) -> Settings) {
        val old = _state.value.settings
        val new = transform(old)
        store.save(new)
        _state.update { it.copy(settings = new) }
        when {
            new.region != old.region || new.source != old.source || new.scope != old.scope -> reload(force = false)
            new.params != old.params -> { recompute(); evaluateMyStocks(refetch = false) }
        }
    }

    fun applyUniverse() {
        if (needsReload()) reload(force = true)
    }

    fun needsReload() = _state.value.settings.universeKey() != loadedKey

    fun forceDemoSession() {
        if (_state.value.settings.source == DataSource.DEMO) return
        _state.update { it.copy(settings = it.settings.copy(source = DataSource.DEMO)) }
        reload(force = false)
    }
}
