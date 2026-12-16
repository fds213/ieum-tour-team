import { createElement } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Link, Route, Routes } from 'react-router-dom'
import { AdminRefundList } from '../../src/pages/admin/reservation/AdminRefundList.jsx'

const sendResult = window.fetch.bind(window)
const { promise: patch, resolve: finishPatch } = Promise.withResolvers()
const { promise: refreshedList, resolve: finishRefresh } = Promise.withResolvers()
const refund = {
  id: 91, reservationId: 5, reservationNo: 'IE-TEST-0005', reasonType: 'CUSTOMER',
  paidTotal: 35_000, cancelFee: 5000, refundAmount: 30_000, status: 'PENDING', refundedAt: null,
}
let patchCount = 0
let completed = false
let pendingReadsAfterCompletion = 0
const conflict = new URLSearchParams(location.search).has('conflict')

/** 완료 커밋과 그 뒤의 대기 목록 응답을 따로 지연시킨다. */
window.fetch = async (path, options) => {
  if (path === '/api/admin/refunds/91' && options.method === 'PATCH') {
    patchCount += 1
    await patch
    if (conflict) {
      return Response.json({ success: false, error: { code: 'REFUND_INVALID_STATUS', message: '이미 처리된 환불입니다.' } }, { status: 409 })
    }
    return Response.json({ success: true, data: { id: 91, status: 'DONE' } })
  }
  if (path.startsWith('/api/admin/refunds?') && options.method === 'GET') {
    const pending = new URL(path, location.origin).searchParams.get('status') === 'PENDING'
    if (pending && completed) {
      pendingReadsAfterCompletion += 1
      await refreshedList
    }
    const content = pending && !completed ? [refund] : []
    return Response.json({
      success: true,
      data: { content, page: { size: 20, number: 0, totalElements: content.length, totalPages: content.length } },
    })
  }
  throw new Error(`시험에 없는 요청: ${path}`)
}

/** 화면이 조회나 브라우저 이동 결과를 그릴 때까지 기다린다. */
async function until(predicate, message) {
  const deadline = Date.now() + 5_000
  while (!predicate()) {
    if (Date.now() > deadline) throw new Error(message)
    await new Promise((resolve) => setTimeout(resolve, 20))
  }
}

/** 오래된 대기 목록이 먼저 그려지는 히스토리 이동을 재현한다. */
async function run() {
  document.cookie = 'XSRF-TOKEN=test'
  history.replaceState(null, '', '/admin/refunds?status=DONE')
  const root = document.getElementById('root')
  createRoot(root).render(createElement(BrowserRouter, null,
    createElement(Link, { to: '/admin/reservations' }, '예약 목록'),
    createElement(Routes, null,
      createElement(Route, { path: '/admin/reservations', element: createElement('h1', null, '예약 목록 화면') }),
      createElement(Route, { path: '/admin/refunds', element: createElement(AdminRefundList) }))))
  const button = () => root.querySelector('[aria-label="환불 91번 이체 확인"]')
  await until(() => root.textContent.includes('환불 완료 건이 없습니다.'), '완료 탭이 표시되지 않았습니다.')
  root.querySelector('a[href="/admin/refunds"]').click()
  await until(button, '대기 행이 표시되지 않았습니다.')
  if (root.querySelector('a[href="/admin/reservations/5"]').target !== '_blank') {
    throw new Error('실제 API 모드의 예약 링크가 새 탭을 열지 않습니다.')
  }
  button().click()
  await until(() => root.querySelector('dialog:modal'), '이체 확인 창이 열리지 않았습니다.')
  document.getElementById('refundBank').value = '예시은행'
  document.getElementById('refundHolder').value = '예시예약자'
  document.getElementById('refundAccount').value = '00001234'
  root.querySelector('dialog form').requestSubmit()
  await until(() => patchCount === 1, '완료 요청이 나가지 않았습니다.')

  history.back()
  await until(() => root.textContent.includes('환불 완료 건이 없습니다.') && !root.querySelector('dialog'),
    '뒤로 이동해 완료 탭을 열지 못했습니다.')
  history.forward()
  await until(button, '앞으로 이동해 대기 행을 열지 못했습니다.')
  button().click()
  const blockedBeforeResponse = button().disabled && !root.querySelector('dialog')
  if (!blockedBeforeResponse) return { blockedBeforeResponse, patchCount }

  root.querySelector('a[href="/admin/reservations"]').click()
  await until(() => root.textContent.includes('예약 목록 화면') && !button(), '환불 목록에서 나가지 못했습니다.')
  history.back()
  await until(button, '예약 목록에서 환불 대기로 돌아오지 못했습니다.')
  button().click()
  const blockedAfterRemount = button().disabled && !root.querySelector('dialog')
  if (!blockedAfterRemount) return { blockedBeforeResponse, blockedAfterRemount, patchCount }

  completed = true
  finishPatch()
  await until(() => pendingReadsAfterCompletion > 0, '완료 뒤 현재 목록을 다시 읽지 않았습니다.')
  const staleRowHidden = !button()
  finishRefresh()
  await until(() => root.textContent.includes('환불 대기 건이 없습니다.'), '완료한 행이 목록에 남았습니다.')
  return { blockedBeforeResponse, blockedAfterRemount, patchCount, pendingReadsAfterCompletion, staleRowHidden }
}

const result = await run().catch((error) => ({ error: error.stack }))
await sendResult('/__reservation-test-result', { method: 'POST', body: JSON.stringify(result) })
