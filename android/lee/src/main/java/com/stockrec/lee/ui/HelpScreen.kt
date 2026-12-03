package com.stockrec.lee.ui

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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        SectionTitle("주식추천_LEE 는?")
        Text(
            "기아·LG전자·엑스게이트·주성엔지니어링·두산에너빌리티·미래에셋증권 차트처럼 " +
                "'크게 떨어진 뒤 바닥을 찍고 막 오르기 시작한' 종목을 일봉 기준으로 찾습니다. " +
                "추세선 채널을 쓰는 주식추천_YONG 과는 별개의 앱입니다.",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("① 급락 후 반등 초입 (모두 충족)")
        Text(
            "• 급락: 바닥 이전 100일 안의 최고가에서 30% 이상 하락\n" +
                "• 최근 바닥: 최근 25일 안의 최저가가 바닥이고, 그 뒤로 하루 이상 지남\n" +
                "• 반등: 현재가가 바닥보다 5% ~ 50% 높음\n" +
                "• 초입: 현재가가 고점의 80% 이하 (아직 많이 오르지 않음)",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("② 보조지표 상승 전환")
        Text(
            "• 스토캐스틱 오실레이터(12,26,9) > 0 이고 2일 전보다 상승\n" +
                "   (Fast %K(12)에 MACD 방식 12·26·9 적용)\n" +
                "• MACD 오실레이터(12,26,9) > 0 이고 2일 전보다 상승\n" +
                "• CCI(9) 가 시그널(9) 위 (CCI −100 이상)\n" +
                "• 스토캐스틱 매수 신호: 최근 10일 안에 Slow %K(12,5)가 %D(5)를 아래에서 위로 돌파 (%K 50 미만, 차트의 ▲)",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("③ 기준 6종목과의 유사도 (0~100점)")
        Text(
            "스크린샷 6종목의 공통 특징과 얼마나 닮았는지 점수로 매깁니다.\n" +
                "• 하락폭 20점: 고점 대비 45~62% 하락이면 만점\n" +
                "• 반등폭 20점: 바닥 대비 13~33% 반등이면 만점\n" +
                "• 60일선 아래 15점: 현재가가 60일선의 67~96%\n" +
                "• 매수 신호 신선도 15점: 스토캐스틱 매수 신호가 7일 안\n" +
                "• 스토캐스틱 초입 15점: 오실레이터가 막 양수로 전환 (1.5~8)\n" +
                "• CCI 상향 15점: CCI 가 시그널 위이고 30~160",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("④ 조건검색 실시간 포착 (국내, '조건검색' 탭)")
        Text(
            "결합식: A and B and C and D and (E or F) and G and H\n" +
                "• A: [일]0봉전 이격도(20) 0이상 95이하 (상한 조절)\n" +
                "• B: [일]0봉전 이격도(20) 1봉 연속상승 (오늘 > 어제)\n" +
                "• C: [일]0봉전 이격도(20) 95 상향돌파 (어제 95 미만 → 오늘 95 이상, 기준 조절)\n" +
                "• D: 종가 1,000 ~ 99,999,999원\n" +
                "• E: 최근 10일 중 5일 이상 외국인 순매수 (일수 조절, OR 그룹)\n" +
                "• F: 최근 10일 중 5일 이상 기관 순매수 (일수 조절, OR 그룹)\n" +
                "• G: 거래대금 50,000백만(500억) ~ 1조원 (하한 조절)\n" +
                "• H: 거래량 100만주 이상 (하한 조절)\n" +
                "각 조건은 스위치로 끌 수 있고, 꺼진 조건은 통과로 봅니다. 이격도(20) = 종가 ÷ 20일 이동평균 × 100 (소수 둘째 자리 반올림).\n" +
                "⚠ A(≤95)와 C(95 상향돌파)를 함께 쓰면 이격도가 정확히 95.00에 안착한 종목만 남습니다. " +
                "'조건 A 해제하기' 또는 'A 상한 96.0 완화' 버튼으로 비교해 보세요.\n" +
                "• 2. 포착종목: 조건을 모두 통과한 종목 / 전체 O/X 진단표: 감시대상 전체의 A~H 통과 여부 ('A만 초과탈락' 표시)\n" +
                "• 3. 종목차트: 일봉 + 이동평균, 이격도(20) 차트(기준선·상향돌파 지점), 보조지표, 최근 10영업일 외국인·기관 순매수 O/X 칸, 거래대금·거래량\n" +
                "감시대상은 서버가 장중 매시간·장 마감 후 시장 전체에서 거래가 활발한 종목을 골라 수급까지 받아 둔 목록이고, " +
                "↻(실시간 갱신)을 누르면 이격도가 기준 근처인 종목만 지금 시세로 다시 받습니다. 수급은 네이버 증권 투자자별 매매동향.",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("등급")
        Text(
            "• 강 매수: ① 모두 + ② 4개 모두 + ③ 85점 이상\n" +
                "• 매수: ① 모두 + ② 3개 이상 + ③ 70점 이상\n" +
                "• 관심: ① 모두 충족하지만 ②·③ 부족\n" +
                "• 강 매도 · 매도 (내 주식 평가): 최근 100일 저점에서 30% 이상 오른 뒤 25일 안의 고점에서 5% 이상 내려오고, " +
                "보조지표 하락 전환 4개 · 3개 (오실레이터 2개 음수·하락, CCI 시그널 아래, 스토캐스틱 매도 신호 ▼)\n" +
                "• 관망: 그 외",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("차트")
        Text(
            "캔들 + 20일(노랑)·60일(초록)·200일(파랑) 이동평균, ▲ 스토캐스틱 매수 신호, ▼ 매도 신호, 점선은 고점·바닥. " +
                "아래로 스토캐스틱 오실레이터, MACD 오실레이터, CCI(주황)·시그널(보라).",
            style = MaterialTheme.typography.bodySmall,
        )

        SectionTitle("데이터")
        Text(
            "국내: 네이버 금융 공개 시세 / 해외: Yahoo Finance 공개 시세. " +
                "'전체 종목'은 매일 장 마감 후 서버(GitHub Actions)가 시장 전체를 스캔한 결과(lee-scan-latest)를 받아 후보만 최신 시세로 다시 확인합니다. " +
                "공식 Open API가 아니므로 형식이 바뀌면 동작하지 않을 수 있습니다.",
            style = MaterialTheme.typography.bodySmall,
        )

        SectionTitle("유의 사항")
        Text(
            "급락한 종목은 반등하다가도 다시 하락할 수 있습니다. 과거 가격만으로 기계적으로 고른 참고 정보이며 투자 권유가 아닙니다. " +
                "모든 투자 판단과 책임은 본인에게 있습니다.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(24.dp))
    }
}
