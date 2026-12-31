<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  NButton,
  NInput,
  NPagination,
  NSpin,
  useMessage,
} from 'naive-ui'
import { categoryApi, holidayApi, timelineApi } from '../api'
import { errorMessage } from '../api/http'
import type { CalendarFestivalHighlight, CalendarHighlights, Category, EventItem, EventStatus, TimelineItem } from '../types'
import { STATUS_META, daysSince, daysText, statusClass, weekdayOf } from '../utils/format'
import { categoryTheme } from '../utils/category'
import EventFormDrawer from '../components/EventFormDrawer.vue'
import EventDetailDrawer from '../components/EventDetailDrawer.vue'
import AppIcon from '../components/AppIcon.vue'
import CategoryBadge from '../components/CategoryBadge.vue'

const message = useMessage()

const loading = ref(false)
const categories = ref<Category[]>([])
const q = ref('')
const categoryId = ref<string | null>('')
const page = ref(1)
const pageSize = 20
const items = ref<TimelineItem[]>([])
const total = ref(0)
const records = ref<TimelineItem[]>([])
const recordsTotal = ref(0)
const recordsPage = ref(1)
const recordsPageSize = 20
const recordsLoading = ref(false)

const formShow = ref(false)
const formEventId = ref<string | null>(null)
const detailShow = ref(false)
const detailEventId = ref<string | null>(null)

interface CalendarEntry {
  key: string
  date: string
  title: string
  kind: string
  detail: string
  days_until: number
  color: string
  bg: string
  border: string
  icon: string
  isHoliday?: boolean
}

type TimelineRow =
  | { kind: 'event'; key: string; sortDate: string; item: TimelineItem }
  | { kind: 'calendar'; key: string; sortDate: string; entry: CalendarEntry }

const HOLIDAY_VISIBLE_KEY = 'lt-calendar-holidays-visible'
const calendarHighlights = ref<CalendarHighlights | null>(null)
const showHolidays = ref(true)

const calendarEntries = computed<CalendarEntry[]>(() => {
  const h = calendarHighlights.value
  if (!h) return []
  const entries: CalendarEntry[] = []
  const wd = h.weekend
  entries.push({
    key: 'weekend',
    date: wd.is_weekend ? h.today : wd.start_date,
    title: wd.is_weekend ? '周末进行中' : '周末休息',
    kind: '周末',
    detail: `${wd.start_date.slice(5)} 周六 ~ ${wd.end_date.slice(5)} 周日`,
    days_until: wd.days_until,
    color: '#3F7A6A',
    bg: '#E9F3EE',
    border: '#CFE2D8',
    icon: 'calendar',
  })

  const term = h.solar_terms[0]
  if (term) {
    entries.push({
      key: `term-${term.date}`,
      date: term.date,
      title: term.name,
      kind: '节气',
      detail: `二十四节气 · ${term.weekday}`,
      days_until: term.days_until,
      color: '#A76A1C',
      bg: '#FBF1DF',
      border: '#EBD4AF',
      icon: 'sun',
    })
  }

  const picked: CalendarFestivalHighlight[] = []
  if (h.festivals[0]) picked.push(h.festivals[0])
  const holiday = h.festivals.find((f) => f.is_holiday && !picked.includes(f))
  const extra = holiday || h.festivals.find((f) => !picked.includes(f))
  if (extra) picked.push(extra)

  for (const f of picked) {
    entries.push({
      key: `festival-${f.date}-${f.name}`,
      date: f.date,
      title: f.name,
      kind: '节日',
      detail: f.is_holiday && f.end_date && f.end_date !== f.date
        ? `${f.date.slice(5)} ~ ${f.end_date.slice(5)} · ${f.weekday}`
        : `${f.date.slice(5)} · ${f.weekday}`,
      days_until: f.days_until,
      color: '#B4532F',
      bg: '#FBEDE4',
      border: '#EBCFB9',
      icon: 'gift',
      isHoliday: f.is_holiday,
    })
  }

  return entries.sort((a, b) => a.date.localeCompare(b.date)).slice(0, 4)
})

