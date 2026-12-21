<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { NButton, NInput, NInputNumber, NSwitch, NTag, useMessage } from 'naive-ui'
import { notifyApi, settingsApi } from '../../api'
import { errorMessage } from '../../api/http'
import type { NotificationLogItem, NotifySettings } from '../../types'
import { fmtDateTime } from '../../utils/format'

const message = useMessage()

const loading = ref(false)
const saving = ref(false)
const testing = ref(false)
const digestRunning = ref(false)
const settings = ref<NotifySettings | null>(null)
const form = reactive({
  webhook_url: '',
  secret: '',
  enabled: false,
  holiday_remind_days: 7,
  default_lead_days: 7,
})
const logs = ref<NotificationLogItem[]>([])
const scheduler = ref<{ running: boolean; jobs: any[] }>({ running: false, jobs: [] })
const logsLoading = ref(false)

function applySettings(s: NotifySettings) {
  settings.value = s
  form.enabled = s.enabled
  form.holiday_remind_days = s.holiday_remind_days
  form.default_lead_days = s.default_lead_days
}

async function loadSettings() {
  loading.value = true
  try {
    applySettings(await settingsApi.getNotify())
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    const payload: Record<string, any> = {
      enabled: form.enabled,
      holiday_remind_days: form.holiday_remind_days ?? 7,
      default_lead_days: form.default_lead_days ?? 7,
    }
    if (form.webhook_url.trim()) payload.webhook_url = form.webhook_url.trim()
    if (form.secret.trim()) payload.secret = form.secret.trim()
    const updated = await settingsApi.putNotify(payload)
    applySettings(updated)
    form.webhook_url = ''
    form.secret = ''
    message.success('提醒设置已保存')
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    saving.value = false
  }
}

async function testNotify() {
  testing.value = true
  try {
    const res = await settingsApi.test()
    if (res.ok) message.success(res.message || '测试消息已发送')
    else message.error(res.message || '发送失败')
    await loadLogs()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    testing.value = false
  }
}

const digestStatusText: Record<string, string> = {
  success: '发送成功',
  already_sent: '今日汇总已发送过，不重复发送',
  already_skipped: '今日无内容，已跳过',
  skipped: '今日无内容，已跳过',
  disabled: '飞书通知未启用或未配置 webhook',
  failed: '发送失败',
}

async function runDigest() {
  digestRunning.value = true
  try {
    const res = await notifyApi.runDigest()
    const msg = res.message || digestStatusText[res.status] || res.status
    if (res.status === 'success') message.success(msg)
    else if (res.status === 'failed') message.error(msg)
    else message.info(msg)
    await loadLogs()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    digestRunning.value = false
  }
}

async function loadLogs() {
  logsLoading.value = true
  try {
    const res = await notifyApi.logs(30)
    logs.value = res.items
    scheduler.value = res.scheduler
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    logsLoading.value = false
  }
}

function logTypeLabel(type: string): string {
  if (type === 'daily') return '每日汇总'
  if (type === 'test') return '测试消息'
  return type
}

function logStatusType(status: string): 'success' | 'error' | 'warning' | 'default' {
  if (status === 'success') return 'success'
  if (status === 'failed') return 'error'
  if (status === 'pending') return 'warning'
  return 'default'
}

function logStatusLabel(status: string): string {
  if (status === 'success') return '成功'
  if (status === 'failed') return '失败'
  if (status === 'pending') return '发送中'
  if (status === 'skipped') return '已跳过'
  return status
}

function jobLabel(id: string): string {
  const map: Record<string, string> = {
    daily_digest_0900: '每日汇总 09:00',
    daily_digest_1130: '每日汇总补发 11:30',
    daily_digest_1800: '每日汇总补发 18:00',
    attachment_sweep: '附件回收站清理 03:00',
    attachment_sweep_boot: '附件回收站启动扫描',
    sync_holidays: '节假日同步 周一 03:30',
    sync_holidays_boot: '节假日首次同步',
  }
  return map[id] || id
}

onMounted(() => {
  loadSettings()
  loadLogs()
})
</script>

