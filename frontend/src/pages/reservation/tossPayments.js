// C-11·C-13 테스트 결제. 통합 창에서 다른 간편결제를 고르지 않도록 한 카드사로 바로 간다.
export const TEST_CARD = { name: '농협카드', code: '91' }
let loading

// 첫 클릭에서만 스크립트를 붙이고, 실패한 경우에만 다음 클릭에서 다시 불러온다.
export function loadTossPayments() {
  if (loading) return loading
  loading = new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = 'https://js.tosspayments.com/v2/standard'
    script.referrerPolicy = 'no-referrer'
    const timer = setTimeout(fail, 15000)
    // 실패한 스크립트와 대기 시간을 치운다.
    function fail() {
      clearTimeout(timer)
      script.onload = script.onerror = null
      script.remove()
      reject(new Error('결제창을 불러오지 못했습니다.'))
    }
    script.onload = () => {
      if (typeof window.TossPayments !== 'function') return fail()
      clearTimeout(timer)
      resolve(window.TossPayments)
    }
    script.onerror = fail
    document.head.append(script)
  }).catch((error) => {
    loading = undefined
    throw error
  })
  return loading
}

// 예약자 정보와 예약번호를 보내지 않는다. 돌아올 때도 같은 탭에서 주문을 확인한다.
export function openCardPayment(TossPayments, { clientKey, amount, orderId, orderName }) {
  const payment = TossPayments(clientKey).payment({ customerKey: TossPayments.ANONYMOUS })
  const base = location.origin + '/reservations/card-payment'
  return payment.requestPayment({
    method: 'CARD', amount: { currency: 'KRW', value: amount }, orderId, orderName,
    successUrl: base + '/success', failUrl: base + '/fail', windowTarget: 'self',
    card: { useEscrow: false, flowMode: 'DIRECT', useCardPoint: false, useAppCardOnly: false, cardCompany: TEST_CARD.code },
  })
}
