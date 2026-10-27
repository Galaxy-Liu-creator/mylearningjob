// Run from any directory: node .impeccable/preview/batch-13-15.mjs
// Loopback preview with sample data. Every /api request stays in this process.
import { fileURLToPath, pathToFileURL } from 'node:url'
import path from 'node:path'

const root = fileURLToPath(new URL('../../', import.meta.url))
const frontend = path.join(root, 'frontend')
const { createServer } = await import(pathToFileURL(path.join(frontend, 'node_modules/vite/dist/node/index.js')).href)
const token = 'ui-review-only'
const user = { id: 90001, username: 'ui-review', nickname: '李翰', role: 'ROLE_USER', email: 'review@example.test' }
const specs = [
  {
    type: 'SINGLE', content: '网络层的主要功能是什么？', answer: 'A',
    options: [
      { label: 'A', content: '实现数据在不同网络之间的路由选择与转发' },
      { label: 'B', content: '提供可靠的端到端数据传输服务' },
      { label: 'C', content: '将比特流划分为帧并进行差错检测' },
      { label: 'D', content: '管理物理介质上的比特传输和信号编码' },
    ],
    analysis: '网络层负责在不同网络之间传递数据包，核心功能包括逻辑寻址、路由选择与分组转发。端到端的可靠传输属于传输层，帧与差错检测属于数据链路层。',
  },
  {
    type: 'MULTIPLE', content: '下列哪些技术属于对称加密算法？', answer: 'A,C',
    options: [{ label: 'A', content: 'AES' }, { label: 'B', content: 'RSA' }, { label: 'C', content: 'DES' }, { label: 'D', content: 'ECC' }],
    analysis: 'AES 和 DES 使用相同的密钥进行加密与解密，属于对称加密算法。RSA 和 ECC 属于非对称密码技术。',
  },
  {
    type: 'JUDGE', content: '数字签名可以用于验证消息来源以及消息的完整性。', answer: 'T', options: [],
    analysis: '验证方使用签名方的公钥检验签名，能够确认来源，并检测消息在传输中是否被修改。',
  },
  {
    type: 'ESSAY', content: '请说明对称加密与非对称加密的主要区别，并各举一例。', answer: null, options: [],
    referenceAnswer: '对称加密使用相同密钥加密与解密，例如 AES；非对称加密使用配对的公钥与私钥，例如 RSA。前者适合大量数据加密，后者常用于密钥协商和数字签名。',
    analysis: '比较时可从密钥关系、性能以及典型用途展开。实际系统通常将两者组合，使用非对称机制协商密钥，再以对称算法加密数据。',
  },
]
const questions = Array.from({ length: 20 }, (_, index) => ({
  ...specs[index % specs.length], id: 1001 + index, categoryId: 11,
  categoryName: '计算机网络与信息安全', difficulty: 2, favorite: false,
  referenceAnswer: specs[index % specs.length].referenceAnswer ?? null,
}))
const practiceQuestions = () => questions.map((question) => ({ ...question, answer: null, referenceAnswer: null, analysis: null }))
const blankAnswer = () => ({ userAnswer: '', submitted: false, correct: null, recordId: null, answer: null, referenceAnswer: null, analysis: null, marked: false, selfGraded: false })

function session(review) {
  return {
    title: '现代密码学与网络安全 · 综合练习',
    questions: review ? questions : practiceQuestions(),
    answers: questions.map((question) => review ? {
      ...blankAnswer(), userAnswer: question.type === 'ESSAY' ? '' : question.answer ?? '',
      answer: question.answer, referenceAnswer: question.referenceAnswer, analysis: question.analysis,
    } : blankAnswer()),
    currentIndex: 0, elapsedSeconds: 0, finished: false,
    mode: review ? 'ANSWER_REVIEW' : 'PRACTICE', source: { setId: 8, subjectId: 3 },
  }
}

function entry(screen) {
  const valid = ['preference', 'practice', 'answers'].includes(screen)
  const seed = valid ? `<script>
    sessionStorage.setItem('ea_access_token', ${JSON.stringify(token)});
    sessionStorage.setItem('ea_user', ${JSON.stringify(JSON.stringify(user))});
    sessionStorage.setItem('ea_practice_session', ${JSON.stringify(JSON.stringify(session(screen === 'answers')))});
    localStorage.setItem('ea_theme', 'light');
    localStorage.setItem('ea_font_scale', 'm');
    localStorage.setItem('ea_auto_advance', '0');
    location.replace(${JSON.stringify(screen === 'preference' ? '/settings/preference' : '/practice')});
  </script>` : ''
  return `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>13–15 UI 预览</title>
    <style>body{font:16px/1.8 sans-serif;background:#f6f8f7;color:#15211f;max-width:640px;margin:10vh auto;padding:32px}a{display:block;padding:22px;margin:16px 0;border:1px solid #d1ddda;border-radius:8px;color:#19685f;text-decoration:none;background:white}a:focus-visible{outline:2px solid #19685f;outline-offset:4px}</style>
    <nav aria-label="页面预览"><a href="?screen=preference">偏好设置 →</a><a href="?screen=practice">练习进行中 →</a><a href="?screen=answers">答案查看 →</a></nav>${seed}</html>`
}

