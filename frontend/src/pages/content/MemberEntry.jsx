// C-20 회원가입 · C-21 로그인과 로그아웃 · C-25 소셜 로그인
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { getMemberMe, getSignupPending, logoutMember, memberLoginPath, memberPreview, passwordResetEnabled } from '../../api/member.js'
import { MEMBER_PROVIDER_LABEL } from '../../utils/labels.js'
import { MemberSignup } from '../member/MemberSignup.jsx'
import { LocalLogin } from '../member/LocalLogin.jsx'
import { memberReservationLink } from '../member/reservationLinks.js'
import styles from '../member/Member.module.css'

const PROVIDER_ICON = {
  KAKAO: (<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="#191600" d="M12 3C6.2 3 2 6.4 2 10.6c0 2.7 1.7 5.1 4.5 6.4l-1 3.5c-.1.4.3.7.7.4l3.8-2.6c.7.1 1.3.2 2 .2 5.8 0 10-3.4 10-7.9S17.8 3 12 3Z"/></svg>),
  GOOGLE: (<svg viewBox="0 0 48 48" aria-hidden="true"><path fill="#4285F4" d="M43.6 24.5c0-1.4-.1-2.8-.4-4.1H24v7.8h11a9.4 9.4 0 0 1-4.1 6.2v5h6.6c3.9-3.6 6.1-8.8 6.1-14.9Z"/><path fill="#34A853" d="M24 44c5.5 0 10.1-1.8 13.5-4.6l-6.6-5c-1.8 1.2-4.2 2-6.9 2-5.3 0-9.8-3.6-11.4-8.3H5.8v5.2A20 20 0 0 0 24 44Z"/><path fill="#FBBC05" d="M12.6 28.1a12.3 12.3 0 0 1 0-8.2v-5.2H5.8a20 20 0 0 0 0 18.6Z"/><path fill="#EA4335" d="M24 11.6c3 0 5.6 1 7.7 3l5.8-5.8A19.2 19.2 0 0 0 24 4 20 20 0 0 0 5.8 14.7l6.8 5.2c1.6-4.8 6.1-8.3 11.4-8.3Z"/></svg>),
  NAVER: (<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="#fff" d="M4 4h5.4l5.2 8V4H20v16h-5.4l-5.2-8v8H4z"/></svg>),
}

// 로그인 결과는 주소가 아니라 서버 세션으로 확인한다.
export function MemberEntry({ signup, pending, complete }) {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const [session, setSession] = useState(null)
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  const [leaving, setLeaving] = useState(false)
  const [local, setLocal] = useState(false)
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

  // 다른 화면으로 떠난 뒤 도착한 응답으로 이동하지 않는다.
  function finishLocal() {
    if (active.current) navigate(signup ? '/login' : '/login/complete', { replace: true })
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
      <h1 id="member-title">{session?.name ? '로그인 완료' : pending || signup ? '회원가입' : '로그인'}</h1>
      <img className={styles.logo} src="/brand/logo-horizontal.svg" alt="이음여행" />
      {memberPreview && <p className={styles.note}>체험 화면입니다. 예시 정보만 입력해 주세요. 실제 가입이나 로그인은 되지 않습니다.</p>}
      {!memberPreview && session && !session.name && !complete && (
        <p className={styles.note}>{pending
          ? '이름과 휴대폰 번호는 예시 정보만 입력해 주세요.'
          : '시험용 서비스입니다. 가짜 정보와 시험용 비밀번호만 입력해 주세요.'}</p>
      )}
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
      {session && complete && !session.name && <Link to="/login">다시 로그인</Link>}
      {session && !pending && !complete && !session.name && <>
        {signup ? local
          ? <MemberSignup saving={saving} setSaving={setSaving} onSuccess={finishLocal} />
          : <button className={styles.submit} type="button" onClick={() => setLocal(true)}>이메일로 가입</button>
          : <LocalLogin saving={saving} setSaving={setSaving} onSuccess={finishLocal} />}
        {!signup && !saving && passwordResetEnabled && <Link to="/login/password-reset">비밀번호 찾기</Link>}
        <p className={styles.divider}>또는 소셜 계정으로 {signup ? '가입' : '로그인'}</p>
        <small>연락처가 같아도 계정마다 예약 내역이 따로 보입니다.</small>
        <div className={styles.providers}>
          {Object.entries(MEMBER_PROVIDER_LABEL).map(([provider, label]) => (
            <button type="button" key={provider} data-provider={provider} onClick={() => login(provider)} disabled={saving}
              aria-label={`${label}로 ${signup ? '가입' : '로그인'}`}>
              {PROVIDER_ICON[provider]}
            </button>
          ))}
        </div>
        {!saving && <Link to={signup ? '/login' : '/signup'}>{signup ? '로그인' : '회원가입'}</Link>}
        <Link to="/reservations/lookup">비회원 예약 조회</Link>
      </>}
    </section>
  )
}
