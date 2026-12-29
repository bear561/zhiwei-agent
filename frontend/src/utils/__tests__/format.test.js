import { describe, expect, it } from 'vitest'
import { formatPrice } from '../format'

describe('formatPrice', () => {
  it('把分字符串转换为两位小数的元', () => {
    expect(formatPrice('8000')).toBe('80.00')
  })

  it('null 按 0 处理', () => {
    expect(formatPrice(null)).toBe('0.00')
  })
})
