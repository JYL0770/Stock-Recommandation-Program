package com.stockrec.lee

import android.content.Context
import com.stockrec.core.lee.ConditionSearch
import com.stockrec.core.lee.LeeParams

enum class DataSource(val label: String) { LIVE("실시간 시세"), DEMO("데모 (가상 종목)") }

enum class Region(val label: String, val source: String) {
    KR("국내", "네이버 금융"),
    US("해외 (미국·핑크시트)", "Yahoo Finance"),
}

enum class Scope(val label: String, val desc: String) {
    ALL("전체 종목", "매일 장 마감 후 서버가 시장 전체를 스캔한 결과를 받아, 후보 종목만 최신 시세로 다시 확인"),
    CUSTOM("직접 선택", "아래 범위의 종목을 휴대폰에서 직접 받아 분석"),
}

data class Settings(
    val source: DataSource = DataSource.LIVE,
    val region: Region = Region.KR,
    val scope: Scope = Scope.ALL,
    val kospiCount: Int = 200,
    val kosdaqCount: Int = 150,
    val customTickers: List<String> = emptyList(),
    val usLarge: Boolean = true,
    val usOtc: Boolean = true,
    val usCustom: List<String> = emptyList(),
    /** 고점 대비 최소 하락률(%) */
    val minDropPct: Int = 30,
    /** 바닥을 찾는 최근 기간(봉) */
    val troughWindow: Int = 25,
    /** 바닥 대비 최대 반등률(%) — 이보다 많이 오른 종목은 '초입'이 아님 */
    val maxReboundPct: Int = 50,
    /** 내 주식: "KR:005930", "US:AAPL" 형식 */
    val myStocks: List<String> = emptyList(),
    /** 조건검색식 A~H (켜기/끄기·기준값) */
    val cond: ConditionSearch.Params = ConditionSearch.Params(),
) {
    val params get() = LeeParams(minDrop = minDropPct / 100.0, troughWindow = troughWindow, maxRebound = maxReboundPct / 100.0)

    /** 이 값이 바뀌면 시세를 다시 받아야 함 (지역별로 따로 캐시) */
    fun universeKey(r: Region = region) = when (r) {
        Region.KR -> "lee1|KR|$source|$scope|$kospiCount|$kosdaqCount|${customTickers.sorted().joinToString(",")}"
        Region.US -> "lee1|US|$source|$scope|$usLarge|$usOtc|${usCustom.sorted().joinToString(",")}"
    }
}

class SettingsStore(context: Context) {
    private val p = context.getSharedPreferences("lee_settings", Context.MODE_PRIVATE)

    fun load(): Settings {
        val d = Settings()
        fun list(k: String) = p.getString(k, "")!!.split(',').filter { it.isNotBlank() }
        return Settings(
            source = runCatching { DataSource.valueOf(p.getString("source", d.source.name)!!) }.getOrDefault(d.source),
            region = runCatching { Region.valueOf(p.getString("region", d.region.name)!!) }.getOrDefault(d.region),
            scope = runCatching { Scope.valueOf(p.getString("scope", d.scope.name)!!) }.getOrDefault(d.scope),
            kospiCount = p.getInt("kospiCount", d.kospiCount),
            kosdaqCount = p.getInt("kosdaqCount", d.kosdaqCount),
            customTickers = list("customTickers"),
            usLarge = p.getBoolean("usLarge", d.usLarge),
            usOtc = p.getBoolean("usOtc", d.usOtc),
            usCustom = list("usCustom"),
            minDropPct = p.getInt("minDropPct", d.minDropPct),
            troughWindow = p.getInt("troughWindow", d.troughWindow),
            maxReboundPct = p.getInt("maxReboundPct", d.maxReboundPct),
            myStocks = list("myStocks"),
            cond = ConditionSearch.Params.decode(p.getString("cond", null)),
        )
    }

    fun save(s: Settings) {
        p.edit()
            .putString("source", s.source.name)
            .putString("region", s.region.name)
            .putString("scope", s.scope.name)
            .putInt("kospiCount", s.kospiCount)
            .putInt("kosdaqCount", s.kosdaqCount)
            .putString("customTickers", s.customTickers.joinToString(","))
            .putBoolean("usLarge", s.usLarge)
            .putBoolean("usOtc", s.usOtc)
            .putString("usCustom", s.usCustom.joinToString(","))
            .putInt("minDropPct", s.minDropPct)
            .putInt("troughWindow", s.troughWindow)
            .putInt("maxReboundPct", s.maxReboundPct)
            .putString("myStocks", s.myStocks.joinToString(","))
            .putString("cond", s.cond.encode())
            .apply()
    }
}
