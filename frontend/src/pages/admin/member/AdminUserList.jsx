// A-47 관리자 계정 관리(/admin/admin-users). 명세: docs/api/member.md 「A-47」 넷·1.4, 화면: docs/ui/admin.md 「A-47」
import { useEffect, useState } from 'react'
import {
  ADMIN_USER_LAST_ACTIVE,
  ADMIN_USER_LOGIN_ID_DUPLICATE,
  ADMIN_USER_NOT_FOUND,
  ApiError,
  changeAdminUserStatus,
  createAdminUser,
  getAdminUsers,
  getMe,
  resetAdminUserPassword,
} from '../../../api/member.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { formatDateTime } from '../../../utils/format.js'
import { ADMIN_ROLE_LABEL, ADMIN_STATUS_LABEL } from '../../../utils/labels.js'
import { usePageTitle } from '../../../utils/pageTitle.js'
import { adminLoginIdProblem, adminNameProblem, stripLikeServer } from '../../../utils/validation.js'
import { AdminDialog } from './AdminDialog.jsx'
import styles from './AdminUserList.module.css'

/*
 * 모든 관리자 계정(사용 중지 포함)을 처음 만든 순서로 보이고, 계정 추가·비밀번호 초기화·사용 중지/다시 사용을 한다.
 * - 자기 줄(GET /api/admin/me 의 id)에는 관리 단추를 두지 않는다. 자기 비밀번호는 머리의 「비밀번호 바꾸기」로 바꾼다.
 * - 비밀번호 초기화와 사용 중지는 한 번 묻고 보낸다. 다시 사용은 묻지 않는다(명세).
 * - 계정 추가·초기화가 돌려준 임시 비밀번호는 대화상자에 한 번만 보인다. 서버도 다시 주지 않는다(member.md 1.4).
 * - 바꾼 뒤에는 목록을 다시 불러온다. 다시 불러오는 동안에도 앞 목록은 그대로 둔다.
 * 역할은 고르지 않는다 — MVP는 모든 계정이 SUPER 다(화면 그림의 역할 고르기는 옛 제안, docs/ui/admin.md).
 */

/** 대화상자와 알림에 쓰는 계정 이름. → "박담당(park)" */
function accountName(user) {
  return `${user.name}(${user.loginId})`
}

/** 화면에 보일 실패 문장. 서버가 준 문장이 있으면 그것을 쓴다 */
function failureText(error) {
  return error instanceof ApiError ? error.message : '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.'
}

