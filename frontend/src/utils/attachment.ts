export const MAX_IMAGE_BYTES = 20 * 1024 * 1024

export function isSupportedImageType(type: string, name = ''): boolean {
  if (type === 'image/png' || type === 'image/jpeg') return true
  if (!type) return /\.(png|jpe?g)$/i.test(name)
  return false
}

export function validateImageFile(file: File): string | null {
  if (!isSupportedImageType(file.type, file.name)) {
    return `${file.name || '图片'} 仅支持 PNG / JPEG 格式，未添加`
  }
  if (file.size > MAX_IMAGE_BYTES) {
    return `${file.name || '图片'} 超过 20MB，无法上传`
  }
  return null
}

export function filterValidImages(files: File[]): { valid: File[]; errors: string[] } {
  const valid: File[] = []
  const errors: string[] = []
  for (const f of files) {
    const err = validateImageFile(f)
    if (err) errors.push(err)
    else valid.push(f)
  }
  return { valid, errors }
}

/* ---------------- 剪贴板粘贴（Ctrl+V）图片 ---------------- */

function two(n: number): string {
  return n < 10 ? `0${n}` : String(n)
}

function stamp(d = new Date()): string {
  return `${d.getFullYear()}${two(d.getMonth() + 1)}${two(d.getDate())}-${two(d.getHours())}${two(d.getMinutes())}${two(d.getSeconds())}`
}

const EXT_BY_TYPE: Record<string, string> = {
  'image/png': 'png',
  'image/jpeg': 'jpg',
  'image/gif': 'gif',
  'image/webp': 'webp',
  'image/bmp': 'bmp',
}

function renamePasted(file: File, index: number): File {
  const ext = EXT_BY_TYPE[file.type] || (file.name.split('.').pop() || 'png').toLowerCase()
  const suffix = index === 0 ? '' : `-${index + 1}`
  const name = `粘贴图片-${stamp()}${suffix}.${ext}`
  try {
    return new File([file], name, { type: file.type || 'application/octet-stream', lastModified: Date.now() })
  } catch {
    return file
  }
}

/** 从粘贴事件中提取剪贴板里的图片（不含文字）。无名截图自动命名为 粘贴图片-YYYYMMDD-HHmmss。 */
export function clipboardImageFiles(e: ClipboardEvent): File[] {
  const dt = e.clipboardData
  if (!dt) return []
  const raw: File[] = []
  const items = dt.items ? Array.from(dt.items) : []
  for (const item of items) {
    if (item.kind !== 'file') continue
    if (!item.type.startsWith('image/')) continue
    const f = item.getAsFile()
    if (f) raw.push(f)
  }
  if (!raw.length && dt.files) {
    for (const f of Array.from(dt.files)) {
      if (f.type.startsWith('image/')) raw.push(f)
    }
  }
  return raw.map((f, i) => renamePasted(f, i))
}
