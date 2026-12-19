<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  NButton,
  NImage,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
  NSwitch,
  NTag,
  useDialog,
  useMessage,
} from 'naive-ui'
import { authApi, categoryApi, eventApi, holidayApi, notifyApi, settingsApi, trashApi } from '../api'
import { errorMessage } from '../api/http'
import { useAuthStore } from '../stores/auth'
import type {
  Category,
  EventItem,
  HolidayItem,
  HolidaySyncLogItem,
  NotificationLogItem,
  NotifySettings,
  TrashAttachment,
} from '../types'
import { fmtDateTime, fmtSize } from '../utils/format'
import AppIcon from '../components/AppIcon.vue'
import dayjs from 'dayjs'

const router = useRouter()
const auth = useAuthStore()
const message = useMessage()
const dialog = useDialog()

const activeTab = ref('notify')

const sections = [
  { key: 'notify', label: '飞书提醒', icon: 'bell' },
  { key: 'holidays', label: '节假日', icon: 'calendar' },
  { key: 'trash', label: '附件回收站', icon: 'trash' },
  { key: 'categories', label: '分类管理', icon: 'layers' },
  { key: 'account', label: '账号安全', icon: 'lock' },
]

/* ---------------- 飞书提醒 ---------------- */
const notifyLoading = ref(false)
const notifySaving = ref(false)
const notifyTesting = ref(false)
const digestRunning = ref(false)
const notifySettings = ref<NotifySettings | null>(null)
const notifyForm = reactive({
  webhook_url: '',
  secret: '',
  enabled: false,
  holiday_remind_days: 7,
  default_lead_days: 7,
})
const logs = ref<NotificationLogItem[]>([])
const scheduler = ref<{ running: boolean; jobs: any[] }>({ running: false, jobs: [] })
const logsLoading = ref(false)

function applyNotifySettings(s: NotifySettings) {
  notifySettings.value = s
  notifyForm.enabled = s.enabled
  notifyForm.holiday_remind_days = s.holiday_remind_days
  notifyForm.default_lead_days = s.default_lead_days
}

async function loadNotify() {
  notifyLoading.value = true
  try {
    applyNotifySettings(await settingsApi.getNotify())
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    notifyLoading.value = false
  }
}

async function saveNotify() {
  notifySaving.value = true
  try {
    const payload: Record<string, any> = {
      enabled: notifyForm.enabled,
      holiday_remind_days: notifyForm.holiday_remind_days ?? 7,
      default_lead_days: notifyForm.default_lead_days ?? 7,
    }
    if (notifyForm.webhook_url.trim()) payload.webhook_url = notifyForm.webhook_url.trim()
    if (notifyForm.secret.trim()) payload.secret = notifyForm.secret.trim()
    const updated = await settingsApi.putNotify(payload)
    applyNotifySettings(updated)
    notifyForm.webhook_url = ''
    notifyForm.secret = ''
    message.success('提醒设置已保存')
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    notifySaving.value = false
  }
}

