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
    "JSXAttribute[name.name='srcDoc']",
    "Property[computed=false][key.name='dangerouslySetInnerHTML']",
    "Property[key.value='dangerouslySetInnerHTML']",
    "MemberExpression[computed=false][property.name='dangerouslySetInnerHTML']",
    "MemberExpression[property.value='dangerouslySetInnerHTML']",
    "AssignmentExpression > MemberExpression.left[computed=false][property.name=/^(innerHTML|outerHTML)$/]",
    "CallExpression > MemberExpression.callee[computed=false][property.name='insertAdjacentHTML']",
  ].join(', '),
  message:
    'HTML을 그리는 것(dangerouslySetInnerHTML·srcDoc·innerHTML 등)은 src/components/RichText.jsx에서만 합니다. ' +
    '관리자가 쓴 HTML(…Html 칸)은 <RichText html={값} />으로 그리고, 그 밖의 글(고객이 입력한 이름·요청사항 등)은 {값}으로 넣어 주세요. ' +
    'HTML로 그리면 스크립트가 실행될 수 있습니다(AGENTS.md 「로그인·보안」).',
}

// 서버 호출은 src/api/<영역>.js의 함수로만 한다(AGENTS.md 「폴더·이름」).
const serverCallMessage =
  '서버 호출은 src/api/<영역>.js의 함수로만 합니다. 그 API를 맡은 영역의 src/api/<영역>.js 함수를 불러 주세요. ' +
  '함수가 없으면 그 영역 담당에게 요청하고, 자기 영역이면 그 파일에 client.js의 api(get·post 등)로 만듭니다. ' +
  '서버 호출이 아닌 일에 꼭 필요하면 화면 공통 담당에게 말해 주세요(AGENTS.md 「폴더·이름」).'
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
  // 이 칸은 RichText.jsx를 건너뛴다. no-restricted-syntax는 한 파일에 마지막으로 맞는 칸의 설정만 쓰이므로,
  // 다른 구문을 더 막을 때는 이 칸에 넣지 말고(RichText.jsx가 같이 빠진다) 이 칸이 덮이지 않게 설정을 함께 고친다.
  {
    files: ['src/**/*.{js,jsx}'],
    ignores: ['src/components/RichText.jsx'],
    rules: {
      'no-restricted-syntax': ['error', richTextOnly],
    },
  },
  // src/api/ 밖에서는 fetch·XMLHttpRequest와 client.js의 api를 쓰지 않는다.
  {
    files: ['src/**/*.{js,jsx}'],
    ignores: ['src/api/**'],
    rules: {
      'no-restricted-globals': ['error', ...serverCalls.map((name) => ({ name, message: serverCallMessage }))],
      'no-restricted-properties': [
        'error',
        ...['window', 'globalThis'].flatMap((object) =>
          serverCalls.map((property) => ({ object, property, message: serverCallMessage })),
        ),
      ],
      'no-restricted-imports': [
        'error',
        { patterns: [{ regex: '(^|/)api/client(\\.js)?$', importNames: ['api'], message: serverCallMessage }] },
      ],
    },
  },
])
