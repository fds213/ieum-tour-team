// A-13 상품 이미지 편집. 저장 대상 세 칸을 사진 순서대로 비교한다.
export const snapshot = (images) => images.map(({ id, imageType, altText }) => ({ id, imageType, altText }))
export const samePhotos = (a, b) => JSON.stringify(snapshot(a)) === JSON.stringify(snapshot(b))