async function testNotify() {
  notifyTesting.value = true
  try {
    const res = await settingsApi.test()
    if (res.ok) message.success(res.message || '测试消息已发送')
    else message.error(res.message || '发送失败')
    await loadLogs()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    notifyTesting.value = false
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

/* ---------------- 节假日 ---------------- */
const holidayLoading = ref(false)
const holidaySyncing = ref(false)
const holidayImporting = ref(false)
const holidayLastSync = ref('')
const holidayLogs = ref<HolidaySyncLogItem[]>([])
const holidayYear = ref(dayjs().year())
const holidays = ref<HolidayItem[]>([])
const holidayImportText = ref('')

async function loadHolidays(year = holidayYear.value) {
  holidayLoading.value = true
  try {
    const status = await holidayApi.status()
    holidayLastSync.value = status.last_sync
    holidayLogs.value = status.logs
    const list = await holidayApi.list(year)
    holidays.value = list.items
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    holidayLoading.value = false
  }
}

function describeResults(results: any[]): string {
  if (!results?.length) return '没有结果'
  return results
    .map((r) => `${r.year || '导入'}：${r.status === 'success' ? `成功 ${r.count ?? ''}` : r.status === 'skipped' ? '跳过' : `失败（${r.message || r.error || '未知原因'}）`}`)
    .join('；')
}

async function syncHolidays() {
  holidaySyncing.value = true
  try {
    const res = await holidayApi.sync()
    const failed = (res.results || []).some((r: any) => r.status === 'failed')
    if (failed) message.warning(`节假日同步完成但有失败项：${describeResults(res.results)}`, { duration: 7000 })
    else message.success(`节假日同步完成：${describeResults(res.results)}`)
    await loadHolidays()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    holidaySyncing.value = false
  }
}

async function importHolidays() {
  const raw = holidayImportText.value.trim()
  if (!raw) {
    message.warning('请先粘贴节假日 JSON')
    return
  }
  holidayImporting.value = true
  try {
    const res = await holidayApi.importJson(raw)
    message.success(`导入完成：${describeResults(res.results)}`)
    holidayImportText.value = ''
    await loadHolidays()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    holidayImporting.value = false
  }
}

function holidayStatusType(status: string): 'success' | 'error' | 'warning' | 'default' {
  if (status === 'success') return 'success'
  if (status === 'failed') return 'error'
  return 'default'
}

/* ---------------- 分类管理 ---------------- */
const categories = ref<Category[]>([])
const newCategoryName = ref('')
const addingCategory = ref(false)
const editingCategoryId = ref<string | null>(null)
const editingCategoryName = ref('')

async function loadCategories() {
  try {
    categories.value = await categoryApi.list()
  } catch (err) {
    message.error(errorMessage(err))
  }
}

async function addCategory() {
  const name = newCategoryName.value.trim()
  if (!name) {
    message.warning('请输入分类名称')
    return
  }
  addingCategory.value = true
  try {
    await categoryApi.create(name)
    newCategoryName.value = ''
    message.success('分类已添加')
    await loadCategories()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    addingCategory.value = false
  }
}

function startEditCategory(c: Category) {
  editingCategoryId.value = c.id
  editingCategoryName.value = c.name
}

function cancelEditCategory() {
  editingCategoryId.value = null
  editingCategoryName.value = ''
}

async function saveEditCategory(c: Category) {
  const name = editingCategoryName.value.trim()
  if (!name) {
    message.warning('分类名称不能为空')
    return
  }
  try {
    await categoryApi.update(c.id, { name })
    message.success('分类已更新')
    cancelEditCategory()
    await loadCategories()
  } catch (err) {
    message.error(errorMessage(err))
  }
}

function deleteCategory(c: Category) {
  dialog.warning({
    title: '删除分类',
    content: `确定删除分类「${c.name}」吗？若仍有事件使用该分类将无法删除。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await categoryApi.remove(c.id)
        message.success('分类已删除')
        await loadCategories()
      } catch (err) {
        message.error(errorMessage(err))
      }
    },
  })
}

/* ---------------- 账号安全 ---------------- */
const pwdForm = reactive({ old_password: '', new_password: '', confirm_password: '' })
const changingPwd = ref(false)

async function changePassword() {
  if (!pwdForm.old_password || !pwdForm.new_password) {
    message.warning('请填写原密码和新密码')
    return
  }
  if (pwdForm.new_password.length < 6) {
    message.warning('新密码至少 6 位')
    return
  }
  if (pwdForm.new_password !== pwdForm.confirm_password) {
    message.warning('两次输入的新密码不一致')
    return
  }
  changingPwd.value = true
  try {
    await authApi.changePassword(pwdForm.old_password, pwdForm.new_password)
    pwdForm.old_password = ''
    pwdForm.new_password = ''
    pwdForm.confirm_password = ''
    message.success('密码已修改，其他设备上的会话已失效')
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    changingPwd.value = false
  }
}

function logoutAll() {
  dialog.warning({
    title: '退出所有设备',
    content: '将注销包括当前浏览器在内的全部登录会话，需要重新登录。确定继续吗？',
    positiveText: '退出全部',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await authApi.logoutAll()
      } catch {
        // 即使请求失败也清理本地状态
      }
      auth.clear()
      message.success('已退出全部设备')
      router.replace({ name: 'login' })
    },
  })
}

/* ---------------- 附件回收站 ---------------- */
const trashLoading = ref(false)
const trashItems = ref<TrashAttachment[]>([])
const trashTotal = ref(0)
const trashMax = ref(100)
const trashRetention = ref(30)
const trashEvents = ref<EventItem[]>([])
const restoreShow = ref(false)
const restoreItem = ref<TrashAttachment | null>(null)
const restoreTarget = ref<string | null>(null)
const restoring = ref(false)

const eventOptions = computed(() =>
  trashEvents.value.map((e) => ({ label: `${e.title}（到期 ${e.next_due_date}）`, value: e.id })),
)

async function loadTrash() {
  trashLoading.value = true
  try {
    const [trash, eventsRes] = await Promise.all([trashApi.list(), eventApi.list({ include_archived: true })])
    trashItems.value = trash.items
    trashTotal.value = trash.total
    trashMax.value = trash.max_items
    trashRetention.value = trash.retention_days
    trashEvents.value = eventsRes.items
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    trashLoading.value = false
  }
}

function downloadTrash(item: TrashAttachment) {
  const a = document.createElement('a')
  a.href = item.download_url
  a.download = ''
  document.body.appendChild(a)
  a.click()
  a.remove()
}

function openRestore(item: TrashAttachment) {
  restoreItem.value = item
  const originalAvailable = !item.event_deleted && trashEvents.value.some((e) => e.id === item.event_id)
  restoreTarget.value = originalAvailable ? item.event_id : null
  restoreShow.value = true
}

async function confirmRestore() {
  if (!restoreItem.value) return
  if (!restoreTarget.value) {
    message.warning('请选择要恢复到的事件')
    return
  }
  restoring.value = true
  try {
    const res = await trashApi.restore(restoreItem.value.id, restoreTarget.value)
    message.success(`附件已恢复到「${res.event_title}」`)
    restoreShow.value = false
    await loadTrash()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    restoring.value = false
  }
}

function purgeTrash(item: TrashAttachment) {
  dialog.warning({
    title: '彻底删除附件',
    content: '确定彻底删除这张附件吗？原图与缩略图会立即从磁盘删除，无法恢复。',
    positiveText: '彻底删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await trashApi.remove(item.id)
        message.success('附件已彻底删除')
        await loadTrash()
      } catch (err) {
        message.error(errorMessage(err))
      }
    },
  })
}

function clearTrash() {
  if (!trashItems.value.length) return
  dialog.warning({
    title: '清空回收站',
    content: `将彻底删除回收站内全部 ${trashItems.value.length} 张附件的原图与缩略图，无法恢复。`,
    positiveText: '清空回收站',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const res = await trashApi.clear()
        message.success(`已清空回收站（${res.purged} 张）`)
        await loadTrash()
      } catch (err) {
        message.error(errorMessage(err))
      }
    },
  })
}

watch(activeTab, (tab) => {
  if (tab === 'trash') loadTrash()
})

onMounted(async () => {
  await Promise.all([loadNotify(), loadLogs(), loadHolidays(), loadCategories(), loadTrash()])
})
</script>

<template>
  <div class="space-y-7">
    <!-- header -->
    <div>
      <div class="lt-eyebrow mb-2.5">Settings</div>
      <h1 class="lt-page-title">设置</h1>
      <p class="lt-page-sub">飞书提醒、节假日同步、分类与账号安全。</p>
    </div>

    <div class="grid grid-cols-1 lg:grid-cols-[168px_minmax(0,1fr)] gap-6 lg:gap-8 items-start">
      <!-- sub nav -->
      <nav class="lg:sticky lg:top-8 flex lg:flex-col gap-1 overflow-x-auto pb-1 lg:pb-0">
        <button
          v-for="s in sections"
          :key="s.key"
          type="button"
          class="lt-nav-item relative flex items-center gap-2.5 h-9 px-3 lg:pl-3.5 rounded-[8px] text-[13px] whitespace-nowrap shrink-0"
          :class="
            activeTab === s.key
              ? 'text-ink font-medium bg-white border border-line lg:bg-transparent lg:border-transparent'
              : 'text-muted hover:text-ink hover:bg-black/[0.03]'
          "
          @click="activeTab = s.key"
        >
          <span
            v-if="activeTab === s.key"
            class="hidden lg:block absolute left-0 top-1/2 -translate-y-1/2 w-[2px] h-4 rounded-full bg-ink"
          />
          <AppIcon :name="s.icon" :size="16" />
          <span>{{ s.label }}</span>
        </button>
      </nav>

      <!-- panels -->
      <div class="lt-card p-5 sm:p-7 min-w-0">
        <!-- ============ 飞书提醒 ============ -->
        <section v-if="activeTab === 'notify'" class="space-y-8">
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
                  v-model:value="notifyForm.webhook_url"
                  :placeholder="notifySettings?.webhook_configured ? `已配置：${notifySettings.webhook_masked}（留空表示不修改）` : 'https://open.feishu.cn/open-apis/bot/v2/hook/...'"
                />
              </div>
              <div>
                <label class="lt-label">加签密钥（可选）</label>
                <n-input
                  v-model:value="notifyForm.secret"
                  type="password"
                  show-password-on="click"
                  :placeholder="notifySettings?.secret_configured ? `已配置：${notifySettings.secret_masked}（留空表示不修改）` : '飞书机器人安全设置里的签名密钥'"
                />
              </div>

              <div class="lt-soft-panel flex items-center justify-between gap-4 px-4 py-3.5">
                <div>
                  <div class="text-[13px] font-medium text-ink">启用飞书每日提醒</div>
                  <div class="text-[12px] text-faint mt-1">关闭后定时任务不会发送，测试消息仍可手动发送</div>
                </div>
                <n-switch v-model:value="notifyForm.enabled" />
              </div>

              <div class="grid grid-cols-2 gap-4">
                <div>
                  <label class="lt-label">节假日前提醒天数</label>
                  <n-input-number v-model:value="notifyForm.holiday_remind_days" :min="0" :max="60" :show-button="false" style="width: 100%">
                    <template #suffix>天</template>
                  </n-input-number>
                </div>
                <div>
                  <label class="lt-label">新事件默认提前天数</label>
                  <n-input-number v-model:value="notifyForm.default_lead_days" :min="0" :max="365" :show-button="false" style="width: 100%">
                    <template #suffix>天</template>
                  </n-input-number>
                </div>
              </div>

              <div class="flex flex-wrap gap-2 pt-1">
                <n-button type="primary" :loading="notifySaving" @click="saveNotify">保存设置</n-button>
                <n-button :loading="notifyTesting" secondary @click="testNotify">发送测试消息</n-button>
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
                <thead class="bg-[#FAFAF9] text-[11.5px] text-faint">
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

        <!-- ============ 节假日 ============ -->
        <section v-else-if="activeTab === 'holidays'" class="space-y-8">
          <div>
            <div class="lt-eyebrow mb-2">Holidays</div>
            <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">节假日</h2>
            <p class="text-[13px] text-muted mt-1.5">每周一自动从 <span class="lt-mono text-[12px]">NateScarlet/holiday-cn</span> 同步当年与次年放假安排。</p>
          </div>

          <div class="grid grid-cols-1 xl:grid-cols-[minmax(0,1.15fr)_minmax(0,0.85fr)] gap-7">
            <div class="space-y-6">
              <div class="flex items-center justify-between gap-3 flex-wrap">
                <div class="text-[12.5px] text-muted">
                  上次同步：<span class="text-ink-2">{{ holidayLastSync || '尚未同步' }}</span>
                </div>
                <n-button type="primary" size="small" :loading="holidaySyncing" @click="syncHolidays">
                  <template #icon>
                    <AppIcon name="refresh" :size="14" />
                  </template>
                  同步今年 + 次年
                </n-button>
              </div>

              <div>
                <label class="lt-label">手动粘贴 JSON 导入（离线兜底）</label>
                <n-input
                  v-model:value="holidayImportText"
                  type="textarea"
                  :rows="5"
                  placeholder='把 holiday-cn 的 JSON 粘贴到这里，例如：&#10;{"year":2026,"days":[{"name":"元旦","date":"2026-01-01","isOffDay":true}]}'
                />
                <div class="flex justify-end mt-2.5">
                  <n-button size="small" :loading="holidayImporting" @click="importHolidays">导入 JSON</n-button>
                </div>
              </div>

              <div>
                <div class="lt-section-title mb-3">同步日志</div>
                <div class="overflow-x-auto border border-line rounded-xl">
                  <table class="w-full text-[13px] min-w-[460px]">
                    <thead class="bg-[#FAFAF9] text-[11.5px] text-faint">
                      <tr>
                        <th class="text-left px-3.5 py-2.5 font-normal">年份</th>
                        <th class="text-left px-3.5 py-2.5 font-normal">状态</th>
                        <th class="text-left px-3.5 py-2.5 font-normal">说明</th>
                        <th class="text-left px-3.5 py-2.5 font-normal">时间</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="l in holidayLogs" :key="l.id" class="border-t border-line">
                        <td class="px-3.5 py-2.5 lt-num text-[12px] text-ink-2">{{ l.year }}</td>
                        <td class="px-3.5 py-2.5">
                          <n-tag size="small" :bordered="false" :type="holidayStatusType(l.status)">{{ l.status }}</n-tag>
                        </td>
                        <td class="px-3.5 py-2.5 text-[12px] text-muted max-w-[240px] break-all">{{ l.message }}</td>
                        <td class="px-3.5 py-2.5 text-[12px] text-muted whitespace-nowrap">{{ fmtDateTime(l.fetched_at) }}</td>
                      </tr>
                      <tr v-if="!holidayLogs.length">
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
                  <n-button circle quaternary size="tiny" aria-label="上一年" @click="holidayYear--; loadHolidays()">
                    <template #icon>
                      <AppIcon name="chevron-left" :size="14" />
                    </template>
                  </n-button>
                  <n-button circle quaternary size="tiny" aria-label="下一年" @click="holidayYear++; loadHolidays()">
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
                  class="flex items-center gap-2.5 text-[12.5px] bg-white border border-line rounded-[8px] px-2.5 py-2"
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

        <!-- ============ 附件回收站 ============ -->
        <section v-else-if="activeTab === 'trash'" class="space-y-7">
          <div class="flex items-start justify-between gap-4 flex-wrap">
            <div>
              <div class="lt-eyebrow mb-2">Attachment Trash</div>
              <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">附件回收站</h2>
              <p class="text-[13px] text-muted mt-1.5 leading-relaxed max-w-[560px]">
                删除的附件会立即进入回收站，保留 <span class="lt-num text-ink">{{ trashRetention }}</span> 天、最多
                <span class="lt-num text-ink">{{ trashMax }}</span> 张（超出时自动清掉最早进入的）。事件被删除时，其名下附件也会转入这里；可下载原图、恢复到事件或彻底删除。
              </p>
            </div>
            <div class="flex items-center gap-2">
              <n-button size="small" secondary :loading="trashLoading" @click="loadTrash">
                <template #icon>
                  <AppIcon name="refresh" :size="14" />
                </template>
                刷新
              </n-button>
              <n-button size="small" secondary type="error" :disabled="!trashItems.length" @click="clearTrash">清空回收站</n-button>
            </div>
          </div>

          <div class="flex items-center gap-3 text-[12.5px] text-muted">
            <span>当前 <span class="lt-num text-ink">{{ trashTotal }}</span> / {{ trashMax }} 张</span>
            <span class="text-faint">·</span>
            <span>进入回收站起保留 {{ trashRetention }} 天</span>
          </div>

          <n-spin :show="trashLoading">
            <div v-if="trashItems.length" class="space-y-3">
              <div
                v-for="item in trashItems"
                :key="item.id"
                class="flex gap-4 items-center border border-line rounded-xl p-3.5 bg-white"
              >
                <n-image
                  :src="item.thumb_url"
                  :preview-src="item.original_url"
                  object-fit="cover"
                  class="rounded-[10px] overflow-hidden border border-line shrink-0"
                  :img-props="{ style: { width: '84px', height: '84px', objectFit: 'cover', display: 'block' } }"
                />
                <div class="flex-1 min-w-0">
                  <div class="flex items-center gap-2 flex-wrap">
                    <span class="text-[14px] font-medium text-ink truncate">{{ item.event_title || '未知事件' }}</span>
                    <span
                      class="text-[11px] px-1.5 py-0.5 rounded border leading-none"
                      :class="item.event_deleted ? 'text-faint border-line' : 'text-muted border-line'"
                    >
                      {{ item.event_deleted ? '原事件已删除' : '原事件仍在' }}
                    </span>
                  </div>
                  <div class="mt-1.5 text-[12px] text-muted flex flex-wrap gap-x-3 gap-y-1">
                    <span>移入时间 <span class="lt-mono text-[11.5px]">{{ item.trashed_at ? fmtDateTime(item.trashed_at) : '—' }}</span></span>
                    <span class="text-faint">·</span>
                    <span>{{ item.width }}×{{ item.height }} · {{ fmtSize(item.size_bytes) }}</span>
                    <span class="text-faint">·</span>
                    <span :class="item.days_left <= 3 ? 'text-danger' : 'text-muted'">
                      剩余 {{ item.days_left }} 天（{{ item.expires_at ? fmtDateTime(item.expires_at) : '—' }} 到期）
                    </span>
                  </div>
                </div>
                <div class="flex flex-col sm:flex-row gap-1.5 shrink-0">
                  <n-button size="tiny" secondary @click="downloadTrash(item)">下载原图</n-button>
                  <n-button size="tiny" secondary type="primary" @click="openRestore(item)">恢复到事件</n-button>
                  <n-button size="tiny" secondary type="error" @click="purgeTrash(item)">彻底删除</n-button>
                </div>
              </div>
            </div>
            <div v-else-if="!trashLoading" class="border border-dashed border-line rounded-xl py-14 text-center">
              <div class="text-[14px] font-medium text-ink">回收站是空的</div>
              <p class="mt-1.5 text-[12.5px] text-faint">删除的票据/发票附件会先暂存在这里，30 天内可下载或恢复。</p>
            </div>
          </n-spin>
        </section>

        <!-- ============ 分类管理 ============ -->
        <section v-else-if="activeTab === 'categories'" class="space-y-7">
          <div>
            <div class="lt-eyebrow mb-2">Categories</div>
            <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">分类管理</h2>
            <p class="text-[13px] text-muted mt-1.5">预置分类不可删除；已被事件使用的分类也无法删除。</p>
          </div>

          <div class="max-w-xl space-y-4">
            <div class="flex gap-2">
              <n-input v-model:value="newCategoryName" placeholder="新分类名称，例如：保险" maxlength="50" @keyup.enter="addCategory" />
              <n-button type="primary" :loading="addingCategory" @click="addCategory">添加分类</n-button>
            </div>

            <div class="border border-line rounded-xl divide-y divide-line">
              <div v-for="c in categories" :key="c.id" class="flex items-center justify-between gap-2 px-4 py-2.5">
                <template v-if="editingCategoryId === c.id">
                  <n-input v-model:value="editingCategoryName" size="small" maxlength="50" class="max-w-xs" @keyup.enter="saveEditCategory(c)" />
                  <div class="flex gap-1.5">
                    <n-button size="small" type="primary" @click="saveEditCategory(c)">保存</n-button>
                    <n-button size="small" @click="cancelEditCategory">取消</n-button>
                  </div>
                </template>
                <template v-else>
                  <div class="flex items-center gap-2 min-w-0">
                    <span class="text-[13.5px] text-ink truncate">{{ c.name }}</span>
                    <span v-if="c.is_preset" class="text-[10.5px] text-faint border border-line rounded px-1.5 py-0.5 leading-none">预设</span>
                  </div>
                  <div class="flex gap-1 shrink-0">
                    <n-button size="tiny" quaternary @click="startEditCategory(c)">重命名</n-button>
                    <n-button size="tiny" quaternary type="error" :disabled="c.is_preset" @click="deleteCategory(c)">删除</n-button>
                  </div>
                </template>
              </div>
              <div v-if="!categories.length" class="px-4 py-8 text-center text-[13px] text-faint">暂无分类</div>
            </div>
            <p class="text-[12px] text-faint leading-relaxed">预设分类（生日、证件、车辆保养、纪念日、其他）不可删除。</p>
          </div>
        </section>

        <!-- ============ 账号安全 ============ -->
        <section v-else-if="activeTab === 'account'" class="space-y-7">
          <div>
            <div class="lt-eyebrow mb-2">Account</div>
            <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">账号安全</h2>
            <p class="text-[13px] text-muted mt-1.5">修改登录密码，或注销所有设备上的会话。</p>
          </div>

          <div class="max-w-md space-y-7">
            <div class="lt-soft-panel flex items-center gap-2.5 px-4 py-3 text-[13px]">
              <AppIcon name="user" :size="16" class="text-faint" />
              <span class="text-muted">当前账号</span>
              <span class="text-ink font-medium ml-auto">{{ auth.user?.username }}</span>
            </div>

            <div class="space-y-3">
              <div class="lt-section-title">修改密码</div>
              <n-input v-model:value="pwdForm.old_password" type="password" show-password-on="click" placeholder="原密码" autocomplete="current-password" />
              <n-input v-model:value="pwdForm.new_password" type="password" show-password-on="click" placeholder="新密码（6~72 位）" autocomplete="new-password" />
              <n-input v-model:value="pwdForm.confirm_password" type="password" show-password-on="click" placeholder="确认新密码" autocomplete="new-password" @keyup.enter="changePassword" />
              <div class="pt-1">
                <n-button type="primary" :loading="changingPwd" @click="changePassword">修改密码</n-button>
              </div>
              <p class="text-[12px] text-faint leading-relaxed">修改密码后，除当前浏览器外，其他已登录设备的会话会全部失效。</p>
            </div>

            <div class="border-t border-line pt-6">
              <div class="lt-section-title mb-1.5">退出所有设备</div>
              <p class="text-[12px] text-faint mb-3.5 leading-relaxed">注销所有已登录的浏览器会话，包括当前这一台。</p>
              <n-button secondary type="error" @click="logoutAll">注销全部登录会话</n-button>
            </div>
          </div>
        </section>
      </div>
    </div>
  </div>

  <n-modal v-model:show="restoreShow" preset="card" title="恢复附件到事件" style="width: 440px; max-width: 92vw" :bordered="false">
    <div v-if="restoreItem" class="space-y-4">
      <div class="flex gap-3 items-center">
        <img
          :src="restoreItem.thumb_url"
          alt=""
          class="w-14 h-14 rounded-[8px] object-cover border border-line shrink-0"
        />
        <div class="min-w-0">
          <div class="text-[13px] text-ink truncate">原事件：{{ restoreItem.event_title || '未知' }}</div>
          <div class="text-[12px] text-faint mt-0.5 leading-relaxed">
            {{ restoreItem.event_deleted ? '原事件已删除，请选择要恢复到的其他事件' : '默认恢复到原事件，也可改挂到其他事件' }}
          </div>
        </div>
      </div>
      <div>
        <label class="lt-label">恢复到事件</label>
        <n-select
          v-model:value="restoreTarget"
          :options="eventOptions"
          filterable
          placeholder="选择目标事件"
        />
      </div>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <n-button @click="restoreShow = false">取消</n-button>
        <n-button type="primary" :loading="restoring" @click="confirmRestore">恢复</n-button>
      </div>
    </template>
  </n-modal>
</template>