const mergedRows = computed<TimelineRow[]>(() => {
  const rows: TimelineRow[] = []
  if (showHolidays.value && page.value === 1) {
    for (const entry of calendarEntries.value) {
      rows.push({ kind: 'calendar', key: `calendar-${entry.key}`, sortDate: entry.date, entry })
    }
  }
  for (const item of items.value) {
    rows.push({ kind: 'event', key: `event-${item.id}`, sortDate: item.sort_date, item })
  }
  return rows.sort((a, b) => {
    const diff = a.sortDate.localeCompare(b.sortDate)
    if (diff !== 0) return diff
    if (a.kind === b.kind) return 0
    return a.kind === 'event' ? -1 : 1
  })
})

function toggleHolidays() {
  showHolidays.value = !showHolidays.value
  try {
    localStorage.setItem(HOLIDAY_VISIBLE_KEY, showHolidays.value ? '1' : '0')
  } catch {
    // 忽略浏览器禁用存储的情况
  }
}

const categoryFilters = computed(() =>
  categories.value.map((c) => ({ ...c, theme: categoryTheme(c.id, c.name) })),
)

function selectCategory(id: string) {
  categoryId.value = id
  resetAndLoad()
}

const filterSummary = computed(() => {
  const parts: string[] = []
  if (categoryId.value) parts.push(categories.value.find((c) => c.id === categoryId.value)?.name || '')
  if (q.value.trim()) parts.push(`关键词“${q.value.trim()}”`)
  return parts.join(' · ')
})

const hero = computed<TimelineItem | null>(() => {
  const active = items.value.filter((i) => !i.archived && i.status !== 'completed')
  if (!active.length) return null
  return [...active].sort((a, b) => (a.days_until ?? 99999) - (b.days_until ?? 99999))[0]
})

const heroTone = computed(() => {
  if (!hero.value) return 'text-ink'
  if (hero.value.status === 'overdue') return 'text-danger'
  if (hero.value.status === 'today') return 'text-accent'
  return 'text-ink'
})

const stats = computed(() => {
  const active = items.value.filter((i) => !i.archived && i.status !== 'completed')
  const overdue = active.filter((i) => i.status === 'overdue').length
  const soon = active.filter((i) => i.status === 'today' || i.status === 'upcoming').length
  const done = items.value.filter((i) => i.archived || i.status === 'completed').length
  return { overdue, soon, done }
})

const statsCaption = computed(() =>
  total.value > pageSize ? `当前列表 · 第 ${page.value} 页` : '当前列表',
)

async function loadCategories() {
  try {
    categories.value = await categoryApi.list()
  } catch (err) {
    message.error(errorMessage(err))
  }
}

async function load() {
  loading.value = true
  try {
    const common = {
      q: q.value.trim() || undefined,
      category_id: categoryId.value || undefined,
    }
    const [data, rec] = await Promise.all([
      timelineApi.list({ ...common, mode: 'reminder', page: page.value, page_size: pageSize }),
      timelineApi.list({ ...common, mode: 'record', page: 1, page_size: recordsPageSize }),
    ])
    items.value = data.items
    total.value = data.total
    records.value = rec.items
    recordsTotal.value = rec.total
    recordsPage.value = 1
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    loading.value = false
  }
}

async function loadMoreRecords() {
  if (recordsLoading.value || records.value.length >= recordsTotal.value) return
  recordsLoading.value = true
  try {
    const next = recordsPage.value + 1
    const data = await timelineApi.list({
      q: q.value.trim() || undefined,
      category_id: categoryId.value || undefined,
      mode: 'record',
      page: next,
      page_size: recordsPageSize,
    })
    recordsPage.value = next
    recordsTotal.value = data.total
    records.value = [...records.value, ...data.items]
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    recordsLoading.value = false
  }
}

async function loadHighlights() {
  try {
    calendarHighlights.value = await holidayApi.upcoming()
  } catch (err) {
    message.error(errorMessage(err))
  }
}

function resetAndLoad() {
  page.value = 1
  load()
}

function resetFilters() {
  q.value = ''
  categoryId.value = ''
  resetAndLoad()
}

function openForm() {
  formEventId.value = null
  formShow.value = true
}

function openItem(item: TimelineItem) {
  detailEventId.value = item.id
  detailShow.value = true
}

function onEditEvent(ev: EventItem) {
  detailShow.value = false
  formEventId.value = ev.id
  formShow.value = true
}

