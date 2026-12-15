// A-23 출발건 상세·명단 화면의 표시·확인 계산
import { formatDate } from '../../../utils/format.js'
import { ADMIN_DEPARTURE_STATUS_LABEL } from '../../../utils/labels.js'

// 출발건 가격 목록에서 성인(ADULT) 1인 가격을 꺼낸다
export function adultPriceOf(departure) {
  return departure?.prices?.find((item) => item.ageType === 'ADULT')?.price ?? null
}

// 예약 총액과 견줄 일반 입금(전체 입금에서 추가요금 제외)을 계산한다
export function generalPaidAmount(summary) {
  return (summary?.paidAmount ?? 0) - (summary?.extraPaidAmount ?? 0)
}

// 출발건 상태를 바꾸기 전 출발일과 바뀔 상태를 확인하는 문장을 만든다
export function statusChangeConfirmMessage(departureDate, targetStatus) {
  const statusLabel = ADMIN_DEPARTURE_STATUS_LABEL[targetStatus] ?? targetStatus
  return `${formatDate(departureDate)} 출발건을 ‘${statusLabel}’ 상태로 바꿀까요?`
}

// 링크·단추·입력칸 클릭이나 글자 선택 중이면 행 전체 클릭 이동을 건너뛴다
export function shouldIgnoreRowClick(target, selectionText) {
  return Boolean(target?.closest?.('a, button, input, select') || selectionText)
}
