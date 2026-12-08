import { EditorContent, useEditor, useEditorState } from '@tiptap/react'
import StarterKit from '@tiptap/starter-kit'
import { useEffect, useState } from 'react'
import styles from './RichTextEditor.module.css'

/*
 * 관리자가 `…Html` 칸(상품 소개·유의사항·취소규정·일정·회사 소개·약관·공지·FAQ 답 등)을 쓰는 리치텍스트 편집기.
 * 그리는 쪽은 RichText.jsx 다. 편집기는 TipTap(@tiptap/react + starter-kit)이다.
 *
 * 내보내는 태그는 서버가 저장할 때 남기는 허용 목록(서버 common/util/HtmlSanitizer)과 같게 맞췄다:
 * p·br·strong·em·u·s·h3·h4·ul·ol(start)·li·blockquote·hr·a(href — http·https·mailto 만). 코드·코드 묶음은 끄고, 제목은 h3·h4 만 쓴다.
 * 붙여넣은 링크의 다른 속성(target·class 등)은 서버가 저장할 때 지운다.
 * 그림·표는 넣지 않았다(docs/mvp-scope.md T7 [미확정]) — 정하면 서버 허용 목록과 같이 더한다.
 *
 * 사용:
 *   <RichTextEditor id="detailHtml" value={html} onChange={setHtml} />   // 값을 상태로 들고 있을 때
 *   <RichTextEditor id="detailHtml" name="detailHtml" defaultValue={html} />  // FormData 로 보낼 때 — 숨은 입력칸에 값을 넣는다
 * 빈 편집기는 '' 를 준다. onChange 는 사람이 본문을 바꿨을 때만 부른다(처음 열 때·밖에서 value 를 바꿀 때는 부르지 않는다).
 * FormField 의 Field 와 같이 쓰면 id 로 이름표(`${id}-label`)가 이어지고, error 를 주면 붉은 테두리가 된다.
 */

// 링크 주소로 받는 것 — 서버 허용 목록과 같게 http·https·mailto 만
const ALLOWED_LINK = /^(https?:\/\/|mailto:)/i

const extensions = [
  StarterKit.configure({
    code: false,
    codeBlock: false,
    heading: { levels: [3, 4] },
    link: {
      openOnClick: false,
      autolink: true,
      defaultProtocol: 'https',
      // 서버가 target·rel 을 지우므로 처음부터 붙이지 않는다(편집기에 다시 불러와도 모양이 같게)
      HTMLAttributes: { target: null, rel: null },
      isAllowedUri: (url) => ALLOWED_LINK.test(url),
    },
  }),
]

// 서식 단추 — 이름, 지금 켜져 있는지 고르는 것, 누르면 할 일
const BUTTONS = [
  { label: '굵게', text: 'B', active: (e) => e.isActive('bold'), run: (c) => c.toggleBold() },
  { label: '기울임', text: 'I', active: (e) => e.isActive('italic'), run: (c) => c.toggleItalic() },
  { label: '밑줄', text: 'U', active: (e) => e.isActive('underline'), run: (c) => c.toggleUnderline() },
  { label: '취소선', text: 'S', active: (e) => e.isActive('strike'), run: (c) => c.toggleStrike() },
  { label: '제목', text: '제목', active: (e) => e.isActive('heading', { level: 3 }), run: (c) => c.toggleHeading({ level: 3 }) },
  { label: '작은 제목', text: '소제목', active: (e) => e.isActive('heading', { level: 4 }), run: (c) => c.toggleHeading({ level: 4 }) },
  { label: '글머리 목록', text: '•', active: (e) => e.isActive('bulletList'), run: (c) => c.toggleBulletList() },
  { label: '번호 목록', text: '1.', active: (e) => e.isActive('orderedList'), run: (c) => c.toggleOrderedList() },
  { label: '인용', text: '“', active: (e) => e.isActive('blockquote'), run: (c) => c.toggleBlockquote() },
  { label: '구분선', text: '―', active: () => false, run: (c) => c.setHorizontalRule() },
]

