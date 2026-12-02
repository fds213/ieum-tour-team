import { useEffect, useState } from 'react'
import { getSiteSettings } from '../../api/content.js'

/**
 * 입금 계좌(bankAccount)를 보이려고 사이트 설정을 부른다 — 신청 완료(C-11)·예약 상세(C-13)의 입금 안내.
 * 돌려주는 값: undefined = 불러오는 중, null = 불러오지 못함(입금 안내에 계좌 대신 "담당자가 따로 안내"), 그 밖에는 SiteSettings
 */
export function useSiteSettings() {
  const [settings, setSettings] = useState(undefined)
  useEffect(() => {
    let ignore = false
    getSiteSettings()
      .then((data) => {
        if (!ignore) setSettings(data)
      })
      .catch(() => {
        if (!ignore) setSettings(null)
      })
    return () => {
      ignore = true
    }
  }, [])
  return settings
}
