import assert from 'node:assert/strict'
import { mock, test } from 'node:test'
import * as client from '../src/api/client.js'
import * as product from '../src/mocks/product.js'

// 가짜 명단과 예약에 수식처럼 보이는 값을 넣고 화면에서 부르는 함수로 CSV를 받는다.
const traveler = { reservationId: 1, name: '=1+1', ageType: 'ADULT', birthDate: '2000-01-01', gender: 'FEMALE' }
const reservation = {
  id: 1,
  status: 'CONFIRMED',
  bookerName: '＝2+2',
  bookerPhone: '01000000000',
  customerRequest: '  =IF(1,"예","아니요")',
  singleRoomQty: 2,
}
mock.module('../src/api/client.js', {
  exports: { ...client, isMocked: () => true },
})
mock.module('../src/mocks/product.js', {
  exports: {
    ...product,
    adminDepartureRosterMock: () => ({
      travelers: [traveler, { ...traveler, name: '김동행' }, { ...traveler, reservationId: 2, name: '박여행' }],
    }),
    adminDepartureReservationsMock: (id, { forRosterFile }) => ({
      content: [
        { ...reservation, singleRoomQty: forRosterFile ? reservation.singleRoomQty : null },
        { ...reservation, id: 2, singleRoomQty: null, customerRequest: null },
      ],
      page: { totalPages: 1 },
    }),
  },
})

const { downloadAdminDepartureRosterFile } = await import('../src/api/product.js')
const { blob } = await downloadAdminDepartureRosterFile(1, 'csv')

test('가짜 CSV는 =·전각 ＝·앞 공백이 있는 수식을 막은 뒤 큰따옴표로 감싼다', async () => {
  const [, row] = (await blob.text()).split('\r\n')
  assert.equal(row, `1,1,예약확정,'=1+1,성인,2000-01-01,여,01000000000,'＝2+2,01000000000,"'  =IF(1,""예"",""아니요"")",,2`)
})

test('가짜 CSV의 13번째 칸은 같은 일행에 1인실 수량을 반복하고 고르지 않은 일행은 비운다', async () => {
  const [header, first, second, third, end] = (await blob.text()).split('\r\n')
  assert.equal(header, '번호,일행,예약상태,이름,구분,생년월일,성별,휴대폰,예약자,예약자 휴대폰,요청사항,객실,1인실')
  assert.match(first, /^1,1,.*,,2$/)
  assert.match(second, /^2,1,예약확정,김동행,.*,,2$/)
  assert.match(third, /^3,2,예약확정,박여행,.*,,,$/)
  assert.equal(end, '')
})

test('가짜 CSV는 UTF-8 BOM으로 시작하고 마지막 줄까지 CRLF로 끝낸다', async () => {
  const bytes = new Uint8Array(await blob.arrayBuffer())
  assert.deepEqual([...bytes.slice(0, 3)], [0xef, 0xbb, 0xbf])
  assert.match(await blob.text(), /^([^\r\n]+\r\n){4}$/)
})
