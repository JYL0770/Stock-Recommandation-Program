package com.stockrec.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stockrec.core.BuyZone
import com.stockrec.core.BuyZoneResult
import com.stockrec.core.FeatureSeries
import com.stockrec.core.IndexState
import com.stockrec.core.Indicators
import com.stockrec.core.StockInfo
import com.stockrec.core.StockSeries
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** 내 주식 한 종목의 평가 결과 */
data class MyStock(
    val region: Region,
    val info: StockInfo,
    val result: BuyZoneResult? = null,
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
    /** 지금 화면에 있는 데이터의 지역 */
    val loadedRegion: Region? = null,
    /** 종목별 4개 차트 매수권 판정 (정렬됨) */
    val buyZone: List<BuyZoneResult> = emptyList(),
    /** 지수별 일봉·주봉 채널 */
    val indexes: Map<String, IndexState> = emptyMap(),
    val buyZoneComputing: Boolean = false,
    /** 전체 종목 모드: 서버 스캔 요약 (분석 종목 수, 스캔 시각 등) */
    val scan: com.stockrec.core.ScanSummary? = null,
    /** 내 주식 평가 */
    val myStocks: List<MyStock> = emptyList(),
    val mySymbols: Map<Region, List<StockInfo>> = emptyMap(),
    val myEvaluatedAt: Long? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    private val repo = StockRepository(app)

    private val _state = MutableStateFlow(UiState(settings = store.load()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 종목별 일봉 + 이동평균 등 (상세 화면 차트용) */
    var features: Map<String, FeatureSeries> = emptyMap()
        private set
    private var indexData: List<StockSeries> = emptyList()
    private var loadedKey: String? = null
    private var loadJob: Job? = null
    private var buyZoneJob: Job? = null

    /** 내 주식 상세 화면용 일봉 + 이동평균 */
    var myFeatures: Map<String, FeatureSeries> = emptyMap()
        private set
    private var myJob: Job? = null
    private val symbolsMutex = kotlinx.coroutines.sync.Mutex()

    init {
        reload(force = false)
        _state.update { st -> st.copy(myStocks = st.settings.myStocks.mapNotNull(::parseKey)) }
        evaluateMyStocks()
    }

    // ------------------------------------------------------------ 내 주식 평가
    private fun parseKey(k: String): MyStock? {
        val (r, t) = k.split(':', limit = 2).takeIf { it.size == 2 } ?: return null
        val region = runCatching { Region.valueOf(r) }.getOrNull() ?: return null
        return MyStock(region, StockInfo(t, t, ""))
    }

    /** 검색용 전체 종목 목록 (국내·해외) 준비 */
    fun loadSymbols() {
        if (_state.value.mySymbols.size == Region.entries.size) return
        viewModelScope.launch { ensureSymbols() }
    }

    private suspend fun ensureSymbols() = symbolsMutex.withLock {
        if (_state.value.mySymbols.size == Region.entries.size) return@withLock
        run {
            val m = withContext(Dispatchers.IO) { Region.entries.associateWith { repo.symbols(it) } }
            _state.update { it.copy(mySymbols = m) }
            // 이름이 아직 없는 종목은 목록에서 이름·시장 채우기
            _state.update { st ->
                st.copy(myStocks = st.myStocks.map { ms ->
                    if (ms.info.name != ms.info.ticker) ms
                    else m[ms.region]?.firstOrNull { it.ticker == ms.info.ticker }?.let { ms.copy(info = it) } ?: ms
                })
            }
        }
    }

    /** 검색: 코드 앞부분 또는 이름 포함 (국내·해외 모두) */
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

    /** "KR:005930" 형식 여러 개 추가 (CI 스크린샷용) */
    fun addMyKeys(keys: List<String>) = keys.mapNotNull { parseKey(it.trim()) }.forEach { addMyStock(it.region, it.info) }

    fun removeMyStock(key: String) {
        _state.update { it.copy(myStocks = it.myStocks.filterNot { m -> m.key == key }) }
        saveMyStocks()
    }

    private fun saveMyStocks() {
        val keys = _state.value.myStocks.map { it.key }
        val s = _state.value.settings.copy(myStocks = keys)
        store.save(s)
        _state.update { it.copy(settings = s) }
    }

    /** 내 주식 평가 (only: 특정 종목만) — 종목·지수 최신 시세로 4개 차트 판정 */
    fun evaluateMyStocks(only: String? = null) {
        val targets = _state.value.myStocks.filter { only == null || it.key == only }
        if (targets.isEmpty()) return
        val width = _state.value.settings.trendWidth
        _state.update { st -> st.copy(myStocks = st.myStocks.map { if (targets.any { t -> t.key == it.key }) it.copy(loading = true, error = null) else it }) }
        val prev = myJob.takeIf { only != null }
        if (only == null) myJob?.cancel()
        val job = viewModelScope.launch {
            prev?.join()
            ensureSymbols()   // 국내 종목의 시장(코스피/코스닥) 확인용
            val idx = withContext(Dispatchers.IO) {
                targets.map { it.region }.distinct().associateWith { r ->
                    repo.fetchIndexes(r).associate { it.info.ticker to BuyZone.index(it.info.ticker, it, width) }
                }
            }
            for (t in targets) {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val s = repo.fetchOne(t.region, t.info.ticker)
                        // 국내: 이름·시장은 검색 목록 기준 (시세 응답엔 시장 정보 없음) / 해외: 응답 기준
                        val known = _state.value.mySymbols[t.region]?.firstOrNull { it.ticker == t.info.ticker }
                        val info = when {
                            t.region == Region.US -> s.info
                            known != null -> known.copy(name = s.info.name.takeIf { it != t.info.ticker } ?: known.name)
                            else -> StockInfo(t.info.ticker, s.info.name, t.info.market.ifEmpty { "KOSPI" })
                        }
                        val series = StockSeries(info, s.bars)
                        val fs = Indicators.compute(series)
                        myFeatures = myFeatures + (info.ticker to fs)
                        BuyZone.evaluate(series, idx[t.region]?.get(BuyZone.indexFor(info.market)), width, _state.value.settings.angleFilter)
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

    fun myResultFor(ticker: String): BuyZoneResult? = _state.value.myStocks.firstOrNull { it.info.ticker == ticker }?.result

    // ------------------------------------------------------------ 데이터
    fun reload(force: Boolean) {
        loadJob?.cancel()
        buyZoneJob?.cancel()
        val s = _state.value.settings
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(loading = true, error = null, progress = 0f, progressText = "불러오는 중...",
                    buyZone = if (it.loadedRegion == s.region) it.buyZone else emptyList(),
                    indexes = if (it.loadedRegion == s.region) it.indexes else emptyMap())
            }
            try {
                val res = if (s.source == DataSource.DEMO) repo.demo(s.region) else repo.live(s, force) { done, total, msg ->
                    _state.update { it.copy(progress = done.toFloat() / total, progressText = "$msg ($done/$total)") }
                }
                _state.update { it.copy(progressText = "추세선 계산 중...") }
                val (idx, stocks) = res.series.partition { it.info.market == StockRepository.INDEX_MARKET }
                val feats = withContext(Dispatchers.Default) {
                    stocks.filter { it.bars.size >= 30 }.map(Indicators::compute)
                }
                features = feats.associateBy { it.info.ticker }
                indexData = idx
                loadedKey = s.universeKey()
                _state.update {
                    it.copy(
                        loading = false, asOf = feats.maxOfOrNull { f -> f.bars.last().date }, nStocks = feats.size,
                        failed = res.failed, fetchedAt = res.fetchedAt, fromCache = res.fromCache,
                        universeNote = res.universeNote, loadedRegion = s.region, scan = res.scan,
                    )
                }
                recomputeBuyZone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.toString()) }
            }
        }
    }

    /** 종목 일봉·주봉 + 지수 일봉·주봉 4개 차트 판정 */
    private fun recomputeBuyZone() {
        buyZoneJob?.cancel()
        val width = _state.value.settings.trendWidth
        val filter = _state.value.settings.angleFilter
        val stocks = features.values.map { StockSeries(it.info, it.bars) }
        val idxSeries = indexData
        _state.update { it.copy(buyZoneComputing = true) }
        buyZoneJob = viewModelScope.launch {
            val (idx, results) = withContext(Dispatchers.Default) {
                val idx = idxSeries.associate { it.info.ticker to BuyZone.index(it.info.ticker, it, width) }
                idx to BuyZone.sort(stocks.map { BuyZone.evaluate(it, idx[BuyZone.indexFor(it.info.market)], width, filter) })
            }
            _state.update { it.copy(buyZone = results, indexes = idx, buyZoneComputing = false) }
        }
    }

    fun buyZoneFor(ticker: String): BuyZoneResult? = _state.value.buyZone.firstOrNull { it.info.ticker == ticker }

    // ------------------------------------------------------------ 설정
    fun updateSettings(transform: (Settings) -> Settings) {
        val old = _state.value.settings
        val new = transform(old)
        store.save(new)
        _state.update { it.copy(settings = new) }
        when {
            new.region != old.region || new.source != old.source || new.scope != old.scope -> reload(force = false)
            new.trendWidth != old.trendWidth || new.angleFilter != old.angleFilter -> { recomputeBuyZone(); evaluateMyStocks() }
        }
    }

    /** 종목 범위(시총 상위 N, 직접 추가 등)를 바꾼 뒤 적용 */
    fun applyUniverse() {
        if (needsReload()) reload(force = true)
    }

    fun needsReload() = _state.value.settings.universeKey() != loadedKey

    /** CI 스크린샷 / 첫 실행 체험용: 저장하지 않고 데모 모드로 전환 */
    fun forceDemoSession() {
        if (_state.value.settings.source == DataSource.DEMO) return
        _state.update { it.copy(settings = it.settings.copy(source = DataSource.DEMO)) }
        reload(force = false)
    }
}
