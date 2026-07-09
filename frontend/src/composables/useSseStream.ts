import { onBeforeUnmount, ref } from 'vue'
import { getToken } from '@/utils/auth'
import { refreshAccessToken } from '@/utils/request'

export interface SseCallbacks {
  /** 每个 SSE 事件回调（event 名 + data 文本，多行 data 已合并） */
  onEvent: (event: string, data: string) => void
  /** 传输层错误（HTTP 非 2xx / 连接中断），主动 abort 不触发 */
  onError?: (message: string) => void
  /** 流结束（无论成功失败） */
  onFinish?: () => void
}

/**
 * SSE 流式消费 composable。
 * 用 fetch + ReadableStream 手写解析（原生 EventSource 不支持
 * Authorization 头与 POST body）；组件卸载自动中断。
 */
export function useSseStream() {
  const streaming = ref(false)
  let controller: AbortController | null = null

  function doFetch(url: string, body: unknown, signal: AbortSignal): Promise<Response> {
    return fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        Authorization: `Bearer ${getToken()}`,
      },
      body: JSON.stringify(body),
      signal,
    })
  }

  async function start(url: string, body: unknown, cb: SseCallbacks): Promise<void> {
    abort()
    const ctrl = new AbortController()
    controller = ctrl
    streaming.value = true
    try {
      let resp = await doFetch(url, body, ctrl.signal)
      // accessToken 过期：fetch 不走 axios 拦截器，这里自行静默刷新后重试一次
      if (resp.status === 401) {
        await refreshAccessToken()
        if (ctrl.signal.aborted) return // 等待刷新期间已被中断
        resp = await doFetch(url, body, ctrl.signal)
      }
      if (!resp.ok || !resp.body) {
        throw new Error(`请求失败(${resp.status})`)
      }
      const reader = resp.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      let ended = false
      while (!ended) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')
        // SSE 以空行分帧
        let sep = buffer.indexOf('\n\n')
        while (sep >= 0) {
          ended = handleFrame(buffer.slice(0, sep), cb)
          buffer = buffer.slice(sep + 2)
          if (ended) break
          sep = buffer.indexOf('\n\n')
        }
      }
      if (ended) {
        // 服务端已宣告结束（done/error 事件）：主动断开，
        // 不等连接关闭（部分网关会挂住连接导致 streaming 永不复位）
        reader.cancel().catch(() => {})
      }
    } catch (e) {
      const err = e as { name?: string; message?: string }
      if (err?.name !== 'AbortError') {
        cb.onError?.(err?.message || '连接中断')
      }
    } finally {
      streaming.value = false
      cb.onFinish?.()
    }
  }

  /** 处理单个 SSE 帧；返回是否为终止事件（done/error 之后服务端不再发数据） */
  function handleFrame(frame: string, cb: SseCallbacks): boolean {
    let event = 'message'
    const dataLines: string[] = []
    for (const line of frame.split('\n')) {
      if (line.startsWith('event:')) {
        event = line.slice(6).trim()
      } else if (line.startsWith('data:')) {
        // Spring 的 SSE 编码器在 "data:" 后不写分隔空格，冒号后即 payload 本体；
        // 若按规范剥离首空格会吞掉英文 delta 的前导空格（如 " world"），故原样保留
        dataLines.push(line.slice(5))
      }
    }
    // 多行 data 按规范以 \n 连接（还原 delta 里的换行）
    cb.onEvent(event, dataLines.join('\n'))
    return event === 'done' || event === 'error'
  }

  function abort(): void {
    controller?.abort()
    controller = null
    streaming.value = false
  }

  onBeforeUnmount(abort)

  return { streaming, start, abort }
}
