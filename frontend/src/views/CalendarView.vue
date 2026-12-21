<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import dayjs from 'dayjs'
import { NButton, NDrawer, NDrawerContent, NSpin, useMessage } from 'naive-ui'
import { categoryApi, timelineApi } from '../api'
import { errorMessage } from '../api/http'
import type { CalendarDay, CalendarResponse, Category, EventItem } from '../types'
import { STATUS_META, WEEKDAYS, statusClass } from '../utils/format'
import { categoryTheme } from '../utils/category'
import EventDetailDrawer from '../components/EventDetailDrawer.vue'
import EventFormDrawer from '../components/EventFormDrawer.vue'
import AppIcon from '../components/AppIcon.vue'
import CategoryBadge from '../components/CategoryBadge.vue'

const message = useMessage()
const cursor = ref(dayjs().startOf('month'))
const data = ref<CalendarResponse | null>(null)
const loading = ref(false)
const selectedDate = ref<string | null>(null)
const dayDrawerShow = ref(false)
const detailShow = ref(false)
const detailEventId = ref<string | null>(null)
const categories = ref<Category[]>([])
const formShow = ref(false)
const formEventId = ref<string | null>(null)

const today = dayjs().format('YYYY-MM-DD')

const weekdayHeaders = ['一', '二', '三', '四', '五', '六', '日']

const dayMap = computed<Record<string, CalendarDay>>(() => {
  const map: Record<string, CalendarDay> = {}
  for (const d of data.value?.days || []) map[d.date] = d
  return map
})

interface Cell {
  date: string
  dayNum: number
  inMonth: boolean
  isToday: boolean
  isWeekend: boolean
  events: CalendarDay['events']
  holidays: CalendarDay['holidays']
}

const cells = computed<Cell[]>(() => {
  const first = cursor.value.startOf('month')
  const daysInMonth = first.daysInMonth() || 30
  const offset = (first.day() + 6) % 7
  const total = Math.ceil((offset + daysInMonth) / 7) * 7
  const out: Cell[] = []
  for (let i = 0; i < total; i++) {
    const d = first.add(i - offset, 'day')
    const key = d.format('YYYY-MM-DD')
    const inMonth = d.month() === first.month()
    const info = inMonth ? dayMap.value[key] : undefined
    out.push({
      date: key,
      dayNum: d.date(),
      inMonth,
      isToday: key === today,
      isWeekend: d.day() === 0 || d.day() === 6,
      events: info?.events || [],
      holidays: info?.holidays || [],
    })
  }
  return out
})

const monthCount = computed(() => {
  const key = cursor.value.format('YYYY-MM')
  return (data.value?.days || []).filter((d) => d.date.startsWith(key) && d.events.length).length
})

const selectedDay = computed<CalendarDay | null>(() => {
  if (!selectedDate.value) return null
  return dayMap.value[selectedDate.value] || { date: selectedDate.value, events: [], holidays: [] }
})

async function load() {
  loading.value = true
  try {
    data.value = await timelineApi.calendar(cursor.value.year(), cursor.value.month() + 1)
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    loading.value = false
  }
}

function prevMonth() {
  cursor.value = cursor.value.subtract(1, 'month')
  load()
}

function nextMonth() {
  cursor.value = cursor.value.add(1, 'month')
  load()
}

function goToday() {
  cursor.value = dayjs().startOf('month')
  load()
}

function openDay(cell: Cell) {
  selectedDate.value = cell.date
  dayDrawerShow.value = true
}

function statusColor(status: string): string {
  return (STATUS_META as any)[status]?.color || '#9AA0A8'
}

function statusText(status: string): string {
  return (STATUS_META as any)[status]?.label || status
}

function categoryTint(ev: { category_id: string; category_name: string }): string {
  return categoryTheme(ev.category_id, ev.category_name).bg
}

function openEventFromDay(id: string) {
  detailEventId.value = id
  detailShow.value = true
}

function onDetailChanged() {
  load()
}

function onEditEvent(ev: EventItem) {
  detailShow.value = false
  formEventId.value = ev.id
  formShow.value = true
}

onMounted(async () => {
  await Promise.all([
    load(),
    categoryApi.list().then((items) => (categories.value = items)).catch(() => {}),
  ])
})
</script>

