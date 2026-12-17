/** 같은 분류가 차지하던 자리에만 질문을 다시 넣는다. */
export function moveFaq(faqs, category, from, to) {
  const items = faqs.filter((faq) => faq.category === category)
  if (from === to || !items[from] || !items[to]) return faqs

  const [moved] = items.splice(from, 1)
  items.splice(to, 0, moved)
  let next = 0
  return faqs.map((faq) => faq.category === category ? items[next++] : faq)
}

/** 뒤 분류의 질문만 앞 분류의 첫 질문 바로 앞으로 옮긴다. */
export function moveFaqCategory(faqs, earlier, later) {
  const moved = faqs.filter((faq) => faq.category === later)
  const remaining = faqs.filter((faq) => faq.category !== later)
  const target = remaining.findIndex((faq) => faq.category === earlier)
  if (!moved.length || target < 0) return faqs

  return [...remaining.slice(0, target), ...moved, ...remaining.slice(target)]
}
