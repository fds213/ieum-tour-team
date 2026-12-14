// A-49 관리자 사이트 설정
import { useEffect, useState } from 'react'
import { getAdminSiteSettings, updateAdminSiteSettings } from '../../../api/content.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { SNS_LABEL } from '../../../utils/labels.js'
import { siteSettingsRequest } from './siteSettingsForm.js'
import styles from './AdminSiteSettings.module.css'

/** 설정을 읽은 뒤에만 편집 폼을 연다. */
export function AdminSiteSettings() {
  const [settings, setSettings] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let active = true
    getAdminSiteSettings().then(
      (data) => { if (active) setSettings(data) },
      (error) => { if (active) setError(error) },
    )
    return () => { active = false }
  }, [retry])

  if (error) return <ErrorMessage error={error} onRetry={() => { setError(null); setRetry(retry + 1) }} />
  return settings ? <SettingsForm initial={settings} /> : <Loading />
}

/** 저장에 실패해도 입력 중인 값을 보존하고 처음 잘못된 칸으로 이동한다. */
function SettingsForm({ initial }) {
  const [form, setForm] = useState(initial)
  const [original, setOriginal] = useState(initial)
  const [errors, setErrors] = useState({})
  const [message, setMessage] = useState('')
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)

  /** 값이 바뀌면 이전 저장 결과를 지운다. */
  function change(key, value) {
    const next = { ...form, [key]: value }
    setForm(next)
    setSaved(false)
    setMessage('')
    if (Object.keys(errors).length) {
      const remaining = siteSettingsRequest(next).errors
      setErrors(Object.fromEntries(Object.entries(errors).filter(([field]) =>
        !(field === key || field.startsWith(key + '.') || field.startsWith(key + '[')) || remaining[field])))
    }
  }

  /** 저장 버튼에서 멀리 떨어진 칸의 오류도 바로 보이게 한다. */
  function showErrors(fields, message) {
    setErrors(fields)
    setMessage(message)
    requestAnimationFrame(() => document.getElementById('site-' + Object.keys(fields)[0])?.focus())
  }

  /** 편집한 값 전체를 한 번에 저장한다. */
  async function save(event) {
    event.preventDefault()
    if (saving) return
    const { request, errors } = siteSettingsRequest(form)
    if (Object.keys(errors).length) return showErrors(errors, '표시된 칸을 확인해 주세요.')
    setSaving(true)
    setSaved(false)
    setMessage('')
    try {
      // 오래 열어 둔 폼으로 다른 관리자가 고친 계좌 등을 덮지 않도록 먼저 확인한다.
      const current = await getAdminSiteSettings()
      if (JSON.stringify(current) !== JSON.stringify(original)) {
        setMessage('저장된 설정이 달라졌습니다. 입력값을 따로 적어 두고 새로고침한 뒤 확인해 주세요.')
        return
      }
      const updated = await updateAdminSiteSettings(request)
      setOriginal(updated)
      setForm(updated)
      setSaved(true)
    } catch (error) {
      const fields = Object.fromEntries((error.fieldErrors ?? []).map(({ field, reason }) => [field, reason]))
      showErrors(fields, error.message)
    } finally {
      setSaving(false)
    }
  }

  /** 일반 칸과 계좌의 세 칸을 같은 모양으로 그린다. */
  function input(key, label, { hint, ...props } = {}) {
    const bank = key.startsWith('bankAccount.')
    const field = bank ? key.split('.')[1] : key
    const value = bank ? form.bankAccount?.[field] : form[key]
    const id = 'site-' + key
    return (
      <Field id={id} label={label} required={props.required} hint={hint} error={errors[key]}>
        <TextInput id={id} value={value ?? ''} error={errors[key]} {...props}
          onChange={({ target }) => bank
            ? change('bankAccount', { ...form.bankAccount, [field]: target.value })
            : change(key, target.value)} />
      </Field>
    )
  }

  return (
    <form className={styles.page} onSubmit={save} noValidate>
      <header className={styles.bar}>
        <h1>사이트 설정</h1>
        <a href="/" target="_blank" rel="noopener noreferrer">사이트에서 보기 ↗</a>
      </header>
      <fieldset className={styles.layout} disabled={saving}>
        <div className={styles.sections}>
          <section className={styles.card}>
            <h2>로고·사업자 정보</h2>
            <div className={styles.grid}>
              {input('companyName', '상호', { required: true })}
              {input('ceoName', '대표자')}
              {input('logoUrl', '로고 주소', { placeholder: 'https://', inputMode: 'url' })}
              {input('businessNo', '사업자등록번호')}
              {input('tourismBusinessNo', '관광사업자 등록번호')}
              {input('mailOrderBusinessNo', '통신판매업 신고번호')}
            </div>
            {input('address', '주소')}
            {input('guaranteeInsurance', '보증보험', { placeholder: '보험사, 증권번호, 금액, 기간' })}
          </section>
          <section className={styles.card}>
            <h2>상담 안내</h2>
            <div className={styles.grid}>
              {input('phone', '상담 전화', { inputMode: 'tel' })}
              {input('businessHours', '상담 시간', { placeholder: '평일 09:00–18:00' })}
              {input('lunchHours', '점심시간', { placeholder: '12:00~13:00', hint: '현재 고객 화면에는 상담 시간만 표시됩니다.' })}
            </div>
            <div className={styles.pair}>
              {input('email', '이메일', { inputMode: 'email' })}
              {input('kakaoChannelUrl', '카카오톡 채널 주소', { placeholder: 'https://', inputMode: 'url' })}
            </div>
          </section>
          <section className={styles.card}>
            <h2>입금 계좌</h2>
            <p>세 칸을 모두 채우거나 모두 비워 주세요.</p>
            <div className={styles.grid}>
              {input('bankAccount.bankName', '은행명')}
              {input('bankAccount.accountNo', '계좌번호')}
              {input('bankAccount.accountHolder', '예금주')}
            </div>
          </section>
          <Links name="relatedLinks" rows={form.relatedLinks} errors={errors} change={change} />
          <Links name="snsLinks" rows={form.snsLinks} errors={errors} change={change} />
        </div>
        <section className={styles.card}>
          <h2>운영 설정</h2>
          {input('domesticFullPaymentLimitAmount', '국내 상품 전액 결제 기준 금액(원)', {
            inputMode: 'numeric', placeholder: '미설정',
            hint: '예약 총액이 이 금액 이하면 전액 결제만 가능합니다. 비우면 금액 기준을 적용하지 않습니다.',
          })}
          {input('unpaidReleaseDays', '미입금 자리 해제 기간(일)', {
            required: true, inputMode: 'numeric', hint: '현재 예약에는 저장한 값과 관계없이 2일이 적용됩니다.',
          })}
          <div className={styles.bar}>유아 좌석 점유 <strong>{form.infantOccupiesSeat ? '포함' : '미포함'} · 읽기 전용</strong></div>
        </section>
      </fieldset>
      <div className={styles.footer}>
        {message && <Notice>{message}</Notice>}
        {saved && <Notice tone="info">사이트 설정을 저장했습니다.</Notice>}
        <button type="submit" disabled={saving}>{saving ? '저장 중…' : '저장'}</button>
      </div>
    </form>
  )
}