<template>
  <div class="space-y-7">
    <!-- header -->
    <div class="flex items-end justify-between gap-4 flex-wrap">
      <div>
        <div class="lt-eyebrow mb-2.5">Calendar</div>
        <h1 class="lt-page-title">日历</h1>
        <p class="lt-page-sub">每月到期事件、节假日休 / 班标记与固定重复事件的预计日期。</p>
      </div>

      <div class="flex items-center gap-1.5">
        <n-button circle secondary size="small" aria-label="上个月" @click="prevMonth">
          <template #icon>
            <AppIcon name="chevron-left" :size="16" />
          </template>
        </n-button>
        <div class="min-w-[118px] text-center text-[15px] font-semibold tracking-[-0.01em] text-ink">
          <span class="lt-num">{{ cursor.year() }}</span> 年
          <span class="lt-num">{{ cursor.month() + 1 }}</span> 月
        </div>
        <n-button circle secondary size="small" aria-label="下个月" @click="nextMonth">
          <template #icon>
            <AppIcon name="chevron-right" :size="16" />
          </template>
        </n-button>
        <n-button size="small" secondary class="ml-1.5" @click="goToday">今天</n-button>
      </div>
    </div>

    <!-- calendar -->
    <div class="lt-card overflow-hidden">
      <div class="overflow-x-auto">
        <div class="min-w-[720px]">
          <!-- weekdays -->
          <div class="grid grid-cols-7 border-b border-line">
            <div
              v-for="(w, i) in weekdayHeaders"
              :key="w"
              class="text-center py-2.5 text-[11px] tracking-[0.08em]"
              :class="i >= 5 ? 'text-danger' : 'text-faint'"
            >
              周{{ w }}
            </div>
          </div>

          <n-spin :show="loading">
            <div class="grid grid-cols-7 gap-px bg-line">
              <div
                v-for="cell in cells"
                :key="cell.date"
                class="min-h-[108px] sm:min-h-[120px] p-2 sm:p-2.5 flex flex-col cursor-pointer transition-colors"
                :class="[
                  cell.inMonth ? 'bg-surface hover:bg-[#fff7ea]' : 'bg-surface-soft/70 hover:bg-[#f5ecdd]',
                ]"
                @click="openDay(cell)"
              >
                <div class="flex items-start justify-between gap-1">
                  <span v-if="cell.isToday" class="inline-flex items-center justify-center w-[22px] h-[22px] rounded-full bg-accent text-white">
                    <span class="lt-num text-[11.5px] font-medium leading-none">{{ cell.dayNum }}</span>
                  </span>
                  <span
                    v-else
                    class="lt-num inline-flex items-center justify-center w-[22px] h-[22px] text-[12.5px] leading-none"
                    :class="
                      !cell.inMonth
                        ? 'text-faint/50'
                        : cell.isWeekend
                          ? 'text-danger'
                          : 'text-ink-2'
                    "
                  >
                    {{ cell.dayNum }}
                  </span>

                  <div class="flex items-center gap-0.5">
                    <span
                      v-for="h in cell.holidays"
                      :key="h.name + (h.is_off_day ? 'off' : 'work')"
                      class="lt-chip"
                      :class="h.is_off_day ? 'lt-chip--off' : 'lt-chip--work'"
                    >
                      {{ h.is_off_day ? '休' : '班' }}
                    </span>
                  </div>
                </div>

                <div class="mt-1 flex-1 min-h-0 overflow-hidden">
                  <div
                    v-if="cell.holidays.length"
                    class="text-[10.5px] truncate leading-tight"
                    :class="cell.holidays[0].is_off_day ? 'text-success' : 'text-faint'"
                  >
                    {{ cell.holidays[0].name }}
                  </div>

                  <div class="mt-1 space-y-1">
                    <div
                      v-for="ev in cell.events.slice(0, 3)"
                      :key="ev.id + ev.status"
                      class="flex items-center gap-1.5 min-w-0 px-1 py-[3px] rounded-[5px] text-[11.5px] leading-tight"
                      :class="ev.status === 'projected' ? 'opacity-45' : ''"
                      :style="{ backgroundColor: categoryTint(ev) }"
                    >
                      <span class="w-[5px] h-[5px] rounded-full shrink-0" :style="{ backgroundColor: statusColor(ev.status) }" />
                      <span class="truncate text-ink-2">{{ ev.title }}</span>
                    </div>
                    <div v-if="cell.events.length > 3" class="text-[10.5px] text-faint pl-[15px] leading-tight">
                      +{{ cell.events.length - 3 }} 项
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </n-spin>
        </div>
      </div>

      <!-- legend -->
      <div class="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3 border-t border-line text-[11.5px] text-muted">
        <span class="inline-flex items-center gap-1.5"><span class="w-[6px] h-[6px] rounded-full bg-[#C4473C]" /> 已逾期</span>
        <span class="inline-flex items-center gap-1.5"><span class="w-[6px] h-[6px] rounded-full bg-[#2B2118]" /> 今天到期</span>
        <span class="inline-flex items-center gap-1.5"><span class="w-[6px] h-[6px] rounded-full bg-[#A76A1C]" /> 即将到期</span>
        <span class="inline-flex items-center gap-1.5"><span class="w-[6px] h-[6px] rounded-full bg-[#A39888]" /> 未到期</span>
        <span class="inline-flex items-center gap-1.5"><span class="w-[6px] h-[6px] rounded-full bg-[#D4C8B8]" /> 预计（重复投影）</span>
        <span class="inline-flex items-center gap-1.5"><span class="lt-chip lt-chip--off">休</span> 放假</span>
        <span class="inline-flex items-center gap-1.5"><span class="lt-chip lt-chip--work">班</span> 调休上班</span>
        <span class="text-faint hidden lg:inline">事件底色对应分类</span>
        <span class="ml-auto text-faint hidden sm:inline">本月 {{ monthCount }} 天有到期事件</span>
      </div>
    </div>

    <!-- day drawer -->
    <n-drawer v-model:show="dayDrawerShow" :width="420" placement="right">
      <n-drawer-content :title="selectedDate ? `${selectedDate} · ${WEEKDAYS[dayjs(selectedDate).day()]}` : '当日安排'" closable>
        <div v-if="selectedDay" class="space-y-6">
          <div v-if="selectedDay.holidays.length">
            <div class="lt-eyebrow !text-[10px] mb-2.5">节假日</div>
            <div class="space-y-2">
              <div v-for="(h, i) in selectedDay.holidays" :key="i" class="flex items-center gap-2 text-[13.5px]">
                <span class="lt-chip" :class="h.is_off_day ? 'lt-chip--off' : 'lt-chip--work'">
                  {{ h.is_off_day ? '休' : '班' }}
                </span>
                <span class="text-ink-2">{{ h.name }}</span>
              </div>
            </div>
          </div>

          <div>
            <div class="lt-eyebrow !text-[10px] mb-2.5">事件（{{ selectedDay.events.length }}）</div>
            <div v-if="selectedDay.events.length" class="space-y-2">
              <div
                v-for="ev in selectedDay.events"
                :key="ev.id + ev.status"
                class="rounded-[10px] border border-line p-3 hover:border-line-strong hover:bg-[#fff7ea] cursor-pointer transition-colors"
                @click="openEventFromDay(ev.id)"
              >
                <div class="flex items-center gap-2 flex-wrap">
                  <span class="text-[14px] font-medium text-ink break-words">{{ ev.title }}</span>
                  <span :class="statusClass(ev.status)">{{ statusText(ev.status) }}</span>
                </div>
                <div class="flex items-center gap-2 flex-wrap mt-2 text-[12px] text-muted">
                  <CategoryBadge :category-id="ev.category_id" :name="ev.category_name" size="sm" />
                  <span v-if="ev.lunar_label">{{ ev.lunar_label }}</span>
                  <span v-if="!ev.is_real">重复事件预计日期</span>
                </div>
              </div>
            </div>
            <div v-else class="text-[13px] text-faint border border-dashed border-line rounded-[10px] py-7 text-center">
              当天没有事件
            </div>
          </div>
        </div>
      </n-drawer-content>
    </n-drawer>

    <EventDetailDrawer
      v-model:show="detailShow"
      :event-id="detailEventId"
      @changed="onDetailChanged"
      @edit="onEditEvent"
    />
    <EventFormDrawer
      v-model:show="formShow"
      :event-id="formEventId"
      :categories="categories"
      @saved="load"
    />
  </div>
</template>