<template>
  <section class="space-y-8">
    <div>
      <div class="lt-eyebrow mb-2">Notify</div>
      <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">飞书提醒</h2>
      <p class="text-[13px] text-muted mt-1.5">每天 09:00 把需要关注的事件汇总成一条飞书群消息；若未发出，会在 11:30、18:00 各自动补发一次。</p>
    </div>

    <div class="grid grid-cols-1 xl:grid-cols-[minmax(0,1.15fr)_minmax(0,0.85fr)] gap-7">
      <div class="space-y-5">
        <div>
          <label class="lt-label">Webhook 地址</label>
          <n-input
            v-model:value="form.webhook_url"
            :placeholder="settings?.webhook_configured ? `已配置：${settings.webhook_masked}（留空表示不修改）` : 'https://open.feishu.cn/open-apis/bot/v2/hook/...'"
          />
        </div>
        <div>
          <label class="lt-label">加签密钥（可选）</label>
          <n-input
            v-model:value="form.secret"
            type="password"
            show-password-on="click"
            :placeholder="settings?.secret_configured ? `已配置：${settings.secret_masked}（留空表示不修改）` : '飞书机器人安全设置里的签名密钥'"
          />
        </div>

        <div class="lt-soft-panel flex items-center justify-between gap-4 px-4 py-3.5">
          <div>
            <div class="text-[13px] font-medium text-ink">启用飞书每日提醒</div>
            <div class="text-[12px] text-faint mt-1">关闭后定时任务不会发送，测试消息仍可手动发送</div>
          </div>
          <n-switch v-model:value="form.enabled" />
        </div>

        <div class="grid grid-cols-2 gap-4">
          <div>
            <label class="lt-label">节假日前提醒天数</label>
            <n-input-number v-model:value="form.holiday_remind_days" :min="0" :max="60" :show-button="false" style="width: 100%">
              <template #suffix>天</template>
            </n-input-number>
          </div>
          <div>
            <label class="lt-label">新事件默认提前天数</label>
            <n-input-number v-model:value="form.default_lead_days" :min="0" :max="365" :show-button="false" style="width: 100%">
              <template #suffix>天</template>
            </n-input-number>
          </div>
        </div>

        <div class="flex flex-wrap gap-2 pt-1">
          <n-button type="primary" :loading="saving" @click="save">保存设置</n-button>
          <n-button :loading="testing" secondary @click="testNotify">发送测试消息</n-button>
          <n-button :loading="digestRunning" secondary @click="runDigest">立即执行今日汇总</n-button>
        </div>
        <p class="text-[12px] text-faint leading-relaxed">
          发送时间：每天 09:00 汇总今日到期、即将到期（按各事件提前天数）、已逾期与临近节假日；09:00 未成功（错过或失败）会在 11:30、18:00 各再试一次；当天成功一次后不再重复发送，若当天无内容记为“已跳过”且不再补发。
        </p>
      </div>

      <div class="lt-soft-panel p-4 h-fit">
        <div class="flex items-center justify-between mb-3">
          <div class="lt-eyebrow !text-[10px]">定时任务</div>
          <n-button size="tiny" quaternary :loading="logsLoading" @click="loadLogs">刷新</n-button>
        </div>
        <div class="text-[12.5px] text-ink-2">
          调度器：
          <span class="font-medium" :class="scheduler.running ? 'text-success' : 'text-faint'">
            {{ scheduler.running ? '运行中' : '未运行' }}
          </span>
        </div>
        <div class="mt-2 space-y-1.5">
          <div v-for="job in scheduler.jobs" :key="job.id" class="text-[11.5px] text-muted leading-relaxed">
            <span class="text-ink-2">{{ jobLabel(job.id) }}</span>
            · 下次 {{ job.next_run ? fmtDateTime(job.next_run) : '—' }}
          </div>
        </div>
        <div class="text-[11.5px] text-faint mt-3 pt-3 border-t border-line leading-relaxed">
          服务端按 Asia/Shanghai 计算时间；需要能访问飞书开放平台（出站 443）。
        </div>
      </div>
    </div>

    <div>
      <div class="flex items-baseline justify-between mb-3">
        <div class="lt-section-title">发送日志</div>
        <div class="text-[12px] text-faint">最近 30 条</div>
      </div>
      <div class="overflow-x-auto border border-line rounded-xl">
        <table class="w-full text-[13px] min-w-[680px]">
          <thead class="bg-surface-soft text-[11.5px] text-faint">
            <tr>
              <th class="text-left px-3.5 py-2.5 font-normal">类型</th>
              <th class="text-left px-3.5 py-2.5 font-normal">业务日期</th>
              <th class="text-left px-3.5 py-2.5 font-normal">状态</th>
              <th class="text-left px-3.5 py-2.5 font-normal">尝试</th>
              <th class="text-left px-3.5 py-2.5 font-normal">发送时间</th>
              <th class="text-left px-3.5 py-2.5 font-normal">错误信息</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="log in logs" :key="log.id" class="border-t border-line">
              <td class="px-3.5 py-2.5 text-ink-2">{{ logTypeLabel(log.type) }}</td>
              <td class="px-3.5 py-2.5 lt-mono text-[12px] text-muted">{{ log.biz_date }}</td>
              <td class="px-3.5 py-2.5">
                <n-tag size="small" :bordered="false" :type="logStatusType(log.status)">{{ logStatusLabel(log.status) }}</n-tag>
              </td>
              <td class="px-3.5 py-2.5 lt-num text-[12px] text-muted">{{ log.attempts }}</td>
              <td class="px-3.5 py-2.5 text-[12px] text-muted">{{ log.sent_at ? fmtDateTime(log.sent_at) : '—' }}</td>
              <td class="px-3.5 py-2.5 text-[12px] text-danger max-w-[240px] break-all">{{ log.error || '' }}</td>
            </tr>
            <tr v-if="!logs.length">
              <td colspan="6" class="px-3.5 py-8 text-center text-faint">暂无发送记录</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </section>
</template>
