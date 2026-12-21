<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { NButton, NInput, NTag, useMessage } from 'naive-ui'
import dayjs from 'dayjs'
import { holidayApi } from '../../api'
import { errorMessage } from '../../api/http'
import type { HolidayItem, HolidaySyncLogItem } from '../../types'
import { fmtDateTime } from '../../utils/format'
import AppIcon from '../AppIcon.vue'

const message = useMessage()

const loading = ref(false)
const syncing = ref(false)
const importing = ref(false)
const lastSync = ref('')
const logs = ref<HolidaySyncLogItem[]>([])
const holidayYear = ref(dayjs().year())
const holidays = ref<HolidayItem[]>([])
const importText = ref('')

async function loadHolidays(year = holidayYear.value) {
  loading.value = true
  try {
    const status = await holidayApi.status()
    lastSync.value = status.last_sync
    logs.value = status.logs
    const list = await holidayApi.list(year)
    holidays.value = list.items
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    loading.value = false
  }
}

function describeResults(results: any[]): string {
  if (!results?.length) return '没有结果'
  return results
    .map((r) => `${r.year || '导入'}：${r.status === 'success' ? `成功 ${r.count ?? ''}` : r.status === 'skipped' ? '跳过' : `失败（${r.message || r.error || '未知原因'}）`}`)
    .join('；')
}

async function syncHolidays() {
  syncing.value = true
  try {
    const res = await holidayApi.sync()
    const failed = (res.results || []).some((r: any) => r.status === 'failed')
    if (failed) message.warning(`节假日同步完成但有失败项：${describeResults(res.results)}`, { duration: 7000 })
    else message.success(`节假日同步完成：${describeResults(res.results)}`)
    await loadHolidays()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    syncing.value = false
  }
}

async function importHolidays() {
  const raw = importText.value.trim()
  if (!raw) {
    message.warning('请先粘贴节假日 JSON')
    return
  }
  importing.value = true
  try {
    const res = await holidayApi.importJson(raw)
    message.success(`导入完成：${describeResults(res.results)}`)
    importText.value = ''
    await loadHolidays()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    importing.value = false
  }
}

function holidayStatusType(status: string): 'success' | 'error' | 'warning' | 'default' {
  if (status === 'success') return 'success'
  if (status === 'failed') return 'error'
  return 'default'
}

onMounted(() => {
  loadHolidays()
})
</script>

<template>
  <section class="space-y-8">
    <div>
      <div class="lt-eyebrow mb-2">Holidays</div>
      <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">节假日</h2>
      <p class="text-[13px] text-muted mt-1.5">每周一自动从 <span class="lt-mono text-[12px]">NateScarlet/holiday-cn</span> 同步当年与次年放假安排。</p>
    </div>

    <div class="grid grid-cols-1 xl:grid-cols-[minmax(0,1.15fr)_minmax(0,0.85fr)] gap-7">
      <div class="space-y-6">
        <div class="flex items-center justify-between gap-3 flex-wrap">
          <div class="text-[12.5px] text-muted">
            上次同步：<span class="text-ink-2">{{ lastSync || '尚未同步' }}</span>
          </div>
          <n-button type="primary" size="small" :loading="syncing" @click="syncHolidays">
            <template #icon>
              <AppIcon name="refresh" :size="14" />
            </template>
            同步今年 + 次年
          </n-button>
        </div>

        <div>
          <label class="lt-label">手动粘贴 JSON 导入（离线兜底）</label>
          <n-input
            v-model:value="importText"
            type="textarea"
            :rows="5"
            placeholder='把 holiday-cn 的 JSON 粘贴到这里，例如：&#10;{"year":2026,"days":[{"name":"元旦","date":"2026-01-01","isOffDay":true}]}'
          />
          <div class="flex justify-end mt-2.5">
            <n-button size="small" :loading="importing" @click="importHolidays">导入 JSON</n-button>
          </div>
        </div>

        <div>
          <div class="lt-section-title mb-3">同步日志</div>
          <div class="overflow-x-auto border border-line rounded-xl">
            <table class="w-full text-[13px] min-w-[460px]">
              <thead class="bg-surface-soft text-[11.5px] text-faint">
                <tr>
                  <th class="text-left px-3.5 py-2.5 font-normal">年份</th>
                  <th class="text-left px-3.5 py-2.5 font-normal">状态</th>
                  <th class="text-left px-3.5 py-2.5 font-normal">说明</th>
                  <th class="text-left px-3.5 py-2.5 font-normal">时间</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="l in logs" :key="l.id" class="border-t border-line">
                  <td class="px-3.5 py-2.5 lt-num text-[12px] text-ink-2">{{ l.year }}</td>
                  <td class="px-3.5 py-2.5">
                    <n-tag size="small" :bordered="false" :type="holidayStatusType(l.status)">{{ l.status }}</n-tag>
                  </td>
                  <td class="px-3.5 py-2.5 text-[12px] text-muted max-w-[240px] break-all">{{ l.message }}</td>
                  <td class="px-3.5 py-2.5 text-[12px] text-muted whitespace-nowrap">{{ fmtDateTime(l.fetched_at) }}</td>
                </tr>
                <tr v-if="!logs.length">
                  <td colspan="4" class="px-3.5 py-8 text-center text-faint">暂无同步记录</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <div class="lt-soft-panel p-4 h-fit">
        <div class="flex items-center justify-between gap-2 mb-3.5">
          <div>
            <div class="lt-section-title"><span class="lt-num text-[14px]">{{ holidayYear }}</span> 年</div>
            <div class="text-[11.5px] text-faint mt-0.5">共 {{ holidays.length }} 条记录</div>
          </div>
          <div class="flex items-center gap-1">
            <n-button circle quaternary size="tiny" aria-label="上一年" :loading="loading" @click="holidayYear--; loadHolidays()">
              <template #icon>
                <AppIcon name="chevron-left" :size="14" />
              </template>
            </n-button>
            <n-button circle quaternary size="tiny" aria-label="下一年" :loading="loading" @click="holidayYear++; loadHolidays()">
              <template #icon>
                <AppIcon name="chevron-right" :size="14" />
              </template>
            </n-button>
          </div>
        </div>

        <div v-if="holidays.length" class="space-y-1.5 max-h-[440px] overflow-y-auto pr-1">
          <div
            v-for="h in holidays"
            :key="h.date"
            class="flex items-center gap-2.5 text-[12.5px] bg-surface border border-line rounded-[8px] px-2.5 py-2"
          >
            <span class="lt-mono text-[11.5px] text-muted w-[84px] shrink-0">{{ h.date }}</span>
            <span class="lt-chip" :class="h.is_off_day ? 'lt-chip--off' : 'lt-chip--work'">
              {{ h.is_off_day ? '休' : '班' }}
            </span>
            <span class="text-ink-2 truncate">{{ h.name }}</span>
          </div>
        </div>
        <div v-else class="text-[13px] text-faint text-center py-10 leading-relaxed">
          {{ holidayYear }} 年暂无节假日数据<br />点击左侧“同步”获取
        </div>
      </div>
    </div>
  </section>
</template>
