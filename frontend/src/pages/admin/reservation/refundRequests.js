import { useSyncExternalStore } from 'react'

const requests = new Map()
const listeners = new Set()

function subscribe(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

function publish(key, state) {
  requests.set(key, state)
  listeners.forEach((listener) => listener())
}

/** 요청 본문 없이 현재 탭에서 진행 상태와 표시할 결과만 읽는다. */
export function useRefundRequest(key) {
  return useSyncExternalStore(subscribe, () => requests.get(key) ?? null, () => null)
}

/** 화면 이동과 같은 틱의 재제출에도 요청은 한 번만 시작한다. */
export function startRefundRequest(key, pendingId) {
  if (requests.get(key)?.pendingId != null) return false
  publish(key, { ...requests.get(key), pendingId })
  return true
}

/** 입력 오류만 있으면 이전 조회 기준은 유지하고 진행 상태를 푼다. */
export function finishRefundRequest(key, result) {
  publish(key, { pendingId: null, result: result ?? requests.get(key).result })
}