// 편집기 HTML — 아무것도 없으면 '' (TipTap 은 빈 편집기를 <p></p> 로 준다)
function htmlOf(editor) {
  return editor.isEmpty ? '' : editor.getHTML()
}

// 리치텍스트 편집기. value(제어) 또는 defaultValue(처음 값)를 받고, 바뀔 때마다 onChange(html)를 부른다
function RichTextEditor({ id, name, value, defaultValue = '', onChange, error, disabled = false, className = '' }) {
  const [html, setHtml] = useState(value ?? defaultValue)

  const editor = useEditor({
    extensions,
    content: value ?? defaultValue,
    editable: !disabled,
    editorProps: {
      attributes: {
        id,
        role: 'textbox',
        'aria-multiline': 'true',
        'aria-labelledby': `${id}-label`,
        'aria-invalid': error ? 'true' : 'false',
        ...(error ? { 'aria-describedby': `${id}-error` } : {}),
        class: `rich-text ${styles.content}`,
      },
    },
    onUpdate: ({ editor: current, transaction }) => {
      // 편집 가능 여부만 바뀐 것처럼 본문이 그대로인 갱신은 알리지 않는다
      if (!transaction.docChanged) return
      const next = htmlOf(current)
      setHtml(next)
      onChange?.(next)
    },
  })

  // 지금 켜진 서식(마지막은 링크) — 단추를 눌린 모양으로 그린다
  const active = useEditorState({
    editor,
    selector: ({ editor: current }) =>
      current ? [...BUTTONS.map((button) => button.active(current)), current.isActive('link')] : [],
  })

  // 밖에서 value 를 바꾸면(서버에서 다시 읽음 등) 편집기 내용을 바꾼다. 같은 값이면 그대로 둔다(커서가 튀지 않게).
  // 실행 취소 기록에는 넣지 않는다 — 다른 상품을 불러온 뒤 되돌리기로 앞 상품의 본문이 돌아오지 않게
  useEffect(() => {
    if (!editor || value === undefined || value === htmlOf(editor)) return
    editor.chain().setMeta('addToHistory', false).setContent(value, { emitUpdate: false }).run()
  }, [editor, value])

  useEffect(() => {
    if (editor && editor.isEditable === disabled) editor.setEditable(!disabled)
  }, [editor, disabled])

  // 링크 넣기·바꾸기·지우기 — 주소를 비우면 링크를 지운다
  function editLink() {
    const previous = editor.getAttributes('link').href ?? ''
    const url = window.prompt('링크 주소(https://… 또는 mailto:…)', previous)
    if (url === null) return
    const chain = editor.chain().focus().extendMarkRange('link')
    if (url.trim() === '') {
      chain.unsetLink().run()
      return
    }
    if (!ALLOWED_LINK.test(url.trim())) {
      window.alert('https://, http:// 또는 mailto: 로 시작하는 주소만 넣을 수 있습니다.')
      return
    }
    chain.setLink({ href: url.trim() }).run()
  }

  return (
    <div className={`${styles.editor} ${error ? styles.editorError : ''} ${disabled ? styles.disabled : ''} ${className}`}>
      <div className={styles.toolbar} role="group" aria-label="서식">
        {BUTTONS.map((button, index) => (
          <button
            key={button.label}
            type="button"
            className={styles.button}
            aria-label={button.label}
            title={button.label}
            aria-pressed={active?.[index] ?? false}
            disabled={!editor || disabled}
            onClick={() => button.run(editor.chain().focus()).run()}
          >
            {button.text}
          </button>
        ))}
        <button
          type="button"
          className={styles.button}
          aria-label="링크"
          title="링크"
          aria-pressed={active?.[BUTTONS.length] ?? false}
          disabled={!editor || disabled}
          onClick={editLink}
        >
          링크
        </button>
      </div>
      <EditorContent editor={editor} />
      {/* 값을 밖에서 들고 있으면(value) 그 값을, 아니면 편집한 값을 보낸다 */}
      {name && <input type="hidden" name={name} value={value ?? html} />}
    </div>
  )
}

export { RichTextEditor }
