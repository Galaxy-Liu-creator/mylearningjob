import { onBeforeUnmount, ref } from 'vue'
import { getToken } from '@/utils/auth'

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

  async function start(url: string, body: unknown, cb: SseCallbacks): Promise<void> {
    abort()
    controller = new AbortController()
    streaming.value = true
    try {
      const resp = await fetch(url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Accept: 'text/event-stream',
          Authorization: `Bearer ${getToken()}`,
        },
        body: JSON.stringify(body),
        signal: controller.signal,
      })
      if (!resp.ok || !resp.body) {
        throw new Error(`请求失败(${resp.status})`)
      }
      const reader = resp.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      for (;;) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')
        // SSE 以空行分帧
        let sep = buffer.indexOf('\n\n')
        while (sep >= 0) {
          handleFrame(buffer.slice(0, sep), cb)
          buffer = buffer.slice(sep + 2)
          sep = buffer.indexOf('\n\n')
        }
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

  function handleFrame(frame: string, cb: SseCallbacks): void {
    let event = 'message'
    const dataLines: string[] = []
    for (const line of frame.split('\n')) {
      if (line.startsWith('event:')) {
        event = line.slice(6).trim()
      } else if (line.startsWith('data:')) {
        // 规范允许 "data: xxx"，去掉冒号后的单个空格
        dataLines.push(line.slice(5).replace(/^ /, ''))
      }
    }
    // 多行 data 按规范以 \n 连接（还原 delta 里的换行）
    cb.onEvent(event, dataLines.join('\n'))
  }

  function abort(): void {
    controller?.abort()
    controller = null
    streaming.value = false
  }

  onBeforeUnmount(abort)

  return { streaming, start, abort }
}
