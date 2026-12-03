package com.stockrec.lee

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stockrec.lee.ui.AppTheme
import com.stockrec.lee.ui.CondSub
import com.stockrec.lee.ui.ConditionScreen
import com.stockrec.lee.ui.DetailLoading
import com.stockrec.lee.ui.DetailScreen
import com.stockrec.lee.ui.HelpScreen
import com.stockrec.lee.ui.MyStockScreen
import com.stockrec.lee.ui.RecommendScreen
import com.stockrec.lee.ui.SettingsScreen

enum class Tab(val label: String, val icon: ImageVector) {
    RECOMMEND("추천", Icons.Filled.Star),
    COND("조건검색", Icons.Filled.Search),
    MY("내 주식", Icons.Filled.Person),
    SETTINGS("설정", Icons.Filled.Settings),
    HELP("도움말", Icons.Filled.Info),
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 자동 스크린샷(CI)용 실행 옵션: --es region us --ez demo true --es tab my|cond --es my KR:000270 --es open FIRST|000270
        //   --es csub formula|list|all|chart --es cond "BCDEFGH:95:95:5:5:50000:1000000"
        val ex = intent?.extras
        if (savedInstanceState == null) {
            ex?.getString("region")?.let { r ->
                Region.entries.firstOrNull { it.name.equals(r, true) }?.let { reg -> vm.updateSettings { it.copy(region = reg) } }
            }
            if (ex?.getBoolean("demo") == true) vm.forceDemoSession()
            ex?.getString("my")?.let { vm.addMyKeys(it.split(',')) }
            ex?.getString("cond")?.let { c -> vm.updateCond { com.stockrec.core.lee.ConditionSearch.Params.decode(c) } }
        }
        val startTab = ex?.getString("tab")?.let { t -> Tab.entries.firstOrNull { it.name.equals(t, true) } } ?: Tab.RECOMMEND
        setContent { AppTheme { App(vm, startTab, ex?.getString("open"), ex?.getString("csub")) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel, startTab: Tab, startOpen: String?, startCondSub: String? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var openTicker by rememberSaveable { mutableStateOf(startOpen) }
    var condSub by rememberSaveable {
        mutableStateOf(when (startCondSub?.lowercase()) { "list", "all" -> CondSub.LIST; "chart" -> CondSub.CHART; else -> CondSub.FORMULA })
    }
    var condAll by rememberSaveable { mutableStateOf(startCondSub.equals("all", true)) }
    var condSel by rememberSaveable { mutableStateOf<String?>(null) }

    // CI 스크린샷용: --es open FIRST → 목록 첫 종목(강 매수 > 매수 > 관심) 상세
    LaunchedEffect(state.picks) {
        if (openTicker == "FIRST") state.picks.firstOrNull()?.let { openTicker = it.info.ticker }
        if (openTicker == "CONDFIRST") state.picks.firstOrNull { it.cond }?.let { openTicker = it.info.ticker }
    }
    // 서버 후보는 열 때 최신 시세를 받아 판정
    LaunchedEffect(openTicker, state.picks) {
        openTicker?.takeIf { it != "FIRST" && it != "CONDFIRST" }?.let { vm.ensureDetail(it) }
    }

    val opened = openTicker?.takeIf { it != "FIRST" && it != "CONDFIRST" && (vm.resultFor(it) != null || state.picks.any { p -> p.info.ticker == it }) }
    val detail = opened?.let { vm.resultFor(it) }
    val openedPick = opened?.let { t -> state.picks.firstOrNull { it.info.ticker == t } }
    val inDetail = opened != null
    BackHandler(enabled = inDetail) { openTicker = null }
    BackHandler(enabled = !inDetail && tab == Tab.COND && condSub != CondSub.FORMULA) {
        condSub = if (condSub == CondSub.CHART) CondSub.LIST else CondSub.FORMULA
    }
    BackHandler(enabled = !inDetail && tab != Tab.RECOMMEND && !(tab == Tab.COND && condSub != CondSub.FORMULA)) { tab = Tab.RECOMMEND }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            detail?.info?.name ?: openedPick?.info?.name ?: when (tab) { Tab.RECOMMEND -> "주식추천_LEE"; Tab.COND -> "조건검색 실시간 포착"; Tab.MY -> "내 주식 평가"; else -> tab.label },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (!inDetail && tab == Tab.RECOMMEND) {
                            Text("${state.settings.region.label} · 급락 후 바닥 반등 초입", style = MaterialTheme.typography.labelSmall)
                        }
                        if (!inDetail && tab == Tab.COND) {
                            Text("국내 · 일봉 · ${state.settings.cond.formula()}", style = MaterialTheme.typography.labelSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (detail != null) Text("${detail.info.ticker} · ${detail.info.market}", style = MaterialTheme.typography.labelSmall)
                    }
                },
                navigationIcon = {
                    if (inDetail) IconButton(onClick = { openTicker = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
                actions = {
                    if (!inDetail && tab == Tab.COND) {
                        IconButton(onClick = { vm.refreshCondLive() }, enabled = !state.loading && !state.condRefreshing) {
                            Icon(Icons.Filled.Refresh, contentDescription = "실시간 갱신")
                        }
                    }
                    if (!inDetail && tab == Tab.RECOMMEND) {
                        IconButton(onClick = { vm.reload(force = true) }, enabled = !state.loading) {
                            Icon(Icons.Filled.Refresh, contentDescription = "새로고침")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
        bottomBar = {
            if (!inDetail) {
                NavigationBar {
                    for (t in Tab.entries) {
                        NavigationBarItem(selected = tab == t, onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = t.label) }, label = { Text(t.label, maxLines = 1) })
                    }
                }
            }
        },
    ) { padding ->
        if (detail != null) {
            DetailScreen(detail, padding)
            return@Scaffold
        }
        if (inDetail) {
            DetailLoading(state.detailError.takeIf { state.detailLoading == null }, padding) { opened?.let(vm::ensureDetail) }
            return@Scaffold
        }
        when (tab) {
            Tab.RECOMMEND -> RecommendScreen(
                state,
                onRegion = { r -> vm.updateSettings { it.copy(region = r) } },
                onOpen = { openTicker = it },
                onRetry = { vm.reload(force = true) },
                onUseDemo = { vm.updateSettings { it.copy(source = DataSource.DEMO) } },
                contentPadding = padding,
            )
            Tab.COND -> ConditionScreen(
                state,
                sub = condSub, onSub = { condSub = it },
                showAll = condAll, onShowAll = { condAll = it },
                selected = condSel, onSelect = { condSel = it },
                detail = (condSel ?: state.condMatched.firstOrNull()?.snap?.ticker ?: state.condEvals.firstOrNull()?.snap?.ticker)?.let { vm.resultFor(it) },
                onEnsureDetail = vm::ensureDetail,
                onCond = vm::updateCond,
                onRefresh = vm::refreshCondLive,
                onRegionKr = { vm.updateSettings { it.copy(region = Region.KR) } },
                contentPadding = padding,
            )
            Tab.MY -> MyStockScreen(
                state,
                onLoadSymbols = vm::loadSymbols,
                search = { q -> vm.searchSymbols(q) },
                onAdd = vm::addMyStock,
                onRemove = vm::removeMyStock,
                onRefresh = { vm.evaluateMyStocks() },
                onOpen = { openTicker = it },
                contentPadding = padding,
            )
            Tab.SETTINGS -> SettingsScreen(
                state.settings,
                needsReload = vm.needsReload() && !state.loading,
                loading = state.loading,
                onChange = vm::updateSettings,
                onApplyUniverse = vm::applyUniverse,
                onRefresh = { vm.reload(force = true) },
                contentPadding = padding,
            )
            Tab.HELP -> HelpScreen(padding)
        }
    }
}
