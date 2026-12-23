const ACCEPT_TYPES = ['image/jpeg', 'image/png', 'image/webp', 'image/gif']
const MAX_EDGE = 1600
const MAX_DIRECT_BYTES = 300 * 1024
const QUALITY = 0.82

export const MAX_UPLOAD_BYTES = 10 * 1024 * 1024

export function isAcceptedImage(file) {
  return !!file && ACCEPT_TYPES.includes(file.type)
}

/**
 * 上传前压缩：长边超过 1600px 或体积 >300KB 的照片重绘为 JPEG（≤1600px，质量 0.82），
 * 避免手机原图撞后端 10MB 上限；GIF 与原图更小时原样返回，失败时兜底原文件。
 */
export async function compressImage(file) {
  if (!file || file.type === 'image/gif' || file.size <= MAX_DIRECT_BYTES) return file
  const url = URL.createObjectURL(file)
  try {
    const img = await loadImage(url)
    const scale = Math.min(1, MAX_EDGE / Math.max(img.naturalWidth, img.naturalHeight))
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(img.naturalWidth * scale))
    canvas.height = Math.max(1, Math.round(img.naturalHeight * scale))
    const ctx = canvas.getContext('2d')
    if (!ctx) return file
    // PNG 透明底转 JPEG 会变黑，先铺白底
    ctx.fillStyle = '#ffffff'
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
    const blob = await new Promise(resolve => canvas.toBlob(resolve, 'image/jpeg', QUALITY))
    if (!blob || blob.size >= file.size) return file
    const base = (file.name || 'photo').replace(/\.[^.]+$/, '')
    return new File([blob], `${base}.jpg`, { type: 'image/jpeg', lastModified: Date.now() })
  } catch (e) {
    return file
  } finally {
    URL.revokeObjectURL(url)
  }
}

function loadImage(url) {
  return new Promise((resolve, reject) => {
    const img = new Image()
    img.onload = () => resolve(img)
    img.onerror = reject
    img.src = url
  })
}
