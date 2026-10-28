// Loopback-only fixture preview. All writes are rejected and no backend is contacted.
// Run: node .impeccable/preview/subject-toolbar.mjs
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = fileURLToPath(new URL('../../', import.meta.url))
const frontend = path.join(root, 'frontend')
const { createServer } = await import(pathToFileURL(path.join(frontend, 'node_modules/vite/dist/node/index.js')).href)
const roles = { admin: 'ROLE_ADMIN', user: 'ROLE_USER' }
const user = (role) => ({ id: 90002, username: `subject-preview-${role}`, nickname: '界面预览', role: roles[role], mustChangePassword: false })
const subjects = ['计算机网络原理', '高等数学', '大学英语'].map((name, index) => ({
  id: index + 1, name, description: ['网络体系结构、协议与安全', '微积分、线性代数与概率论', '英语听说读写综合训练'][index],
  sort: index + 1, status: 1, questionCount: 120 - index * 30, resourceCount: 8 - index * 2,
  createdAt: '2026-10-28 09:00:00', updatedAt: '2026-10-28 09:00:00',
}))
const plugin = {
  name: 'local-subject-toolbar-preview',
  configureServer(server) {
    server.middlewares.use((request, response, next) => {
      const url = new URL(request.url, 'http://localhost')
      if (url.pathname === '/__subject-preview') {
        const role = url.searchParams.get('role') === 'user' ? 'user' : 'admin'
        const theme = url.searchParams.get('theme') === 'dark' ? 'dark' : 'light'
        response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' })
        response.end(`<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>学科工具栏本机预览</title><script>
          sessionStorage.setItem('ea_access_token', 'subject-preview-${role}');
          sessionStorage.setItem('ea_user', ${JSON.stringify(JSON.stringify(user(role)))});
          localStorage.setItem('ea_theme', '${theme}');
          localStorage.setItem('ea_font_scale', 'm');
          location.replace('/subjects');
        </script></html>`)
        return
      }
      if (!url.pathname.startsWith('/api/')) return next()
      const role = request.headers.authorization === 'Bearer subject-preview-user' ? 'user' : 'admin'
      const data = url.pathname === '/api/subjects' ? subjects : url.pathname === '/api/users/me' ? user(role) : undefined
      const allowed = request.method === 'GET' && data !== undefined
      request.resume()
      response.writeHead(allowed ? 200 : 503, { 'Content-Type': 'application/json; charset=utf-8' })
      response.end(JSON.stringify({ code: allowed ? 200 : 50300, message: allowed ? 'ok' : '本机预览不执行数据修改', data: allowed ? data : null }))
    })
  },
}
const server = await createServer({ root: frontend, plugins: [plugin], server: { host: '127.0.0.1', port: 5182, strictPort: true } })
await server.listen()
console.log('Local subject toolbar preview: http://127.0.0.1:5182/__subject-preview?role=admin')
