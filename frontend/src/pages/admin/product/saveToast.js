// 저장 완료 알림 상태 — 저장에 성공했을 때만 켜고, 그 밖의 모든 일(시간이 지남·입력·탭 이동·다시 저장)에는 끈다.
const TOAST_MS = 4000

/** 알림 문구('' 이면 꺼짐)를 다음 상태로 바꾼다. */
function toastReducer(current, action) {
  return action.type === 'show' ? action.message : ''
}

export { TOAST_MS, toastReducer }
