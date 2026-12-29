import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { streamChat } from '../agent'

vi.mock('@/router', () => ({ default: { replace: vi.fn() } }))

const encoder = new TextEncoder()

function sseResponse(text) {
  const body = new ReadableStream({
    start(controller) {
      controller.enqueue(encoder.encode(text))
      controller.close()
    }
  })
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } })
}

describe('streamChat 结束状态', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn())
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('收到 done 事件时返回 done=true，并保留原有回调', async () => {
    const onChunk = vi.fn()
    const onDone = vi.fn()
    const onError = vi.fn()
    fetch.mockResolvedValue(sseResponse('event: message\ndata: 你好\n\nevent: done\ndata: u1:abc\n\n'))

    const status = await streamChat({ message: 'hi', onChunk, onDone, onError })

    expect(status).toEqual({ done: true, error: false, aborted: false })
    expect(onChunk).toHaveBeenCalledWith('你好')
    expect(onDone).toHaveBeenCalledWith('u1:abc')
    expect(onError).not.toHaveBeenCalled()
  })

  it('收到 error 事件时返回 error=true 且只回调一次 onError', async () => {
    const onError = vi.fn()
    fetch.mockResolvedValue(sseResponse('event: error\ndata: 额度已用尽\n\n'))

    const status = await streamChat({ message: 'hi', onError })

    expect(status).toEqual({ done: false, error: true, aborted: false })
    expect(onError).toHaveBeenCalledTimes(1)
    expect(onError.mock.calls[0][0].message).toBe('额度已用尽')
  })

  it('流静默关闭（既无 done 也无 error）时返回三者皆 false，交由调用方兜底提示', async () => {
    const onChunk = vi.fn()
    const onError = vi.fn()
    fetch.mockResolvedValue(sseResponse('event: message\ndata: 半句话\n\n'))

    const status = await streamChat({ message: 'hi', onChunk, onError })

    expect(status).toEqual({ done: false, error: false, aborted: false })
    expect(onChunk).toHaveBeenCalledWith('半句话')
    expect(onError).not.toHaveBeenCalled()
  })

  it('读取中被 abort 时返回 aborted=true 且不回调 onError', async () => {
    const onChunk = vi.fn()
    const onError = vi.fn()
    const body = new ReadableStream({
      start(controller) {
        controller.enqueue(encoder.encode('event: message\ndata: 一段\n\n'))
      },
      pull(controller) {
        controller.error(new DOMException('The operation was aborted.', 'AbortError'))
      }
    })
    fetch.mockResolvedValue(new Response(body, { status: 200 }))

    const status = await streamChat({
      message: 'hi',
      signal: new AbortController().signal,
      onChunk,
      onError
    })

    expect(status).toEqual({ done: false, error: false, aborted: true })
    expect(onChunk).toHaveBeenCalledWith('一段')
    expect(onError).not.toHaveBeenCalled()
  })
})
