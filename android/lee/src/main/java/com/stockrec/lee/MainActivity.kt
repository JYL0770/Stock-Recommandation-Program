package com.stockrec.lee

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stockrec.lee.ui.AppTheme
import com.stockrec.lee.ui.CondSub
import com.stockrec.lee.ui.ConditionScreen

/** 주식추천_LEE: '종목 추천' 한 화면 (조건검색 A~H 실시간 포착) */
class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 자동 스크린샷(CI)용 실행 옵션: --ez demo true --es csub formula|list|all|chart --es cond "BCDEFGH:95:95:5:5:50000:1000000"
        val ex = intent?.extras
        if (savedInstanceState == null) {
            // 국내 · 실시간 · 전체 종목(서버 스캔) 고정
            vm.updateSettings { it.copy(region = Region.KR, scope = Scope.ALL, source = DataSource.LIVE) }
            if (ex?.getBoolean("demo") == true) vm.forceDemoSession()
            ex?.getString("cond")?.let { c -> vm.updateCond { com.stockrec.core.lee.ConditionSearch.Params.decode(c) } }
        }
        setContent { AppTheme { App(vm, ex?.getString("csub")) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel, startCondSub: String? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    var condSub by rememberSaveable {
        mutableStateOf(when (startCondSub?.lowercase()) { "list", "all" -> CondSub.LIST; "chart" -> CondSub.CHART; else -> CondSub.FORMULA })
    }
    var condAll by rememberSaveable { mutableStateOf(startCondSub.equals("all", true)) }
    var condSel by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = condSub != CondSub.FORMULA) {
        condSub = if (condSub == CondSub.CHART) CondSub.LIST else CondSub.FORMULA
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("종목 추천", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("주식추천_LEE · 국내 · 일봉 · ${state.settings.cond.formula()}", style = MaterialTheme.typography.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = { vm.refreshCondLive() }, enabled = !state.loading && !state.condRefreshing) {
                        Icon(Icons.Filled.Refresh, contentDescription = "실시간 갱신")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        ConditionScreen(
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
    }
}
