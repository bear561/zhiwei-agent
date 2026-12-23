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

export function renderMarkdown(text) {
  if (!text) return ''
  return DOMPurify.sanitize(md.render(String(text)))
}
