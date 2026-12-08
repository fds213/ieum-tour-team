// 시험: 린트 규칙이 실패하는지 보려고 일부러 어긴 파일(다음 커밋에서 되돌림)
import { api } from '../api/client.js'

export function LintRuleCheck({ name }) {
  fetch('/api/products')
  api.get('/api/products')
  return <div dangerouslySetInnerHTML={{ __html: name }} />
}
