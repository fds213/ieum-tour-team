import { addDays } from '../utils/dates.js'

// 기획전·이벤트(C-05·C-06)의 예시. 이벤트는 진행 중·예정·종료가 하나씩 나오게 한국 날짜에 맞춰 기간을 잡는다.
export function promotionDemoMock(today) {
  const period = (from, to) => ({ start: addDays(today, from), end: addDays(today, to) })
  return {
    exhibitions: { 1: { description: '가까운 여행지부터 둘러보는 추천 일정', benefit: '예시 혜택 · 객실 업그레이드', ...period(-4, 14) } },
    events: [
      { id: 'jeju-trip', title: '제주 여행 준비 이벤트', image: '/home/a/card-08.webp', ...period(-4, 5) },
      { id: 'osaka-week', title: '오사카 여행 주간', image: '/home/a/card-10.webp', ...period(7, 14) },
      { id: 'coastal-weekend', title: '주말 바다 여행 이벤트', image: '/home/a/card-21.webp', ...period(-14, -2) },
    ],
  }
}
