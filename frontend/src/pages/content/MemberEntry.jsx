// C-20 회원가입 · C-21 로그인과 로그아웃 · C-25 소셜 로그인
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { getMemberMe, getSignupPending, logoutMember, memberLoginPath, memberPreview } from '../../api/member.js'
import { MEMBER_PROVIDER_LABEL } from '../../utils/labels.js'
import { MemberSignup } from '../member/MemberSignup.jsx'
import { memberReservationLink } from '../member/reservationLinks.js'
import styles from '../member/Member.module.css'

// 로그인 결과는 주소가 아니라 서버 세션으로 확인한다.
export function MemberEntry({ signup, pending, complete }) {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const [session, setSession] = useState(null)
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  const [leaving, setLeaving] = useState(false)
  const active = useRef(false)
  const failed = params.get('error') === 'social'
  useEffect(() => {
    let current = true
    active.current = true
    const request = pending ? getSignupPending() : getMemberMe()
    request.then((data) => {
      if (!current) return
      if (pending && (!Object.hasOwn(MEMBER_PROVIDER_LABEL, data.provider) || !data.signupId)) {
        setError('가입 정보를 확인할 수 없습니다. 다시 로그인해 주세요.')
      } else setSession(data)
    }, (err) => {
      if (!current) return
      if (err.code === 'MEMBER_SIGNUP_EXPIRED') setError('가입 시간이 지났습니다. 다시 로그인해 주세요.')
      else if (!pending && [401, 403].includes(err.status)) {
        setSession({})
        if (complete) setError('로그인을 확인할 수 없습니다. 다시 로그인해 주세요.')
      } else setError('로그인 정보를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.')
    })
    return () => { current = false; active.current = false }
  }, [pending, complete])

  // 외부에서 받은 복귀 주소는 쓰지 않는다.
  function login(provider) {
    if (!active.current) return
    const path = memberLoginPath(provider)
    if (memberPreview) navigate(path, { replace: true })
    else window.location.replace(path)
  }

  // 다른 탭에서 세션이 바뀌었을 수 있어 만료된 양식에서는 가입 취소도 허용하지 않는다.
  function restart(message) {
    setSession(null)
    setError(message)
  }

  // 응답을 받은 다음에만 화면에서 세션을 지운다.
  async function leave() {
    setLeaving(true)
    try {
      await logoutMember()
      if (!active.current) return
      if (memberPreview) {
        setSession({})
        setLeaving(false)
        navigate('/login', { replace: true })
      } else window.location.replace('/login')
    } catch {
      setError('세션을 종료하지 못했습니다. 다시 시도해 주세요.')
      setLeaving(false)
    }
  }

  return (
    <section className={styles.entry} aria-labelledby="member-title">
      <img className={styles.logo} src="/brand/logo-horizontal.svg" alt="이음여행" />
      <h1 id="member-title">{session?.name ? '로그인 완료' : pending || signup ? '회원가입' : '로그인'}</h1>
      {memberPreview && <p className={styles.note}>체험 화면입니다. 예시 정보만 입력해 주세요. 실제 가입이나 로그인은 되지 않습니다.</p>}
      {failed && <p role="alert">소셜 로그인에 실패했습니다. 다시 시도해 주세요.</p>}
      {error && <p role="alert">{error}</p>}
      {!session && (error ? <Link to="/login" reloadDocument>다시 로그인</Link> : <p role="status">확인 중입니다.</p>)}
      {session?.name && <>
        <p>{session.name} 님, 반갑습니다.</p>
        {!leaving && <Link to={memberReservationLink()}>내 예약 보기</Link>}
        <Link to="/">홈으로</Link>
      </>}
      {pending && session && <MemberSignup pending={session} login={login} restart={restart}
        leaving={leaving} saving={saving} setSaving={setSaving} />}
      {(session?.name || (pending && session)) && (
        <button type="button" disabled={leaving || saving} onClick={leave}>{pending ? '가입 취소' : '로그아웃'}</button>
      )}
      {session && !pending && !session.name && <>
        <p>처음 오셨다면 소셜 로그인 후 가입을 이어갑니다.</p>
        {Object.entries(MEMBER_PROVIDER_LABEL).map(([provider, label]) => (
          <button key={provider} data-provider={provider} onClick={() => login(provider)}>
            {label}로 {signup ? '가입' : '로그인'}
          </button>
        ))}
        <Link to={signup ? '/login' : '/signup'}>{signup ? '이미 가입하셨나요? 로그인' : '회원가입'}</Link>
        <Link to="/reservations/lookup">비회원 예약 조회</Link>
      </>}
    </section>
  )
}
