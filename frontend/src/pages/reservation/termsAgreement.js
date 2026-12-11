// C-10 예약 신청서의 약관 동의. 서버는 지금 시행 중인 최신 판의 번호만 받는다(docs/api/content.md 「약관 동의 기록」).
// 신청서를 열어 둔 사이 새 판이 시행되면 서버가 옛 판 번호를 agreedTermIds 칸 오류로 거절한다 — 그때 약관을 다시 불러온다.

/** 동의한 약관 번호 가운데 지금 신청서에 보이는 판의 번호만 고른다. 다시 불러와 사라진 옛 판 번호는 보내지 않는다 */
export function agreedTermIdsOf(terms, agreed) {
  return terms.filter((term) => agreed.has(term.id)).map((term) => term.id)
}

/** 서버가 약관 동의를 거절했는지(fieldErrors 에 agreedTermIds 가 있는지) */
export function termsRejected(fieldErrors) {
  return fieldErrors.some((error) => error.field === 'agreedTermIds')
}
