const nextPayment = { paymentType: 'DEPOSIT', amount: 50000, dueAt: '2020-01-03T10:00:00+09:00' }
export const reservation = {
  reservationNo: 'IE-DEMO-0011', status: 'REQUESTED', paymentStatus: 'UNPAID', paymentPlan: 'DEPOSIT',
  paymentMethod: 'CARD', cardPayment: { state: 'PAYABLE', payBy: 'RESERVATION_TOKEN' }, nextPayment,
  requestedAt: '2020-01-01T10:00:00+09:00', depositAmount: 50000, totalAmount: 100000, paidAmount: 0,
  balanceDueAt: '2099-11-23T23:59:59+09:00',
  departure: { departureDate: '2099-12-01', returnDate: '2099-12-01' }, travelers: [], payments: [], paxAdult: 1,
}
