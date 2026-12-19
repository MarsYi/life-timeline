import dayjs from 'dayjs'
import type { EventItem, EventStatus } from '../types'

export const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

export function fmtDate(value?: string | null, pattern = 'YYYY-MM-DD'): string {
  if (!value) return ''
  return dayjs(value).format(pattern)
}

export function fmtDateTime(value?: string | null): string {
  if (!value) return ''
  return dayjs(value).format('YYYY-MM-DD HH:mm')
}

export function fmtAmount(value?: number | null): string {
  if (value === null || value === undefined) return ''
  return `¥${Number(value).toFixed(2)}`
}

export function fmtSize(size: number): string {
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

export const STATUS_META: Record<EventStatus, { label: string; type: 'error' | 'warning' | 'info' | 'success' | 'default'; color: string }> = {
  overdue: { label: '已逾期', type: 'error', color: '#E5484D' },
  today: { label: '今天到期', type: 'warning', color: '#17181A' },
  upcoming: { label: '即将到期', type: 'info', color: '#B26A00' },
  later: { label: '未到期', type: 'default', color: '#9AA0A8' },
  completed: { label: '已完成', type: 'success', color: '#12805C' },
  projected: { label: '预计', type: 'default', color: '#C4C7CC' },
}

export function statusClass(status: EventStatus | string): string {
  const key = ['overdue', 'today', 'upcoming', 'later', 'completed', 'projected'].includes(status) ? status : 'later'
  return `lt-pill lt-pill--${key}`
}

export function statusLabel(status: EventStatus): string {
  return STATUS_META[status]?.label || status
}

export function daysText(ev: Pick<EventItem, 'status' | 'days_until'>): string {
  if (ev.status === 'completed') return '已归档'
  if (ev.days_until === null || ev.days_until === undefined) return ''
  if (ev.days_until === 0) return '今天'
  if (ev.days_until > 0) return `${ev.days_until} 天后`
  return `逾期 ${Math.abs(ev.days_until)} 天`
}

export function eventSubtitle(ev: Pick<EventItem, 'calendar_type' | 'lunar_label' | 'next_due_date'>): string {
  if (ev.calendar_type === 'lunar' && ev.lunar_label) return `${ev.lunar_label} · 公历 ${ev.next_due_date}`
  return `公历 ${ev.next_due_date}`
}

export function daysSince(value?: string | null): number | null {
  if (!value) return null
  return dayjs().startOf('day').diff(dayjs(value).startOf('day'), 'day')
}

export function weekdayOf(dateStr: string): string {
  return WEEKDAYS[dayjs(dateStr).day()]
}

export function todayStr(): string {
  return dayjs().format('YYYY-MM-DD')
}
