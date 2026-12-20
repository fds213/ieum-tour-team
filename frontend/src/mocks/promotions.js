import { addDays } from '../utils/dates.js'

// 모의 모드에서만 전시용 혜택과 기간을 채운다.
export function exhibitionExamples(today) {
  const period = { start: addDays(today, -4), end: addDays(today, 14) }
  return new Map([
    [1, { description: '가까운 여행지부터 둘러보는 추천 일정', benefit: '예시 혜택 · 객실 업그레이드', ...period }],
    [2, { description: '부담 없이 떠나는 짧은 여행', benefit: '예시 혜택 · 여행용품 제공', ...period }],
  ])
}

// 한국 날짜를 기준으로 진행 중·예정·종료를 각각 시험할 수 있는 가짜 이벤트다.
export function eventExamples(today) {
  return [
    { id: 'jeju-trip', title: '제주 여행 준비 이벤트', image: '/home/a/card-08.webp', start: addDays(today, -4), end: addDays(today, 5) },
    { id: 'osaka-week', title: '오사카 여행 주간', image: '/home/a/card-10.webp', start: addDays(today, 7), end: addDays(today, 14) },
    { id: 'coastal-weekend', title: '주말 바다 여행 이벤트', image: '/home/a/card-21.webp', start: addDays(today, -14), end: addDays(today, -2) },
  ]
}
