// C-04 상품 상세 — 고른 달·날짜·출발편과 그 달의 출발건. 명세: docs/api/product.md 「C-04 출발일」
import { useEffect, useState } from 'react'
import { getProductDepartures } from '../../api/product.js'
import { isDate, isMonth, koreaThisMonth } from '../../utils/dates.js'
import { idParam } from '../../utils/query.js'

/*
 * 고른 달·날짜·출발건은 화면 주소 뒤 값에 둔다(?month=2026-12&date=2026-12-24&departureId=…).
 * 출발일 선택 칸(DepartureCalendar.jsx)·일정의 날짜·휴대폰 아래 띠(ProductDetail.jsx)가 같은 출발편을 보도록
 * 상세 화면이 이 훅을 한 번 부르고 결과를 나눠 준다 — 출발건도 한 번만 부른다.
 */

/**
 * 달력이 보여 줄 달. 주소의 달이 이번 달부터 마지막 출발 달 사이면 그 달,
 * 아니면 예약할 수 있는 첫 달(그런 달이 없으면 이번 달).
 */
export function bookingMonth(departureMonths, requested, thisMonth) {
  const lastMonth = departureMonths.at(-1) ?? thisMonth
  return isMonth(requested) && requested >= thisMonth && requested <= lastMonth
    ? requested
    : (departureMonths[0] ?? thisMonth)
}

/** 고른 날짜. 그 달에 출발편이 있는 날일 때만 쓴다(없는 날이면 고르지 않은 것으로 보고 그 달 전체를 보인다) */
export function bookingDate(requested, departures) {
  return isDate(requested) && departures.some((d) => d.departureDate === requested) ? requested : undefined
}

/** 고른 출발편. 예약할 수 있는 출발건이어야 하고, 날짜를 골랐으면 그날의 출발건이어야 한다(주소가 어긋나면 고르지 않은 것으로 본다) */
export function selectedDeparture(departures, departureId, date) {
  if (departureId === undefined) return undefined
  return departures.find((d) => d.id === departureId && d.bookable && (!date || d.departureDate === date))
}

/**
 * 일정에 날짜를 붙일 첫날과 끝날({ startDate, endDate }). 고르지 않았으면 undefined.
 * 첫날: 고른 날짜(그날 출발편이 있을 때만 고른 것으로 본다), 날짜 없이 출발편만 골랐으면 그 출발일.
 * 끝날: 귀국일 — 일정의 일차 수는 상품의 박·일과 달라도 저장되므로(docs/api/product.md A-14) 귀국일 뒤 일차에는 날짜를 붙이지 않는다.
 * 출발편을 고르지 않았으면 그날 출발편 가운데 가장 이른 귀국일까지만 붙인다(어느 편이든 틀리지 않게).
 */
export function itineraryRange(departures, date, selected) {
  const startDate = date ?? selected?.departureDate
  if (!startDate) return undefined
  const endDate =
    selected?.returnDate ??
    departures
      .filter((d) => d.departureDate === startDate)
      .map((d) => d.returnDate)
      .sort()[0]
  return { startDate, endDate }
}

/**
 * 상품의 고른 달·날짜·출발편과 그 달의 출발건을 돌려준다. 달이 바뀔 때마다 그 달의 출발건을 부른다.
 * searchParams 는 react-router 의 useSearchParams() 값.
 * 돌려주는 값: month · departures(불러오는 중이면 []) · loading · error · retry()(다시 부르기) · date · selected
 */
export function useBookingSelection(product, searchParams) {
  // 출발건 응답 또는 오류를, 그것을 부른 달(key)과 함께 둔다
  const [loaded, setLoaded] = useState({ key: null, departures: [], error: null })
  const [retryCount, setRetryCount] = useState(0) // 「다시 시도」를 누를 때마다 1씩 늘려 다시 부른다

  const month = bookingMonth(product.departureMonths, searchParams.get('month'), koreaThisMonth())

  const requestKey = `${month}|${retryCount}`
  useEffect(() => {
    let ignore = false
    getProductDepartures(product.id, month)
      .then((departures) => {
        if (!ignore) setLoaded({ key: requestKey, departures, error: null })
      })
      .catch((error) => {
        if (!ignore) setLoaded({ key: requestKey, departures: [], error })
      })
    return () => {
      ignore = true
    }
  }, [requestKey, product.id, month])

  const loading = loaded.key !== requestKey
  const departures = loading ? [] : loaded.departures
  const date = bookingDate(searchParams.get('date'), departures)
  const selected = selectedDeparture(departures, idParam(searchParams.get('departureId')), date)

  return {
    month,
    departures,
    loading,
    error: loading ? null : loaded.error,
    retry: () => setRetryCount((n) => n + 1),
    date,
    selected,
  }
}
