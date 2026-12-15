import { AGE_TYPES } from '../../utils/estimate.js'
import { AGE_TYPE_LABEL } from '../../utils/labels.js'

// 인원을 성인, 아동, 유아 순으로 한 줄에 표시한다
export function paxSummary(pax) {
  return AGE_TYPES.filter((ageType) => pax[ageType] > 0)
    .map((ageType) => `${AGE_TYPE_LABEL[ageType]} ${pax[ageType]}명`)
    .join(' · ')
}

// 서버가 내려 준 예약 상세의 연령별 인원으로 표시 문구를 만든다
export function reservationPaxSummary({ paxAdult, paxChild, paxInfant }) {
  return paxSummary({ ADULT: paxAdult, CHILD: paxChild, INFANT: paxInfant })
}
