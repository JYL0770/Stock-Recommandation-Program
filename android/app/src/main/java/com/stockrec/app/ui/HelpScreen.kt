package com.stockrec.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun HelpScreen(contentPadding: PaddingValues) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        SectionTitle("추세선 긋는 방법")
        Text(
            "1. 지지선: 과거 최저가와 최근 최저가를 잇는 선. 과거 최저가는 이 선이 중간 가격을 뚫지 않는 가장 오래된 저점입니다.\n" +
                "2. 평행선: 과거 최저가 바로 앞(주봉 8주 / 일봉 20일)의 최고가를 지나는 같은 기울기 선. 지지선 ~ 평행선이 기본 채널입니다.\n" +
                "3. 가격이 지지선 아래로 내려가면 반등(저점 확정: 주봉 3주 / 일봉 5일)하기 전까지 선을 바꾸지 않고 그대로 연장합니다. " +
                "반등하면 과거 최저가와 반등 저점을 다시 잇습니다.\n" +
                "4. 종가와 저가가 모두 맨 위 선을 넘었다가 꺾여 내려오면 같은 기울기 선을 그 고점에 하나 더 긋습니다. " +
                "추가된 선은 위에서부터 1차, 2차, … 매수·매도 기준선입니다.\n" +
                "일봉은 최근 1년, 주봉은 최근 3년에서 선을 찾습니다.",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("차트별 판정 (마지막 봉)")
        Text(
            "매수권 = 바로 아래 추세선을 넘기 시작 (최근 3주 / 5일 안에 그 선 아래 종가가 있었고, 지금 종가는 선 위)\n" +
                "• 매수권: 지지선을 넘기 시작 / 평행선 매수권: 평행선을 넘기 시작 / i차 매수권: i차 선을 넘기 시작\n" +
                "• 매도권: 종가가 지지선 아래 / i차 매도권: i차 선을 종가로 깨고 아직 반등 없음\n" +
                "• 채널 안 · 평행선 위 · i차 선 위: 선 위에 있지만 넘기 시작한 것은 아님 / 채널 위: 맨 위 선보다 위 (매수권 아님)\n" +
                "• 종목 차트는 추세선 기울기가 기준(기본: 주봉 30°)을 넘어야 매수권으로 인정. 기울기 = 최근 120봉을 정사각형 차트에 띄웠을 때의 각도",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("종합 판정 (추천 탭)")
        Text(
            "종목 일봉·주봉 + 지수 일봉·주봉 4개 차트 기준 (i차 매수권·매도권도 매수권·매도권으로 셉니다)\n" +
                "• 강 매수권: 4개 모두 매수권 / 약 매수권: 종목 일봉·주봉 모두 매수권\n" +
                "• 강 매도권: 4개 모두 매도권 / 약 매도권: 종목 일봉·주봉 모두 매도권\n" +
                "지수는 코스피 종목은 코스피, 코스닥 종목은 코스닥, 미국은 나스닥 상장 → 나스닥 종합, 그 외 → S&P 500.",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("내 주식 평가 탭")
        Text(
            "종목명이나 코드로 검색해 추가하면 최신 시세로 평가합니다.\n" +
                "• 강 매수권: 종목·지수의 일봉·주봉 4개 차트 모두 매수권\n" +
                "• 약 매수권: 종목 일봉·주봉 모두 매수권 (지수는 미충족)\n" +
                "• 강 매도권: 4개 차트 모두 종가·저가가 지지선 아래\n" +
                "• 약 매도권: 종목 일봉·주봉 모두 종가·저가가 지지선 아래\n" +
                "• 관망: 그 외 (각 차트 상태는 카드에 표시)",
            style = MaterialTheme.typography.bodySmall,
        )

        SectionTitle("비교 지수")
        Text(
            "국내: 코스피 종목 → 코스피, 코스닥 종목 → 코스닥\n" +
                "해외: 나스닥 상장 종목 → 나스닥 종합, NYSE 상장 종목 → S&P 500\n" +
                "장외시장(OTC·핑크시트) 종목은 대표 지수가 없어 S&P 500 을 기준으로 봅니다.",
            style = MaterialTheme.typography.bodySmall,
        )

        SectionTitle("데이터 출처")
        Text(
            "국내: 네이버 금융 공개 시세(수정주가 일봉). 기본은 코스피·코스닥 시가총액 상위 종목.\n" +
                "해외: Yahoo Finance 공개 시세(분할 반영 일봉). 기본은 미국 대형주와 OTC·핑크시트 종목(해외 대형주 ADR, " +
                "패니메이·프레디맥 등)이며, 설정에서 원하는 심볼을 직접 추가할 수 있습니다.\n\n" +
                "별도 서버나 API 키 없이 휴대폰 안에서 직접 계산하며, 받은 데이터는 휴대폰에만 저장됩니다. " +
                "두 출처 모두 공식 Open API가 아니라서 형식이 바뀌면 동작하지 않을 수 있으니 개인적인 참고 용도로만 사용하세요. " +
                "핑크시트 종목은 거래가 드물어 시세가 불규칙할 수 있습니다.",
            style = MaterialTheme.typography.bodySmall,
        )

        SectionTitle("유의 사항")
        Text(
            "추세선은 과거 가격만으로 기계적으로 그은 것이며 투자 권유가 아닙니다. " +
                "뉴스·실적·수급 등은 반영되지 않습니다. 모든 투자 판단과 책임은 본인에게 있습니다.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(24.dp))
    }
}
