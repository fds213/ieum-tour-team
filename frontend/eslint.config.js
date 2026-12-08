import js from '@eslint/js'
import globals from 'globals'
import reactHooks from 'eslint-plugin-react-hooks'
import reactRefresh from 'eslint-plugin-react-refresh'
import { defineConfig, globalIgnores } from 'eslint/config'

// 팀 규칙(AGENTS.md)을 린트로 확인한다. 걸리면 무엇을 어겼고 어떻게 고치는지 메시지로 알려 준다.
// 관리자가 쓴 HTML은 src/components/RichText.jsx로만 그린다(AGENTS.md 「로그인·보안」).
const richTextOnly = {
  selector: [
    "JSXAttribute[name.name='dangerouslySetInnerHTML']",
    "Property[key.name='dangerouslySetInnerHTML']",
    "Property[key.value='dangerouslySetInnerHTML']",
    "MemberExpression[property.name='dangerouslySetInnerHTML']",
    "MemberExpression[property.value='dangerouslySetInnerHTML']",
  ].join(', '),
  message:
    'dangerouslySetInnerHTML은 src/components/RichText.jsx에서만 씁니다. 관리자가 쓴 HTML(…Html 칸)은 <RichText html={값} />으로 그리고, ' +
    '그 밖의 글(고객이 입력한 이름·요청사항 등)은 {값}으로 넣어 주세요. HTML로 그리면 스크립트가 실행될 수 있습니다(AGENTS.md 「로그인·보안」).',
}

// 서버 호출은 src/api/<영역>.js의 함수로만 한다(AGENTS.md 「폴더·이름」).
const serverCallMessage =
  '서버 호출은 src/api/<영역>.js의 함수로만 합니다. 이 파일에서 직접 부르지 말고 그 영역의 src/api 함수를 불러 주세요. ' +
  '필요한 함수가 없으면 자기 영역의 src/api/<영역>.js에 client.js의 api(get·post 등)로 만들어 주세요(AGENTS.md 「폴더·이름」).'
const serverCalls = ['fetch', 'XMLHttpRequest']

// 수업 예제(Vite React 템플릿)와 같은 설정에 위 팀 규칙을 더했다. `npm run lint`로 검사한다.
export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{js,jsx}'],
    extends: [js.configs.recommended, reactHooks.configs.flat.recommended, reactRefresh.configs.vite],
    languageOptions: {
      globals: globals.browser,
      parserOptions: { ecmaFeatures: { jsx: true } },
    },
  },
  // no-restricted-syntax로 규칙을 더 막을 때는 이 칸의 목록에 더한다(다른 칸에 또 쓰면 이 칸을 덮는다).
  {
    files: ['src/**/*.{js,jsx}'],
    ignores: ['src/components/RichText.jsx'],
    rules: {
      'no-restricted-syntax': ['error', richTextOnly],
    },
  },
  {
    files: ['src/**/*.{js,jsx}'],
    ignores: ['src/api/**'],
    rules: {
      'no-restricted-globals': ['error', ...serverCalls.map((name) => ({ name, message: serverCallMessage }))],
      'no-restricted-properties': [
        'error',
        ...['window', 'globalThis', 'self'].flatMap((object) =>
          serverCalls.map((property) => ({ object, property, message: serverCallMessage })),
        ),
      ],
    },
  },
])
