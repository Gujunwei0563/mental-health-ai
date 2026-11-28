/**
 * 轻量 Markdown 渲染器（无第三方依赖）
 * 支持：标题、粗体、斜体、行内代码、代码块、有序/无序列表、引用、分割线、段落
 * 所有文本先做 HTML 转义，避免模型输出造成 XSS
 */

const escapeHtml = (s) =>
  s
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')

function renderInline(text) {
  return text
    .replace(/`([^`]+)`/g, (_m, c) => `<code>${c}</code>`)
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
    .replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>')
    .replace(
      /\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g,
      '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>',
    )
}

export function renderMarkdown(raw = '') {
  const source = String(raw).replace(/\r\n/g, '\n')
  const blocks = source.split(/```/)
  let html = ''

  blocks.forEach((block, index) => {
    // 偶数下标是普通文本，奇数下标是围栏代码块
    if (index % 2 === 1) {
      const body = block.replace(/^[a-zA-Z]*\n/, '').replace(/\n$/, '')
      html += `<pre><code>${escapeHtml(body)}</code></pre>`
      return
    }

    escapeHtml(block)
      .split('\n')
      .forEach((line) => {
        const trimmed = line.trim()
        if (!trimmed) return

        const heading = /^(#{1,4})\s+(.*)$/.exec(trimmed)
        if (heading) {
          const level = heading[1].length + 1
          html += `<h${Math.min(level, 5)}>${renderInline(heading[2])}</h${Math.min(level, 5)}>`
          return
        }

        if (/^(---|\*\*\*)$/.test(trimmed)) {
          html += '<hr>'
          return
        }

        if (/^&gt;\s?/.test(trimmed)) {
          html += `<blockquote>${renderInline(trimmed.replace(/^&gt;\s?/, ''))}</blockquote>`
          return
        }

        const ul = /^[-*+]\s+(.*)$/.exec(trimmed)
        if (ul) {
          html += `<li>${renderInline(ul[1])}</li>`
          return
        }

        const ol = /^\d+[.)]\s+(.*)$/.exec(trimmed)
        if (ol) {
          html += `<li data-ordered="1">${renderInline(ol[1])}</li>`
          return
        }

        html += `<p>${renderInline(trimmed)}</p>`
      })
  })

  // 把连续的 li 包进 ul / ol
  return html.replace(/(?:<li[^>]*>[\s\S]*?<\/li>)(?:\s*(?:<li[^>]*>[\s\S]*?<\/li>))*/g, (group) => {
    const ordered = /data-ordered="1"/.test(group)
    const cleaned = group.replace(/ data-ordered="1"/g, '')
    return ordered ? `<ol>${cleaned}</ol>` : `<ul>${cleaned}</ul>`
  })
}

/** 流式输出时给末尾加上光标 */
export function renderStreaming(raw = '') {
  return `${renderMarkdown(raw)}<span class="caret"></span>`
}

/** 抽取纯文本，用于复制 / 摘要 */
export function toPlainText(raw = '') {
  return String(raw)
    .replace(/```[\s\S]*?```/g, (m) => m.replace(/```/g, ''))
    .replace(/[#*`>_\-]/g, '')
    .replace(/\n{2,}/g, '\n')
    .trim()
}