// 관리자 계정 관리 화면
function AdminUserList() {
  usePageTitle('관리자 계정')
  const [loaded, setLoaded] = useState(null) // { me, users } — 마지막으로 받은 내 정보와 목록
  const [error, setError] = useState(null)
  const [reload, setReload] = useState(0)
  const [dialog, setDialog] = useState(null) // 열린 대화상자: { kind: 'add' } · { kind: 'confirm', action, user } · { kind: 'password', … }
  // 계정을 바꾸는 요청(추가·초기화·사용 중지/다시 사용)을 보내는 중. 한 번에 하나만 보낸다 — 늦게 온 응답이
  // 다른 요청이 연 대화상자(임시 비밀번호)를 닫거나 덮지 않게
  const [pending, setPending] = useState(false)
  const [notice, setNotice] = useState(null) // 표 위 알림 { tone: 'info' | 'error', text }

  // 내 정보(자기 줄을 가리려고)와 계정 목록을 함께 부른다
  useEffect(() => {
    let ignore = false
    Promise.all([getMe(), getAdminUsers()])
      .then(([me, users]) => {
        if (ignore) return
        setLoaded({ me, users })
        setError(null)
      })
      .catch((e) => {
        if (!ignore) setError(e)
      })
    return () => {
      ignore = true
    }
  }, [reload])

  const refresh = () => setReload((n) => n + 1)

  /** 비밀번호 초기화·사용 중지·다시 사용을 보낸다. 실패하면 이유를 표 위에 보이고, 명세가 정한 때는 목록을 다시 불러온다 */
  async function runAction(action, user) {
    if (pending) return
    setPending(true)
    setNotice(null)
    try {
      if (action === 'reset') {
        const result = await resetAdminUserPassword(user.id)
        setDialog({ kind: 'password', title: '비밀번호를 초기화했습니다', name: user.name, ...result })
      } else {
        await changeAdminUserStatus(user.id, action === 'disable' ? 'DISABLED' : 'ACTIVE')
        closeConfirm()
        setNotice({
          tone: 'info',
          text:
            action === 'disable'
              ? `${accountName(user)} 계정을 사용 중지했습니다.`
              : `${accountName(user)} 계정을 다시 쓸 수 있게 했습니다.`,
        })
      }
      refresh()
    } catch (e) {
      closeConfirm()
      setNotice({ tone: 'error', text: failureText(e) })
      // 없는 계정(404)·같은 때에 다른 관리자가 바꿈(409 LAST_ACTIVE)은 목록이 낡았다 — 다시 불러온다
      if (e instanceof ApiError && (e.code === ADMIN_USER_NOT_FOUND || e.code === ADMIN_USER_LAST_ACTIVE)) refresh()
    } finally {
      setPending(false)
    }
  }

  /** 묻는 대화상자가 열려 있으면 닫는다. 다른 대화상자는 그대로 둔다 */
  function closeConfirm() {
    setDialog((current) => (current?.kind === 'confirm' ? null : current))
  }

  /**
   * 계정을 추가한다. 성공하면 임시 비밀번호를 보이고 목록을 다시 불러온다 — 추가 대화상자가 그 사이 닫혔어도 보인다
   * (계정은 만들어졌다). 실패하면 오류를 던진다 — 추가 대화상자가 칸 옆이나 위에 보인다
   */
  async function addUser({ loginId, name }) {
    setPending(true)
    setNotice(null)
    try {
      const result = await createAdminUser({ loginId, name })
      setDialog({ kind: 'password', title: '계정을 추가했습니다', name, ...result })
      refresh()
    } finally {
      setPending(false)
    }
  }

  /** 표의 단추: 초기화·사용 중지는 먼저 묻고, 다시 사용은 바로 보낸다 */
  function onTableAction(action, user) {
    if (action === 'enable') runAction(action, user)
    else setDialog({ kind: 'confirm', action, user })
  }

  let content
  if (loaded) content = <UserTable me={loaded.me} users={loaded.users} pending={pending} onAction={onTableAction} />
  else if (error) content = null
  else content = <Loading />

  return (
    <div>
      <div className={styles.header}>
        <div>
          <h1>관리자 계정</h1>
          <p>사용 중지한 계정도 함께 보입니다. 계정은 지우지 않고, 그만둔 관리자는 사용 중지합니다.</p>
        </div>
        <button type="button" className={styles.primary} disabled={pending} onClick={() => setDialog({ kind: 'add' })}>
          + 계정 추가
        </button>
      </div>

      {notice && (
        <div className={styles.notice}>
          <Notice tone={notice.tone}>{notice.text}</Notice>
        </div>
      )}

      {error && (
        <div className={styles.notice}>
          <ErrorMessage
            error={error}
            onRetry={() => {
              setError(null)
              refresh()
            }}
          />
        </div>
      )}
      {content}

      {dialog?.kind === 'add' && <AddUserDialog pending={pending} onSubmit={addUser} onClose={() => setDialog(null)} />}
      {dialog?.kind === 'confirm' && (
        <ConfirmDialog
          action={dialog.action}
          user={dialog.user}
          pending={pending}
          onConfirm={() => runAction(dialog.action, dialog.user)}
          onClose={() => setDialog(null)}
        />
      )}
      {dialog?.kind === 'password' && <TemporaryPasswordDialog result={dialog} onClose={() => setDialog(null)} />}
    </div>
  )
}