function json(response, data, code = 200, status = 200) {
  response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' })
  response.end(JSON.stringify({ code, message: code === 200 ? 'ok' : '该请求不在预览接口范围内', data }))
}

const preview = {
  name: 'local-ui-review-13-15',
  configureServer(server) {
    server.middlewares.use(async (request, response, next) => {
      const url = new URL(request.url, 'http://localhost')
      const pathname = url.pathname
      if (pathname === '/__ui-preview') {
        response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' })
        response.end(entry(url.searchParams.get('screen')))
        return
      }
      if (!pathname.startsWith('/api/')) return next()
      if (request.headers.authorization !== `Bearer ${token}`) return json(response, null, 40100, 401)
      if (pathname === '/api/users/me') return json(response, user)
      // Read-only fixtures for comparing the finished screens in the running app.
      if (pathname === '/api/study/stats') return json(response, {
        totalAnswered: 256, totalCorrect: 218, accuracy: 85, todayAnswered: 12,
        streakDays: 7, favoriteCount: 18, wrongCount: 101,
        daily: Array.from({ length: 7 }, (_, index) => ({ date: `2026-10-${21 + index}`, count: 12 + index, correct: 10 + index })),
      })
      if (pathname === '/api/categories') return json(response, [{ id: 11, name: '计算机网络', parentId: null, questionCount: 20, children: [] }])
      if (pathname === '/api/subjects') return json(response, [{ id: 3, name: '计算机网络与信息安全', status: 1 }])
      if (pathname === '/api/review/today') return json(response, practiceQuestions().slice(0, 4).map((question, index) => ({ cardId: 2001 + index, question })))
      if (pathname === '/api/review/upcoming') return json(response, [{ date: '2026-10-27', count: 4 }, { date: '2026-10-28', count: 6 }])
      if (pathname === '/api/study/wrong-questions/sets') return json(response, [{
        taskId: 8, name: '现代密码学与网络安全 · 综合练习',
        wrongCount: url.searchParams.get('resolved') === '1' ? 8 : 101, lastWrongAt: '2026-10-27 09:00:00',
      }])
      if (pathname === '/api/question-sets/8/questions') return json(response, url.searchParams.get('mode') === 'view' ? questions : practiceQuestions())
      const submit = pathname.match(/^\/api\/questions\/(\d+)\/submit$/)
      if (submit && request.method === 'POST') {
        try {
          let raw = ''
          for await (const chunk of request) raw += chunk
          const body = JSON.parse(raw)
          const question = questions.find((question) => question.id === Number(submit[1]))
          if (!question) return json(response, null, 40400, 404)
          return json(response, {
            recordId: question.id + 10000, correct: question.type === 'ESSAY' ? null : body.userAnswer === question.answer,
            userAnswer: body.userAnswer, answer: question.answer,
            referenceAnswer: question.referenceAnswer, analysis: question.analysis,
          })
        } catch {
          return json(response, null, 40000, 400)
        }
      }
      if (/^\/api\/records\/\d+\/self-grade$/.test(pathname) && request.method === 'POST') return json(response, null)
      const analysis = pathname.match(/^\/api\/questions\/(\d+)\/ai-explanation\/stream$/)
      if (analysis && request.method === 'POST') {
        const question = questions.find((question) => question.id === Number(analysis[1]))
        if (!question) return json(response, null, 40400, 404)
        response.writeHead(200, { 'Content-Type': 'text/event-stream' })
        response.end(`event: cached\ndata:${question.analysis}\n\nevent: done\ndata:\n\n`)
        return
      }
      if (pathname === '/api/study/wrong-questions' || pathname === '/api/study/records') {
        const page = Math.max(1, Number(url.searchParams.get('page')) || 1)
        const size = Math.min(100, Math.max(1, Number(url.searchParams.get('size')) || 100))
        const offset = (page - 1) * size
        return json(response, { total: 101, records: Array.from({ length: Math.max(0, Math.min(size, 101 - offset)) }, (_, index) => ({
          id: offset + index + 1, questionId: 1001, type: 'SINGLE', content: '网络层的主要功能是什么？',
          categoryName: '计算机网络', wrongCount: 2, lastWrongAt: '2026-10-27 09:00:00', resolved: 0,
          correct: true, userAnswer: 'A', timeSpent: 25, createdAt: '2026-10-27 09:00:00',
        })) })
      }
      return json(response, null, 40400, 404)
    })
  },
}

const server = await createServer({
  root: frontend, configFile: path.join(frontend, 'vite.config.ts'), plugins: [preview],
  server: { host: '127.0.0.1', port: 5180, strictPort: true },
})
await server.listen()
console.log('UI preview: http://127.0.0.1:5180/__ui-preview')
