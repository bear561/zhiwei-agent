import MarkdownIt from 'markdown-it'
import DOMPurify from 'dompurify'

// html:false 禁止模型输出内嵌标签；DOMPurify 兜底二次清洗，防 XSS
const md = new MarkdownIt({ html: false, breaks: true, linkify: true })

// 链接统一新窗口打开
const defaultLinkOpen =
  md.renderer.rules.link_open ||
  ((tokens, idx, options, env, self) => self.renderToken(tokens, idx, options))
md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
  tokens[idx].attrSet('target', '_blank')
  tokens[idx].attrSet('rel', 'noopener noreferrer')
  return defaultLinkOpen(tokens, idx, options, env, self)
}

// 渲染结果缓存：流式输出时每个 chunk 都会触发重渲染，缓存避免对历史消息重复解析
const renderCache = new Map()
const RENDER_CACHE_MAX = 300

export function renderMarkdown(text) {
  if (!text) return ''
  const cached = renderCache.get(text)
  if (cached !== undefined) return cached
  // DOMPurify 3.5+ 默认会剥掉 target 属性；链接已固定带 rel="noopener noreferrer"，显式放行 target
  const html = DOMPurify.sanitize(md.render(String(text)), { ADD_ATTR: ['target'] })
  if (renderCache.size >= RENDER_CACHE_MAX) {
    // 简单淘汰：删最早插入的一条
    renderCache.delete(renderCache.keys().next().value)
  }
  renderCache.set(text, html)
  return html
}

// 食帖正文等用户产出的富文本：编辑端只做 \n→<br/>，但内容原样入库，
// 渲染前必须按白名单清洗，否则就是存储型 XSS（可窃取 sessionStorage 里的 token）
const BLOG_ALLOWED_TAGS = ['br', 'p', 'b', 'i', 'em', 'strong', 'u', 's', 'a', 'img', 'span']
const BLOG_ALLOWED_ATTR = ['href', 'src', 'alt', 'title', 'target', 'rel']

export function sanitizeHtml(html) {
  if (!html) return ''
  return DOMPurify.sanitize(String(html), {
    ALLOWED_TAGS: BLOG_ALLOWED_TAGS,
    ALLOWED_ATTR: BLOG_ALLOWED_ATTR,
    // 图片只允许站内相对路径与 http(s)，阻断 data:/javascript: 等伪协议
    ALLOWED_URI_REGEXP: /^(?:https?:|\/|#)/i
  })
}