/** 계정 표. 자기 줄에는 관리 단추를 두지 않는다 */
function UserTable({ me, users, pending, onAction }) {
  return (
    <div className={styles.tableBox}>
      <table className={styles.table}>
        <thead>
          <tr>
            <th scope="col">아이디</th>
            <th scope="col">이름</th>
            <th scope="col">역할</th>
            <th scope="col">상태</th>
            <th scope="col">마지막 로그인</th>
            <th scope="col">관리</th>
          </tr>
        </thead>
        <tbody>
          {users.map((user) => {
            const isMe = user.id === me.id
            return (
              <tr key={user.id}>
                <td className="num">
                  {user.loginId}
                  {isMe && <span className={styles.meBadge}>나</span>}
                </td>
                <td>{user.name}</td>
                <td>{ADMIN_ROLE_LABEL[user.role] ?? user.role}</td>
                <td>
                  <span className={`${styles.status} ${styles[user.status]}`}>
                    {ADMIN_STATUS_LABEL[user.status] ?? user.status}
                  </span>
                  {user.lockedUntil && (
                    <span className={styles.statusNote}>잠김 · {formatDateTime(user.lockedUntil)}에 풀림</span>
                  )}
                  {user.passwordChangeRequired && <span className={styles.statusNote}>비밀번호 바꾸기 전</span>}
                </td>
                <td className="num">
                  {user.lastLoginAt ? formatDateTime(user.lastLoginAt) : <span className={styles.sub}>로그인한 적 없음</span>}
                </td>
                <td>
                  {isMe ? (
                    <span className={styles.sub}>내 계정 — 머리의 「비밀번호 바꾸기」로</span>
                  ) : (
                    <div className={styles.actions}>
                      <button
                        type="button"
                        className={styles.secondary}
                        disabled={pending}
                        aria-label={`${accountName(user)} 비밀번호 초기화`}
                        onClick={() => onAction('reset', user)}
                      >
                        비밀번호 초기화
                      </button>
                      {user.status === 'ACTIVE' ? (
                        <button
                          type="button"
                          className={styles.danger}
                          disabled={pending}
                          aria-label={`${accountName(user)} 사용 중지`}
                          onClick={() => onAction('disable', user)}
                        >
                          사용 중지
                        </button>
                      ) : (
                        <button
                          type="button"
                          className={styles.secondary}
                          disabled={pending}
                          aria-label={`${accountName(user)} 다시 사용`}
                          onClick={() => onAction('enable', user)}
                        >
                          다시 사용
                        </button>
                      )}
                    </div>
                  )}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}

/**
 * 계정 추가 대화상자: 아이디·이름. 화면에서 볼 수 있는 규칙을 먼저 보고, 맞으면 onSubmit(화면의 addUser)으로 보낸다.
 * 보내는 동안에는 칸을 고칠 수 없다 — 돌아온 이유가 고친 값 옆에 붙지 않게
 */
function AddUserDialog({ pending, onSubmit, onClose }) {
  const [loginId, setLoginId] = useState('')
  const [name, setName] = useState('')
  const [errors, setErrors] = useState({}) // 칸별 이유 { loginId, name }
  const [failure, setFailure] = useState(null) // 칸 옆에 보일 이유가 없는 실패

  /** 앞뒤 빈칸을 서버와 같게 지운 값으로 규칙을 보고 보낸다 */
  async function submit(event) {
    event.preventDefault()
    if (pending) return
    const cleanLoginId = stripLikeServer(loginId)
    const cleanName = stripLikeServer(name)
    const found = { loginId: adminLoginIdProblem(cleanLoginId), name: adminNameProblem(cleanName) }
    setErrors(found)
    setFailure(null)
    if (found.loginId || found.name) return

    try {
      await onSubmit({ loginId: cleanLoginId, name: cleanName })
    } catch (e) {
      showFailure(e)
    }
  }

  // 서버가 거절한 이유를 칸 옆이나 위에 보인다
  function showFailure(e) {
    if (e instanceof ApiError && e.code === ADMIN_USER_LOGIN_ID_DUPLICATE) {
      setErrors({ loginId: e.message })
      return
    }
    const fields = e instanceof ApiError ? e.fieldErrors : []
    const byField = {
      loginId: fields.find((item) => item.field === 'loginId')?.reason,
      name: fields.find((item) => item.field === 'name')?.reason,
    }
    if (byField.loginId || byField.name) {
      setErrors(byField)
      return
    }
    setFailure(failureText(e))
  }

  return (
    <AdminDialog title="계정 추가" onClose={onClose} closable={!pending}>
      <form className={styles.dialogForm} onSubmit={submit} noValidate>
        <div className={styles.fields}>
          <Field
            id="admin-user-login-id"
            label="아이디"
            required
            hint="영문 소문자로 시작하고, 영문 소문자·숫자·_·-로 4–30자. 한 번 쓴 아이디는 다시 쓸 수 없습니다."
            error={errors.loginId}
          >
            <TextInput
              id="admin-user-login-id"
              value={loginId}
              onChange={(e) => setLoginId(e.target.value)}
              error={errors.loginId}
              readOnly={pending}
              autoComplete="off"
              autoCapitalize="none"
              spellCheck={false}
              autoFocus
            />
          </Field>
          <Field id="admin-user-name" label="이름" required error={errors.name}>
            <TextInput
              id="admin-user-name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              error={errors.name}
              readOnly={pending}
              autoComplete="off"
            />
          </Field>
        </div>
        <Notice tone="info">
          임시 비밀번호는 추가한 뒤 한 번만 보여 드립니다. 이 관리자는 처음 로그인할 때 비밀번호를 바꿉니다.
        </Notice>
        {failure && <Notice>{failure}</Notice>}
        <div className={styles.dialogButtons}>
          <button type="button" className={styles.secondary} onClick={onClose} disabled={pending}>
            닫기
          </button>
          <button type="submit" className={styles.primary} disabled={pending}>
            {pending ? '추가하는 중…' : '추가'}
          </button>
        </div>
      </form>
    </AdminDialog>
  )
}

/** 초기화·사용 중지 전에 한 번 묻는다. 문장은 명세 그대로 */
function ConfirmDialog({ action, user, pending, onConfirm, onClose }) {
  const isReset = action === 'reset'
  return (
    <AdminDialog title={isReset ? '비밀번호 초기화' : '계정 사용 중지'} onClose={onClose} closable={!pending}>
      <p className={styles.dialogText}>
        {isReset
          ? `${accountName(user)}의 비밀번호를 초기화합니다. 지금 로그인해 있으면 로그아웃됩니다.`
          : `${accountName(user)} 계정을 사용 중지합니다. 지금 로그인해 있으면 로그아웃됩니다.`}
      </p>
      <div className={styles.dialogButtons}>
        <button type="button" className={styles.secondary} onClick={onClose} disabled={pending}>
          취소
        </button>
        <button
          type="button"
          className={isReset ? styles.primary : styles.dangerSolid}
          onClick={onConfirm}
          disabled={pending}
        >
          {pending ? '보내는 중…' : isReset ? '초기화' : '사용 중지'}
        </button>
      </div>
    </AdminDialog>
  )
}

/**
 * 임시 비밀번호를 한 번만 보인다. Esc 로는 닫지 않는다 — 실수로 닫으면 다시 볼 수 없다.
 * 비밀번호 칸은 읽기 전용 입력 칸이라 처음부터 골라져 있어 바로 복사할 수 있다.
 */
function TemporaryPasswordDialog({ result, onClose }) {
  return (
    <AdminDialog title={result.title} onClose={onClose} closable={false}>
      <p className={styles.dialogText}>
        {result.name}({result.loginId})의 임시 비밀번호입니다.
      </p>
      <input
        className={styles.password}
        value={result.temporaryPassword}
        readOnly
        aria-label="임시 비밀번호"
        autoFocus
        onFocus={(e) => e.target.select()}
      />
      <Notice>이 창을 닫으면 다시 볼 수 없습니다. 이 관리자에게 직접 전해 주세요.</Notice>
      <div className={styles.dialogButtons}>
        <button type="button" className={styles.primary} onClick={onClose}>
          닫기
        </button>
      </div>
    </AdminDialog>
  )
}

export { AdminUserList }
