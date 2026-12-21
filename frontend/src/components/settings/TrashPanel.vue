<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { NButton, NImage, NModal, NSelect, NSpin, useDialog, useMessage } from 'naive-ui'
import { eventApi, trashApi } from '../../api'
import { errorMessage } from '../../api/http'
import type { EventItem, TrashAttachment } from '../../types'
import { fmtDateTime, fmtSize } from '../../utils/format'
import AppIcon from '../AppIcon.vue'

const message = useMessage()
const dialog = useDialog()

const loading = ref(false)
const items = ref<TrashAttachment[]>([])
const total = ref(0)
const maxItems = ref(100)
const retentionDays = ref(30)
const events = ref<EventItem[]>([])
const restoreShow = ref(false)
const restoreItem = ref<TrashAttachment | null>(null)
const restoreTarget = ref<string | null>(null)
const restoring = ref(false)

const eventOptions = computed(() =>
  events.value.map((e) => ({ label: `${e.title}（到期 ${e.next_due_date}）`, value: e.id })),
)

async function load() {
  loading.value = true
  try {
    const [trash, eventsRes] = await Promise.all([trashApi.list(), eventApi.list({ include_archived: true })])
    items.value = trash.items
    total.value = trash.total
    maxItems.value = trash.max_items
    retentionDays.value = trash.retention_days
    events.value = eventsRes.items
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    loading.value = false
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
  const originalAvailable = !item.event_deleted && events.value.some((e) => e.id === item.event_id)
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
    await load()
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
        await load()
      } catch (err) {
        message.error(errorMessage(err))
      }
    },
  })
}

function clearTrash() {
  if (!items.value.length) return
  dialog.warning({
    title: '清空回收站',
    content: `将彻底删除回收站内全部 ${items.value.length} 张附件的原图与缩略图，无法恢复。`,
    positiveText: '清空回收站',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const res = await trashApi.clear()
        message.success(`已清空回收站（${res.purged} 张）`)
        await load()
      } catch (err) {
        message.error(errorMessage(err))
      }
    },
  })
}

onMounted(() => {
  load()
})
</script>

<template>
  <section class="space-y-7">
    <div class="flex items-start justify-between gap-4 flex-wrap">
      <div>
        <div class="lt-eyebrow mb-2">Attachment Trash</div>
        <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">附件回收站</h2>
        <p class="text-[13px] text-muted mt-1.5 leading-relaxed max-w-[560px]">
          删除的附件会立即进入回收站，保留 <span class="lt-num text-ink">{{ retentionDays }}</span> 天、最多
          <span class="lt-num text-ink">{{ maxItems }}</span> 张（超出时自动清掉最早进入的）。事件被删除时，其名下附件也会转入这里；可下载原图、恢复到事件或彻底删除。
        </p>
      </div>
      <div class="flex items-center gap-2">
        <n-button size="small" secondary :loading="loading" @click="load">
          <template #icon>
            <AppIcon name="refresh" :size="14" />
          </template>
          刷新
        </n-button>
        <n-button size="small" secondary type="error" :disabled="!items.length" @click="clearTrash">清空回收站</n-button>
      </div>
    </div>

    <div class="flex items-center gap-3 text-[12.5px] text-muted">
      <span>当前 <span class="lt-num text-ink">{{ total }}</span> / {{ maxItems }} 张</span>
      <span class="text-faint">·</span>
      <span>进入回收站起保留 {{ retentionDays }} 天</span>
    </div>

    <n-spin :show="loading">
      <div v-if="items.length" class="space-y-3">
        <div
          v-for="item in items"
          :key="item.id"
          class="flex gap-4 items-center border border-line rounded-xl p-3.5 bg-surface"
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
      <div v-else-if="!loading" class="border border-dashed border-line rounded-xl py-14 text-center">
        <div class="text-[14px] font-medium text-ink">回收站是空的</div>
        <p class="mt-1.5 text-[12.5px] text-faint">删除的票据/发票附件会先暂存在这里，30 天内可下载或恢复。</p>
      </div>
    </n-spin>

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
  </section>
</template>
