// A-13 상품 이미지 편집. 저장 대상 세 칸을 사진 순서대로 비교한다.
export const isCover = (image) => image.imageType === 'THUMBNAIL'
export const batch = (images) => JSON.stringify(images.map(({ id, imageType, altText }) => [id, imageType, altText]))

/** 내가 올리거나 지운 한 장 외에 바뀐 내용이 있으면 편집본을 남기고 저장을 막는다. */
export function keepEdits(state, result, removed) {
  if (!state.base || !result.length) return { images: result }
  const before = state.base.filter((image) => image.id !== removed)
  const added = result.filter((item) => !before.some((image) => image.id === item.id))
  const existing = result.filter((item) => !added.includes(item))
  const conflict = state.conflict || added.length !== (removed === undefined ? 1 : 0) || batch(before) !== batch(existing)
  const images = state.images.filter((image) => existing.some((item) => item.id === image.id))
  for (const image of added) {
    if (isCover(image) && !images.some(isCover)) images.unshift(image)
    else images.push({ ...image, imageType: 'GALLERY' })
  }
  return { images, base: result, conflict }
}
