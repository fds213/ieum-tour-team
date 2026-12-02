/**
 * 관리자가 리치텍스트 편집기로 쓴 HTML(상품 소개·취소규정·공지 본문·약관·FAQ 답 등)을 그린다. 모양은 index.css 의 .rich-text.
 * 서버가 저장할 때 허용한 태그만 남긴다(docs/api/product.md 1장). 그래서 받은 그대로 그린다 —
 * 사용자가 입력한 다른 글(이름·요청사항 등)에는 쓰지 않는다(스크립트가 실행될 수 있다).
 * className 으로 바깥 여백 등을 더할 수 있다.
 */
function RichText({ html, className = '' }) {
  return <div className={`rich-text ${className}`} dangerouslySetInnerHTML={{ __html: html }} />
}

export { RichText }
