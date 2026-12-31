import { http } from './http'
import type {
  Attachment,
  CalendarHighlights,
  CalendarResponse,
  Category,
  EventItem,
  HolidayItem,
  HolidaySyncLogItem,
  NotificationLogItem,
  NotifySettings,
  TimelineResponse,
  TrashListResponse,
  User,
} from '../types'

export const authApi = {
  login: (password: string) => http.post<{ user: User }>('/auth/login', { password }).then((r) => r.data),
  logout: () => http.post('/auth/logout').then((r) => r.data),
  me: () => http.get<{ user: User }>('/auth/me').then((r) => r.data),
  logoutAll: () => http.post('/auth/logout-all').then((r) => r.data),
  changePassword: (old_password: string, new_password: string) =>
    http.put('/auth/password', { old_password, new_password }).then((r) => r.data),
}

export const categoryApi = {
  list: () => http.get<{ items: Category[] }>('/categories').then((r) => r.data.items),
  create: (name: string) => http.post<Category>('/categories', { name }).then((r) => r.data),
  update: (id: string, body: { name?: string; sort_order?: number }) =>
    http.put<Category>(`/categories/${id}`, body).then((r) => r.data),
  remove: (id: string) => http.delete(`/categories/${id}`).then((r) => r.data),
}

export const eventApi = {
  list: (params?: { q?: string; category_id?: string; include_archived?: boolean }) =>
    http.get<{ items: EventItem[]; total: number }>('/events', { params }).then((r) => r.data),
  get: (id: string) => http.get<EventItem>(`/events/${id}`).then((r) => r.data),
  create: (body: Record<string, any>) => http.post<EventItem>('/events', body).then((r) => r.data),
  update: (id: string, body: Record<string, any>) =>
    http.put<EventItem>(`/events/${id}`, body).then((r) => r.data),
  remove: (id: string) => http.delete(`/events/${id}`).then((r) => r.data),
  complete: (id: string, body: { done_on?: string | null; note?: string } = {}) =>
    http.post<EventItem>(`/events/${id}/complete`, body).then((r) => r.data),
}

export const attachmentApi = {
  upload: (eventId: string, files: File[]) => {
    const form = new FormData()
    files.forEach((f) => form.append('files', f))
    return http.post<{ items: Attachment[] }>(`/events/${eventId}/attachments`, form).then((r) => r.data.items)
  },
  remove: (eventId: string, attachmentId: string) =>
    http.delete(`/events/${eventId}/attachments/${attachmentId}`).then((r) => r.data),
}

export const trashApi = {
  list: () => http.get<TrashListResponse>('/attachments/trash').then((r) => r.data),
  restore: (attachmentId: string, eventId?: string) =>
    http
      .post<{ attachment: Attachment; event_id: string; event_title: string }>(
        `/attachments/trash/${attachmentId}/restore`,
        eventId ? { event_id: eventId } : {},
      )
      .then((r) => r.data),
  remove: (attachmentId: string) =>
    http.delete(`/attachments/trash/${attachmentId}`).then((r) => r.data),
  clear: () => http.delete<{ ok: boolean; purged: number }>('/attachments/trash').then((r) => r.data),
}

export const timelineApi = {
  list: (params: { q?: string; category_id?: string; mode?: 'reminder' | 'record'; page?: number; page_size?: number }) =>
    http.get<TimelineResponse>('/timeline', { params }).then((r) => r.data),
  calendar: (year: number, month: number) =>
    http.get<CalendarResponse>('/calendar', { params: { year, month } }).then((r) => r.data),
}

export const holidayApi = {
  list: (year: number) =>
    http.get<{ year: number; items: HolidayItem[] }>('/holidays', { params: { year } }).then((r) => r.data),
  status: () =>
    http
      .get<{ last_sync: string; logs: HolidaySyncLogItem[] }>('/holidays/status')
      .then((r) => r.data),
  upcoming: () => http.get<CalendarHighlights>('/holidays/upcoming').then((r) => r.data),
  sync: (years?: string) =>
    http
      .post<{ results: any[]; last_sync: string }>('/holidays/sync', null, { params: years ? { years } : undefined })
      .then((r) => r.data),
  importJson: (raw_json: string) =>
    http.post<{ results: any[]; last_sync: string }>('/holidays/import', { raw_json }).then((r) => r.data),
}

export const settingsApi = {
  getNotify: () => http.get<NotifySettings>('/settings/notify').then((r) => r.data),
  putNotify: (body: Record<string, any>) =>
    http.put<NotifySettings>('/settings/notify', body).then((r) => r.data),
  test: () => http.post<any>('/settings/notify/test').then((r) => r.data),
}

export const notifyApi = {
  logs: (limit = 30) =>
    http
      .get<{ items: NotificationLogItem[]; scheduler: { running: boolean; jobs: any[] } }>('/notifications/logs', {
        params: { limit },
      })
      .then((r) => r.data),
  runDigest: () => http.post<any>('/notifications/digest/run').then((r) => r.data),
}
