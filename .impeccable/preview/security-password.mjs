// Loopback-only UI fixtures. No request reaches a backend or changes an account.
// Run: node .impeccable/preview/security-password.mjs
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = fileURLToPath(new URL('../../', import.meta.url))
const frontend = path.join(root, 'frontend')
const { createServer } = await import(pathToFileURL(path.join(frontend, 'node_modules/vite/dist/node/index.js')).href)
const roles = { admin: 'ROLE_ADMIN', reviewer: 'ROLE_REVIEWER', user: 'ROLE_USER' }
const user = (role) => ({ id: 90001, username: `ui-review-${role}`, nickname: '界面预览', role: roles[role], email: 'samplemail@example.test', mustChangePassword: false })
const plugin = {
  name: 'local-security-password-preview',
  configureServer(server) {
    server.middlewares.use((request, response, next) => {
      const url = new URL(request.url, 'http://localhost')
      if (url.pathname === '/__security-preview') {
        const role = Object.hasOwn(roles, url.searchParams.get('role')) ? url.searchParams.get('role') : 'admin'
        const theme = url.searchParams.get('theme') === 'dark' ? 'dark' : 'light'
        response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' })
        response.end(`<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>修改密码本机预览</title><script>
          sessionStorage.setItem('ea_access_token', 'ui-review-${role}');
          sessionStorage.setItem('ea_user', ${JSON.stringify(JSON.stringify(user(role)))});
          localStorage.setItem('ea_theme', '${theme}');
          localStorage.setItem('ea_font_scale', 'm');
          location.replace('/settings/security');
        </script></html>`)
        return
      }
      if (!url.pathname.startsWith('/api/')) return next()
      const role = Object.keys(roles).find((key) => request.headers.authorization === `Bearer ui-review-${key}`) ?? 'admin'
      const data = url.pathname === '/api/users/me' ? user(role)
        : url.pathname === '/api/users/me/login-logs' ? []
          : url.pathname === '/api/review/due-count' ? { count: 0 } : undefined
      const allowed = request.method === 'GET' && data !== undefined
      request.resume()
      response.writeHead(allowed ? 200 : 503, { 'Content-Type': 'application/json; charset=utf-8' })
      response.end(JSON.stringify({ code: allowed ? 200 : 50300, message: allowed ? 'ok' : '本机预览不执行账户修改', data: allowed ? data : null }))
    })
  },
}
const server = await createServer({ root: frontend, plugins: [plugin], server: { host: '127.0.0.1', port: 5181, strictPort: true } })
await server.listen()
console.log('Local password preview: http://127.0.0.1:5181/__security-preview?role=admin')
