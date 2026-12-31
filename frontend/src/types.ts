export interface User {
  id: string
  username: string
}

export interface Category {
  id: string
  name: string
  sort_order: number
  is_preset: boolean
}

export interface Attachment {
  id: string
  event_id: string
  sort_order: number
  sha256: string
  mime: string
  size_bytes: number
  width: number
  height: number
  thumb_url: string
  original_url: string
}

export interface TrashAttachment {
  id: string
  event_id: string
  event_title: string
  event_deleted: boolean
  sort_order: number
  sha256: string
  mime: string
  size_bytes: number
  width: number
  height: number
  thumb_url: string
  original_url: string
  download_url: string
  trashed_at: string | null
  expires_at: string | null
  days_left: number
  created_at: string | null
}

export interface TrashListResponse {
  items: TrashAttachment[]
  total: number
  max_items: number
  retention_days: number
}

export interface EventLog {
  id: string
  event_id: string
  action: string
  happened_at: string | null
  from_due_date: string | null
  to_due_date: string | null
  note: string
}

export type EventMode = 'reminder' | 'record'

export type EventStatus = 'overdue' | 'today' | 'upcoming' | 'later' | 'completed' | 'projected' | 'recorded'

export interface EventItem {
  id: string
  title: string
  category_id: string
  category_name: string
  mode: EventMode
  calendar_type: 'solar' | 'lunar'
  lunar_month: number | null
  lunar_day: number | null
  lunar_is_leap: boolean
  lunar_label: string | null
  next_due_date: string
  purchased_on: string | null
  repeat_unit: 'none' | 'day' | 'month' | 'year'
  repeat_interval: number
  repeat_mode: 'fixed_schedule' | 'after_completion'
  repeat_label: string
  lead_days: number
  note: string
  archived: boolean
  last_completed_at: string | null
  status: EventStatus
  days_until: number | null
  rev: number
  created_at: string
  updated_at: string | null
  attachment_count?: number
  cover_thumb_url?: string | null
  attachments?: Attachment[]
  logs?: EventLog[]
}

export interface TimelineItem {
  id: string
  title: string
  sort_date: string
  created_at: string
  category_id: string
  category_name: string
  mode: EventMode
  calendar_type: 'solar' | 'lunar'
  lunar_label: string | null
  next_due_date: string
  purchased_on: string | null
  repeat_unit: 'none' | 'day' | 'month' | 'year'
  repeat_interval: number
  repeat_mode: 'fixed_schedule' | 'after_completion'
  repeat_label: string
  lead_days: number
  note: string
  archived: boolean
  status: EventStatus
  days_until: number | null
  last_completed_at: string | null
  attachment_count: number
  cover_thumb_url: string | null
}

export interface TimelineResponse {
  items: TimelineItem[]
  total: number
  page: number
  page_size: number
}

export interface CalendarDay {
  date: string
  holidays: { name: string; is_off_day: boolean }[]
  events: {
    id: string
    title: string
    category_id: string
    category_name: string
    status: EventStatus
    is_real: boolean
    next_due_date: string
    lunar_label: string | null
  }[]
}

export interface CalendarResponse {
  year: number
  month: number
  days: CalendarDay[]
}

export interface NotifySettings {
  webhook_configured: boolean
  webhook_masked: string
  secret_configured: boolean
  secret_masked: string
  enabled: boolean
  holiday_remind_days: number
  default_lead_days: number
  holiday_last_sync: string
}

export interface NotificationLogItem {
  id: number
  type: string
  biz_date: string
  status: string
  error: string | null
  attempts: number
  sent_at: string | null
  created_at: string
  updated_at: string | null
}

export interface HolidaySyncLogItem {
  id: number
  year: number
  status: string
  message: string
  fetched_at: string
}

export interface HolidayItem {
  date: string
  name: string
  is_off_day: boolean
  year: number
}

export interface CalendarWeekendHighlight {
  start_date: string
  end_date: string
  days_until: number
  is_weekend: boolean
  weekday: string
}

export interface CalendarTermHighlight {
  name: string
  date: string
  days_until: number
  weekday: string
}

export interface CalendarFestivalHighlight {
  name: string
  date: string
  end_date: string | null
  is_holiday: boolean
  days_until: number
  weekday: string
}

export interface CalendarHighlights {
  today: string
  weekend: CalendarWeekendHighlight
  solar_terms: CalendarTermHighlight[]
  festivals: CalendarFestivalHighlight[]
}
