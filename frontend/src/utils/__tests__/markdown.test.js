import { describe, expect, it } from 'vitest'
import { renderMarkdown, sanitizeHtml } from '../markdown'

describe('sanitizeHtml', () => {
  it('清除 onerror 等内联事件但保留安全的图片与换行', () => {
    const html = sanitizeHtml('<img src=x onerror=alert(1)><br>正文')
    expect(html).not.toContain('onerror')
    expect(html).not.toContain('alert(1)')
    expect(html).toContain('<br>')
    expect(html).toContain('正文')
  })

  it('清除 script 标签与 javascript: 链接', () => {
    const html = sanitizeHtml('<script>alert(1)</script><a href="javascript:alert(2)">点我</a>')
    expect(html).not.toContain('<script')
    expect(html).not.toContain('javascript:')
    expect(html).not.toContain('alert(1)')
    expect(html).toContain('点我')
  })
})

describe('renderMarkdown', () => {
  it('不会把模型文本里的 script 渲染成可执行标签', () => {
    const html = renderMarkdown('<script>alert(1)</script>\n\n**正文**')
    expect(html).not.toContain('<script')
    expect(html).toContain('<strong>正文</strong>')
  })

  it('链接新窗口打开且带 noopener noreferrer', () => {
    const html = renderMarkdown('[知味](https://example.com)')
    expect(html).toContain('href="https://example.com"')
    expect(html).toContain('target="_blank"')
    expect(html).toContain('rel="noopener noreferrer"')
  })
})