/** 관련 링크와 SNS는 각각 배열 순서대로 표시하고 저장한다. */
function Links({ name, rows, errors, change }) {
  const sns = name === 'snsLinks'
  const title = sns ? 'SNS' : '관련 링크'
  const empty = sns ? { type: 'INSTAGRAM', url: '' } : { name: '', url: '' }

  /** 다른 행을 유지하고 선택한 행만 교체한다. */
  function edit(index, patch) {
    change(name, rows.map((row, i) => i === index ? { ...row, ...patch } : row))
  }

  /** 옆 행과 순서를 바꾼다. */
  function move(from, to) {
    const next = [...rows]
    next.splice(to, 0, ...next.splice(from, 1))
    change(name, next)
  }

  return (
    <section className={styles.card}>
      <div className={styles.bar}>
        <h2>{title}</h2>
        <button type="button" onClick={() => change(name, [...rows, empty])}>+ {title} 추가</button>
      </div>
      {rows.length === 0 && <p>등록한 {title}가 없습니다.</p>}
      {rows.map((row, i) => {
        const field = `${name}[${i}]`
        const label = field + (sns ? '.type' : '.name')
        const url = field + '.url'
        const order = `${title} ${i + 1}`
        return (
          <div className={styles.row} key={i}>
            <Field id={'site-' + label} label={sns ? '종류' : '이름'} error={errors[label]}>
              {sns ? (
                <select id={'site-' + label} value={row.type} onChange={(e) => edit(i, { type: e.target.value })}>
                  {Object.entries(SNS_LABEL).map(([type, text]) => <option key={type} value={type}>{text}</option>)}
                </select>
              ) : <TextInput id={'site-' + label} error={errors[label]} value={row.name}
                onChange={(e) => edit(i, { name: e.target.value })} />}
            </Field>
            <Field id={'site-' + url} label="주소" error={errors[url]}>
              <TextInput id={'site-' + url} value={row.url} error={errors[url]} placeholder="https://" inputMode="url"
                onChange={(e) => edit(i, { url: e.target.value })} />
            </Field>
            <div className={styles.actions}>
              <button type="button" disabled={!i} aria-label={order + ' 위로'} onClick={() => move(i, i - 1)}>↑</button>
              <button type="button" disabled={i === rows.length - 1} aria-label={order + ' 아래로'} onClick={() => move(i, i + 1)}>↓</button>
              <button type="button" aria-label={order + ' 삭제'} onClick={() => change(name, rows.filter((_, n) => n !== i))}>삭제</button>
            </div>
          </div>
        )
      })}
    </section>
  )
}