function statusMeta(item: TimelineItem) {
  return STATUS_META[(item.status || 'later') as EventStatus] || STATUS_META.later
}

function eventDays(item: TimelineItem): string {
  return daysText(item as unknown as EventItem)
}

function eventDaysSince(item: TimelineItem): number | null {
  return daysSince(item.last_completed_at)
}

function categoryColor(item: { category_id: string; category_name: string }): string {
  return categoryTheme(item.category_id, item.category_name).color
}

onMounted(async () => {
  try {
    if (localStorage.getItem(HOLIDAY_VISIBLE_KEY) === '0') showHolidays.value = false
  } catch {
    // 忽略浏览器禁用存储的情况
  }
  await loadCategories()
  await Promise.all([load(), loadHighlights()])
})
</script>

<template>
  <div class="space-y-7">
    <!-- header -->
    <div class="flex items-end justify-between gap-4 flex-wrap">
      <div>
        <div class="lt-eyebrow mb-2.5">Timeline</div>
        <h1 class="lt-page-title">时间线</h1>
        <p class="lt-page-sub">按到期日期排列的重要日子，点击查看详情与票据附件。</p>
      </div>
      <div class="flex items-center gap-2 flex-wrap">
        <n-button type="primary" size="large" @click="openForm">
          <template #icon>
            <AppIcon name="plus" :size="16" />
          </template>
          新建事件
        </n-button>
      </div>
    </div>

    <!-- spotlight -->
    <section v-if="hero" class="lt-card lt-hero-card lt-rise p-5 sm:p-7">
      <div class="flex flex-col lg:flex-row gap-6 lg:gap-10">
        <div class="flex-1 min-w-0">
          <div class="flex items-center gap-2 lt-eyebrow">
            <span class="w-1.5 h-1.5 rounded-full bg-accent" />
            下一件重要的事
          </div>

          <div class="mt-5 flex items-end gap-6 sm:gap-8 flex-wrap">
            <div class="shrink-0">
              <div class="lt-num leading-[0.88] text-[54px] sm:text-[64px] font-medium" :class="heroTone">
                <template v-if="hero.status === 'today'">今天</template>
                <template v-else>
                  {{ Math.abs(hero.days_until ?? 0) }}<span class="text-[17px] font-normal text-muted ml-1.5 tracking-normal">天</span>
                </template>
              </div>
              <div class="mt-3 text-[11.5px] text-faint">
                {{ hero.status === 'overdue' ? '已逾期未处理' : hero.status === 'today' ? '今天到期' : '距离到期' }}
              </div>
            </div>

            <div class="min-w-0 pb-0.5">
              <h2 class="text-[20px] sm:text-[23px] font-semibold tracking-[-0.02em] text-ink leading-snug break-words">
                {{ hero.title }}
              </h2>
              <div class="mt-2.5 flex flex-wrap items-center gap-x-3 gap-y-1.5 text-[12.5px] text-muted">
                <span class="inline-flex items-center gap-1.5">
                  <AppIcon name="calendar" :size="14" class="text-faint" />
                  <span class="lt-mono text-[12px]">{{ hero.next_due_date }} · {{ weekdayOf(hero.next_due_date) }}</span>
                </span>
                <span class="text-faint">/</span>
                <CategoryBadge :category-id="hero.category_id" :name="hero.category_name" size="sm" />
                <template v-if="hero.lunar_label">
                  <span class="text-faint">/</span>
                  <span>{{ hero.lunar_label }}</span>
                </template>
                <span class="text-faint">/</span>
                <span>{{ hero.repeat_label }}</span>
              </div>
              <p v-if="hero.note" class="mt-3 text-[13px] text-muted leading-relaxed line-clamp-2 max-w-[520px]">
                {{ hero.note }}
              </p>
            </div>
          </div>
        </div>

        <div
          class="lg:w-[228px] shrink-0 border-t lg:border-t-0 lg:border-l border-line pt-5 lg:pt-0 lg:pl-8 flex lg:flex-col gap-5 lg:justify-between"
        >
          <div class="flex-1">
            <div class="lt-eyebrow !text-[10px] mb-3.5">{{ statsCaption }}</div>
            <div class="grid grid-cols-3 lg:grid-cols-1 gap-4">
              <div class="flex flex-col lg:flex-row lg:items-baseline lg:justify-between gap-1">
                <span class="text-[12px] text-muted">已逾期</span>
                <span class="lt-num text-[20px] leading-none" :class="stats.overdue ? 'text-danger' : 'text-faint'">{{ stats.overdue }}</span>
              </div>
              <div class="flex flex-col lg:flex-row lg:items-baseline lg:justify-between gap-1">
                <span class="text-[12px] text-muted">即将到期</span>
                <span class="lt-num text-[20px] leading-none" :class="stats.soon ? 'text-amber' : 'text-faint'">{{ stats.soon }}</span>
              </div>
              <div class="flex flex-col lg:flex-row lg:items-baseline lg:justify-between gap-1">
                <span class="text-[12px] text-muted">已完成</span>
                <span class="lt-num text-[20px] leading-none text-ink">{{ stats.done }}</span>
              </div>
            </div>
          </div>
          <button
            type="button"
            class="lt-link-quiet hidden lg:inline-flex items-center gap-1.5 text-[12.5px] text-ink hover:text-accent"
            @click="openItem(hero)"
          >
            查看详情
            <AppIcon name="arrow-right" :size="14" />
          </button>
        </div>
      </div>
    </section>

    <!-- filter -->
    <div class="space-y-3">
      <div class="flex flex-col md:flex-row gap-2.5">
        <n-input
          v-model:value="q"
          placeholder="搜索标题、备注、分类…"
          clearable
          size="large"
          class="flex-1"
          @keyup.enter="resetAndLoad"
          @clear="resetAndLoad"
        >
          <template #prefix>
            <AppIcon name="search" :size="16" class="text-faint" />
          </template>
        </n-input>
        <div class="flex gap-2">
          <n-button size="large" secondary type="primary" @click="resetAndLoad">搜索</n-button>
          <n-button v-if="q || categoryId" size="large" quaternary @click="resetFilters">重置</n-button>
        </div>
      </div>
      <div class="flex flex-wrap gap-2" role="group" aria-label="按分类筛选">
        <button
          type="button"
          class="lt-cat-chip"
          :class="{ 'is-active': !categoryId }"
          :style="!categoryId ? { color: 'var(--lt-ink)', backgroundColor: '#fff', borderColor: 'var(--lt-line-strong)' } : undefined"
          @click="selectCategory('')"
        >
          <span class="lt-cat-chip__icon bg-[#F0E8DB] text-muted">
            <AppIcon name="layers" :size="12" />
          </span>
          全部分类
        </button>
        <button
          v-for="c in categoryFilters"
          :key="c.id"
          type="button"
          class="lt-cat-chip"
          :class="{ 'is-active': categoryId === c.id }"
          :style="categoryId === c.id ? { color: c.theme.color, backgroundColor: c.theme.bg, borderColor: c.theme.border } : undefined"
          @click="selectCategory(c.id)"
        >
          <span
            class="lt-cat-chip__icon"
            :style="{ color: c.theme.color, backgroundColor: c.theme.bg }"
          >
            <AppIcon :name="c.theme.icon" :size="12" :stroke-width="1.8" />
          </span>
          {{ c.name }}
        </button>
      </div>
      <div class="flex items-center gap-2 text-[12px] text-faint">
        <span>
          <template v-if="filterSummary">当前筛选：{{ filterSummary }} · 共 {{ total }} 条事件</template>
          <template v-else>共 {{ total }} 条事件</template>
        </span>
        <button
          type="button"
          class="lt-eye-btn"
          :aria-pressed="showHolidays"
          :aria-label="showHolidays ? '隐藏日历提醒' : '显示日历提醒'"
          :title="showHolidays ? '隐藏日历提醒' : '显示日历提醒'"
          @click="toggleHolidays"
        >
          <AppIcon :name="showHolidays ? 'eye' : 'eye-off'" :size="13" />
        </button>
      </div>
    </div>

    <!-- list -->
    <n-spin :show="loading">
      <div class="space-y-3">
        <div v-if="mergedRows.length" class="space-y-3">
          <template v-for="(row, idx) in mergedRows" :key="row.key">
            <div
              v-if="row.kind === 'event'"
              class="grid grid-cols-[50px_14px_minmax(0,1fr)] sm:grid-cols-[88px_24px_minmax(0,1fr)] gap-x-2 sm:gap-x-4"
              :class="idx < 8 ? 'lt-rise' : ''"
              :style="idx < 8 ? { animationDelay: `${idx * 28}ms` } : undefined"
            >
              <!-- date -->
              <div class="pt-4 sm:pt-[18px] sm:pr-1 sm:text-right">
                <div class="lt-mono text-[10.5px] text-faint leading-none">{{ row.item.sort_date.slice(0, 7) }}</div>
                <div class="lt-num text-[24px] sm:text-[26px] font-medium text-ink leading-none mt-1.5">
                  {{ row.item.sort_date.slice(8, 10) }}
                </div>
                <div class="text-[11px] text-faint mt-1.5">{{ weekdayOf(row.item.sort_date) }}</div>
              </div>

              <!-- rail -->
              <div class="relative flex justify-center">
                <span
                  class="absolute top-0 left-1/2 -translate-x-1/2 w-px bg-line"
                  :class="idx === mergedRows.length - 1 ? 'h-[36px]' : 'bottom-[-12px]'"
                />
                <span
                  class="relative z-10 mt-[21px] w-[9px] h-[9px] rounded-full ring-4 ring-bg shrink-0"
                  :style="{ backgroundColor: statusMeta(row.item).color }"
                />
              </div>

              <!-- card -->
              <div
                class="lt-card lt-row-card cursor-pointer p-4 sm:p-[18px] min-w-0"
                @click="openItem(row.item)"
              >
                <div class="flex gap-3.5 sm:gap-4">
                  <CategoryBadge
                    variant="tile"
                    size="lg"
                    :category-id="row.item.category_id"
                    :name="row.item.category_name"
                    class="mt-0.5"
                  />
                  <div class="flex-1 min-w-0">
                    <div class="flex items-center gap-2 flex-wrap">
                      <h3
                        class="text-[15px] sm:text-[16px] font-semibold tracking-[-0.01em] text-ink break-words"
                        :class="{ 'line-through !text-muted': row.item.archived }"
                      >
                        {{ row.item.title }}
                      </h3>
                      <span :class="statusClass(row.item.archived ? 'completed' : row.item.status)">
                        {{ row.item.archived ? '已完成' : statusMeta(row.item).label }}
                      </span>
                    </div>

                    <div class="mt-2 flex flex-wrap items-center gap-x-2.5 gap-y-1 text-[12px] text-muted">
                      <span class="font-medium" :style="{ color: categoryColor(row.item) }">{{ row.item.category_name }}</span>
                      <span class="text-faint">·</span>
                      <span class="lt-mono text-[11.5px]">到期 {{ row.item.next_due_date }}</span>
                      <template v-if="row.item.purchased_on">
                        <span class="text-faint">·</span>
                        <span class="lt-mono text-[11.5px]">购入 {{ row.item.purchased_on }}</span>
                      </template>
                      <template v-if="row.item.lunar_label">
                        <span class="text-faint">·</span>
                        <span>{{ row.item.lunar_label }}</span>
                      </template>
                      <template v-if="!row.item.archived && eventDays(row.item)">
                        <span class="text-faint">·</span>
                        <span class="font-medium" :style="{ color: statusMeta(row.item).color }">{{ eventDays(row.item) }}</span>
                      </template>
                      <template v-if="row.item.last_completed_at && eventDaysSince(row.item) !== null">
                        <span class="text-faint">·</span>
                        <span>上次完成后已过 <span class="font-medium text-ink">{{ eventDaysSince(row.item) }} 天</span></span>
                      </template>
                    </div>

                    <p v-if="row.item.note" class="text-[13px] text-muted mt-2.5 line-clamp-2 leading-relaxed">
                      {{ row.item.note }}
                    </p>

                    <div class="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1 text-[11.5px] text-faint">
                      <span class="inline-flex items-center gap-1.5">
                        <AppIcon name="layers" :size="13" />
                        {{ row.item.repeat_label }}
                      </span>
                      <span class="inline-flex items-center gap-1.5">
                        <AppIcon name="image" :size="13" />
                        {{ row.item.attachment_count ? `${row.item.attachment_count} 张票据附件` : '暂无附件' }}
                      </span>
                    </div>
                  </div>

                  <div v-if="row.item.cover_thumb_url" class="shrink-0 hidden sm:block">
                    <img
                      :src="row.item.cover_thumb_url"
                      alt=""
                      class="w-[64px] h-[64px] rounded-[10px] object-cover border border-line bg-surface-soft"
                    />
                  </div>
                </div>
              </div>
            </div>

            <div
              v-else
              class="grid grid-cols-[50px_14px_minmax(0,1fr)] sm:grid-cols-[88px_24px_minmax(0,1fr)] gap-x-2 sm:gap-x-4"
              :class="idx < 8 ? 'lt-rise' : ''"
              :style="idx < 8 ? { animationDelay: `${idx * 28}ms` } : undefined"
            >
              <!-- date -->
              <div class="pt-3 sm:pt-[14px] sm:pr-1 sm:text-right">
                <div class="lt-mono text-[10.5px] text-faint leading-none">{{ row.entry.date.slice(0, 7) }}</div>
                <div class="lt-num text-[24px] sm:text-[26px] font-medium text-ink-2 leading-none mt-1.5">
                  {{ row.entry.date.slice(8, 10) }}
                </div>
                <div class="text-[11px] text-faint mt-1.5">{{ weekdayOf(row.entry.date) }}</div>
              </div>

              <!-- rail -->
              <div class="relative flex justify-center">
                <span
                  class="absolute top-0 left-1/2 -translate-x-1/2 w-px bg-line"
                  :class="idx === mergedRows.length - 1 ? 'h-[36px]' : 'bottom-[-12px]'"
                />
                <span
                  class="relative z-10 mt-[17px] w-[9px] h-[9px] rounded-full ring-4 ring-bg shrink-0 border-2"
                  :style="{ borderColor: row.entry.color, backgroundColor: 'var(--lt-surface)' }"
                />
              </div>

              <!-- card -->
              <div class="lt-card lt-hint-row flex items-center gap-3 sm:gap-3.5 px-3.5 sm:px-4 py-3 min-w-0">
                <span
                  class="w-9 h-9 rounded-[11px] border flex items-center justify-center shrink-0"
                  :style="{ color: row.entry.color, backgroundColor: row.entry.bg, borderColor: row.entry.border }"
                >
                  <AppIcon :name="row.entry.icon" :size="17" />
                </span>
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-2 flex-wrap">
                    <h3 class="text-[14.5px] sm:text-[15px] font-semibold tracking-[-0.01em] text-ink leading-tight">
                      {{ row.entry.title }}
                    </h3>
                    <span
                      class="inline-flex items-center h-[19px] px-1.5 rounded-[5px] text-[10.5px] font-medium leading-none border"
                      :style="{ color: row.entry.color, backgroundColor: row.entry.bg, borderColor: row.entry.border }"
                    >
                      {{ row.entry.kind }}
                    </span>
                    <span
                      v-if="row.entry.isHoliday"
                      class="inline-flex items-center h-[19px] px-1.5 rounded-[5px] text-[10.5px] font-medium leading-none text-success bg-[#EDF4E8] border border-[#D5E4CC]"
                    >
                      放假
                    </span>
                  </div>
                  <div class="mt-1.5 text-[12px] text-muted leading-snug">{{ row.entry.detail }}</div>
                </div>
                <div class="shrink-0 text-right leading-none pr-0.5">
                  <template v-if="row.entry.days_until === 0">
                    <span class="text-[14px] font-medium" :style="{ color: row.entry.color }">今天</span>
                  </template>
                  <template v-else>
                    <span class="lt-num text-[21px] font-medium" :style="{ color: row.entry.color }">{{ row.entry.days_until }}</span>
                    <span class="text-[11px] text-muted ml-1">天后</span>
                  </template>
                </div>
              </div>
            </div>
          </template>
        </div>

        <div v-if="!loading && !items.length && !records.length" class="lt-card py-16 px-6 flex flex-col items-center text-center">
          <div class="w-11 h-11 rounded-full border border-line flex items-center justify-center text-faint">
            <AppIcon name="calendar" :size="20" />
          </div>
          <div class="mt-4 text-[15px] font-medium text-ink">还没有事件或记录</div>
          <p class="mt-1.5 text-[13px] text-muted">添加一个需要提醒的事件，或记录一件已经发生的事。</p>
          <n-button class="mt-5" type="primary" @click="openForm">
            <template #icon>
              <AppIcon name="plus" :size="16" />
            </template>
            新建事件
          </n-button>
        </div>

        <div v-if="records.length" class="space-y-3 pt-5">
          <div class="flex items-end justify-between gap-3 flex-wrap">
            <div>
              <div class="lt-eyebrow mb-1.5">Records</div>
              <h2 class="text-[17px] sm:text-[19px] font-semibold tracking-[-0.015em] text-ink">往期记录</h2>
            </div>
            <div class="text-[12px] text-faint">共 {{ recordsTotal }} 条 · 按发生日期倒序</div>
          </div>
          <div class="space-y-2.5">
            <div
              v-for="(item, idx) in records"
              :key="`record-${item.id}`"
              class="lt-card lt-row-card cursor-pointer p-4 sm:px-[18px] sm:py-[15px] lt-rise"
              :style="idx < 8 ? { animationDelay: `${idx * 24}ms` } : undefined"
              @click="openItem(item)"
            >
              <div class="flex items-center gap-3 sm:gap-4 min-w-0">
                <div class="shrink-0 w-[46px] sm:w-[54px] text-center">
                  <div class="lt-mono text-[10.5px] text-faint leading-none">{{ item.next_due_date.slice(0, 7) }}</div>
                  <div class="lt-num text-[22px] sm:text-[24px] font-medium text-ink leading-none mt-1.5">
                    {{ item.next_due_date.slice(8, 10) }}
                  </div>
                  <div class="text-[10.5px] text-faint mt-1">{{ weekdayOf(item.next_due_date) }}</div>
                </div>
                <CategoryBadge
                  variant="tile"
                  size="md"
                  :category-id="item.category_id"
                  :name="item.category_name"
                  class="shrink-0"
                />
                <div class="flex-1 min-w-0">
                  <div class="flex items-center gap-2 flex-wrap">
                    <h3 class="text-[14.5px] sm:text-[15.5px] font-semibold tracking-[-0.01em] text-ink break-words">
                      {{ item.title }}
                    </h3>
                    <span :class="statusClass('recorded')">已记录</span>
                  </div>
                  <div class="mt-1.5 flex flex-wrap items-center gap-x-2.5 gap-y-1 text-[12px] text-muted">
                    <span class="font-medium" :style="{ color: categoryColor(item) }">{{ item.category_name }}</span>
                    <span class="text-faint">·</span>
                    <span class="lt-mono text-[11.5px]">发生于 {{ item.next_due_date }}</span>
                    <template v-if="item.purchased_on">
                      <span class="text-faint">·</span>
                      <span class="lt-mono text-[11.5px]">购入 {{ item.purchased_on }}</span>
                    </template>
                    <span class="text-faint">·</span>
                    <span class="inline-flex items-center gap-1">
                      <AppIcon name="image" :size="12" />
                      {{ item.attachment_count ? `${item.attachment_count} 张附件` : '暂无附件' }}
                    </span>
                  </div>
                  <p v-if="item.note" class="text-[12.5px] text-muted mt-2 line-clamp-2 leading-relaxed">
                    {{ item.note }}
                  </p>
                </div>
                <div v-if="item.cover_thumb_url" class="shrink-0 hidden sm:block">
                  <img
                    :src="item.cover_thumb_url"
                    alt=""
                    class="w-[54px] h-[54px] rounded-[10px] object-cover border border-line bg-surface-soft"
                  />
                </div>
              </div>
            </div>
          </div>
          <div v-if="records.length < recordsTotal" class="flex justify-center pt-1">
            <n-button secondary :loading="recordsLoading" @click="loadMoreRecords">加载更多记录</n-button>
          </div>
        </div>
      </div>
    </n-spin>

    <div v-if="total > pageSize" class="flex justify-center pt-2">
      <n-pagination v-model:page="page" :item-count="total" :page-size="pageSize" @update:page="load" />
    </div>

    <EventFormDrawer v-model:show="formShow" :event-id="formEventId" :categories="categories" @saved="load" />
    <EventDetailDrawer
      v-model:show="detailShow"
      :event-id="detailEventId"
      @changed="load"
      @edit="onEditEvent"
    />
  </div>
</template>
