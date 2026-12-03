import { useEffect } from 'react'

/** 사이트 이름. 브라우저 탭 제목은 "화면 이름 | 이음여행" 모양이다 */
const SITE_NAME = '이음여행'

/**
 * 브라우저 탭 제목을 "title | 이음여행" 으로 바꾸고, 화면을 떠나면 "이음여행" 으로 되돌린다.
 * title 이 비어 있으면(아직 불러오는 중) 사이트 이름만 보인다.
 */
export function usePageTitle(title) {
  useEffect(() => {
    document.title = title ? `${title} | ${SITE_NAME}` : SITE_NAME
    return () => {
      document.title = SITE_NAME
    }
  }, [title])
}
