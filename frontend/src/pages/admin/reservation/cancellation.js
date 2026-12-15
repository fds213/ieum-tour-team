// A-31 상세 재조회와 직접 거절·취소

/** 앞서 받은 상세가 화면에 남아 있어도 최신 조회가 성공해야 다시 처리할 수 있다. */
export function detailState(loaded, retry) {
  const pending = loaded.retry !== retry
  return { pending, blocked: pending || !!loaded.error }
}

/** 최신 상세를 읽기 전이나 받은 돈이 있을 때는 이전 화면 값으로 처리할 수 없다. */
export function directActions({ status, paidAmount }, blocked) {
  if (blocked || paidAmount !== 0) return []
  if (status === 'REQUESTED') return ['REJECTED', 'CANCELLED']
  return status === 'CONFIRMED' ? ['CANCELLED'] : []
}
