import { ApiError } from '../api/client.js'
import { koreaIso } from '../utils/dates.js'
import { adminCategoriesMock, createAdminProductMock } from './product.js'

const STORE_KEY = 'ieum-admin-product-draft-mock-v1'
const TEXT_LIMITS = { productCode: 30, name: 200, summary: 300, countryRegion: 100 }
const NUMBER_LIMITS = {
  categoryId: [1, Number.MAX_SAFE_INTEGER],
  nights: [0, 2_147_483_647],
  days: [1, 2_147_483_647],
  defaultMinPax: [1, 2_147_483_647],
  defaultMaxPax: [1, 2_147_483_647],
  depositAmount: [0, Number.MAX_SAFE_INTEGER],
  depositRate: [1, 100],
  balanceDueDays: [0, 2_147_483_647],
  displayOrder: [-2_147_483_648, 2_147_483_647],
}
const CODES = {
  productType: ['PACKAGE', 'FREE', 'ACTIVITY'],
  regionType: ['DOMESTIC', 'OVERSEAS'],
  depositType: ['FIXED', 'RATE'],
  status: ['DRAFT', 'ON_SALE'],
}
const store = loadDrafts()

// 가짜 데이터 모드의 임시저장은 현재 브라우저 탭에 보관한다.
function loadDrafts() {
  try {
    const saved = JSON.parse(sessionStorage.getItem(STORE_KEY))
    if (Array.isArray(saved?.drafts) && Number.isSafeInteger(saved.nextId)) return saved
  } catch {
    // 저장소를 사용할 수 없으면 이번 실행의 메모리에서만 보관한다.
  }
  return { nextId: 1, drafts: [] }
}

// 임시저장 변경을 브라우저 탭에 남긴다.
function storeDrafts() {
  try {
    sessionStorage.setItem(STORE_KEY, JSON.stringify(store))
  } catch {
    // 브라우저 저장소가 가득 차도 메모리의 변경은 유지한다.
  }
}

// 관리자 카테고리 나무의 각 항목을 목록에 표시할 경로로 바꾼다.
function categoryPaths() {
  const paths = new Map()
  for (const root of adminCategoriesMock()) {
    paths.set(root.id, root.name)
    for (const child of root.children) paths.set(child.id, root.name + ' › ' + child.name)
  }
  return paths
}

// 등록 전 임시저장만 최근 저장순으로 읽는다.
export function adminProductDraftListMock({ page = 0, size = 20 } = {}) {
  const paths = categoryPaths()
  const rows = store.drafts
    .filter(({ productId }) => productId == null)
    .sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt) || b.id - a.id)
    .map(({ id, productCode, name, categoryId, updatedAt }) => ({
      id, productCode, name, updatedAt, categoryPath: paths.get(categoryId) ?? null,
    }))
  const number = Math.max(0, page)
  const pageSize = size >= 1 ? Math.min(size, 100) : 20
  return {
    content: rows.slice(number * pageSize, (number + 1) * pageSize),
    page: { number, size: pageSize, totalElements: rows.length, totalPages: Math.ceil(rows.length / pageSize) },
  }
}

// 등록 후에도 상품 번호를 확인할 수 있다.
export function adminProductDraftMock(id) {
  const draft = store.drafts.find((entry) => entry.id === Number(id))
  if (!draft) throw new ApiError(404, 'PRODUCT_DRAFT_NOT_FOUND', '상품 임시저장이 없습니다.')
  return draft
}

// 수정·삭제·등록은 연결된 상품 번호가 없는 임시저장에만 허용한다.
function unregisteredDraft(id) {
  const draft = adminProductDraftMock(id)
  if (draft.productId != null) {
    throw new ApiError(409, 'PRODUCT_DRAFT_REGISTERED', '이미 상품을 등록한 임시저장입니다.')
  }
  return draft
}

// 빈 값은 null로 저장하고, 넣은 값의 길이·범위·코드만 검사한다.
function draftValues(request) {
  const values = {}
  const errors = []
  for (const [field, max] of Object.entries(TEXT_LIMITS)) {
    const value = request[field]?.trim() || null
    values[field] = value
    if (value?.length > max) errors.push({ field, reason: max + '자 이하로 입력해 주세요.' })
  }
  for (const [field, [min, max]] of Object.entries(NUMBER_LIMITS)) {
    const value = request[field] ?? null
    values[field] = value
    if (value != null && (!Number.isSafeInteger(value) || value < min || value > max)) {
      errors.push({ field, reason: '입력 범위를 확인해 주세요.' })
    }
  }
  for (const [field, codes] of Object.entries(CODES)) {
    const value = request[field] ?? null
    values[field] = value
    if (value != null && !codes.includes(value)) {
      errors.push({ field, reason: '선택할 수 있는 값을 확인해 주세요.' })
    }
  }
  values.visible = request.visible ?? null
  if (values.categoryId != null && !categoryPaths().has(values.categoryId)) {
    errors.push({ field: 'categoryId', reason: '존재하는 카테고리를 선택해 주세요.' })
  }
  if (errors.length) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', errors)
  return values
}

// 빈 폼도 새 임시저장으로 보관한다.
export function createAdminProductDraftMock(request) {
  const values = draftValues(request)
  const id = store.nextId++
  const updatedAt = koreaIso()
  store.drafts.push({ ...values, id, updatedAt, productId: null })
  storeDrafts()
  return { id, updatedAt }
}

// 입력을 통째로 바꾸고 같은 번호와 저장 시각을 돌려준다.
export function updateAdminProductDraftMock(id, request) {
  const draft = unregisteredDraft(id)
  const updatedAt = koreaIso()
  Object.assign(draft, draftValues(request), { updatedAt })
  storeDrafts()
  return { id: draft.id, updatedAt }
}

// 등록되지 않은 임시저장을 목록과 저장소에서 지운다.
export function deleteAdminProductDraftMock(id) {
  const draft = unregisteredDraft(id)
  store.drafts = store.drafts.filter((entry) => entry.id !== draft.id)
  storeDrafts()
  return null
}

// 상품 등록이 성공한 경우에만 임시저장을 상품에 연결한다.
export function registerAdminProductMock(request) {
  const draft = request.draftId == null ? null : unregisteredDraft(request.draftId)
  const product = createAdminProductMock(request)
  if (draft) {
    draft.productId = product.id
    storeDrafts()
  }
  return product
}
