<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  NButton,
  NDatePicker,
  NDrawer,
  NDrawerContent,
  NInput,
  NModal,
  NSpin,
  useDialog,
  useMessage,
} from 'naive-ui'
import { attachmentApi, eventApi } from '../api'
import { errorMessage } from '../api/http'
import type { EventItem } from '../types'
import { STATUS_META, daysSince, daysText, eventSubtitle, fmtDateTime, statusClass, todayStr } from '../utils/format'
import { isApplianceCategory } from '../utils/category'
import { clipboardImageFiles, filterValidImages } from '../utils/attachment'
import EventAttachments from './EventAttachments.vue'
import AppIcon from './AppIcon.vue'
import CategoryBadge from './CategoryBadge.vue'

const props = defineProps<{ show: boolean; eventId: string | null }>()
const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'changed'): void
  (e: 'edit', ev: EventItem): void
}>()

const message = useMessage()
const dialog = useDialog()

const event = ref<EventItem | null>(null)
const loading = ref(false)
const completing = ref(false)
const completeModal = ref(false)
const completeNote = ref('')
const completeDate = ref<string | null>(todayStr())
const attachmentInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)

const isRecord = computed(() => event.value?.mode === 'record')
const statusText = computed(() => {
  if (!event.value) return ''
  if (isRecord.value) return '已记录'
  return event.value.archived ? '已完成' : (STATUS_META[event.value.status]?.label || event.value.status)
})
const statusClassValue = computed(() => {
  if (!event.value) return ''
  if (isRecord.value) return statusClass('recorded')
  return statusClass(event.value.archived ? 'completed' : event.value.status)
})
const attachments = computed(() => event.value?.attachments || [])
const logs = computed(() => (event.value?.logs ? [...event.value.logs].reverse() : []))
const isAppliance = computed(() =>
  isApplianceCategory(event.value?.category_id, event.value?.category_name),
)
const purchasedDays = computed(() => daysSince(event.value?.purchased_on))

async function reload() {
  if (!props.eventId) return
  loading.value = true
  try {
    event.value = await eventApi.get(props.eventId)
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    loading.value = false
  }
}

watch(
  () => [props.show, props.eventId],
  ([show]) => {
    if (show && props.eventId) {
      event.value = null
      reload()
    }
  },
)

function openComplete() {
  completeNote.value = ''
  completeDate.value = todayStr()
  completeModal.value = true
}

async function doComplete() {
  if (!event.value) return
  completing.value = true
  try {
    const updated = await eventApi.complete(event.value.id, {
      done_on: completeDate.value || null,
      note: completeNote.value.trim(),
    })
    event.value = updated
    completeModal.value = false
    message.success(updated.archived ? '已完成并归档' : `已完成，下次到期：${updated.next_due_date}`)
    emit('changed')
    await reload()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    completing.value = false
  }
}

function startEdit() {
  if (!event.value) return
  emit('edit', event.value)
}

function deleteEvent() {
  if (!event.value) return
  const target = event.value
  dialog.error({
    title: isRecord.value ? '删除记录' : '删除事件',
    content: `确定删除「${target.title}」吗？${isRecord.value ? '记录' : '事件'}删除后不可恢复${
      target.attachment_count
        ? `；其名下的 ${target.attachment_count} 张附件会立即转入「设置 → 附件回收站」，保留 30 天可下载或恢复到其他事件`
        : ''
    }。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await eventApi.remove(target.id)
        message.success('事件已删除')
        emit('changed')
        emit('update:show', false)
      } catch (err) {
        message.error(errorMessage(err))
      }
    },
  })
}

function pickAttachments() {
  attachmentInput.value?.click()
}

async function uploadFiles(candidates: File[]) {
  if (!event.value || !candidates.length) return
  const { valid, errors } = filterValidImages(candidates)
  errors.slice(0, 3).forEach((err) => message.warning(err))
  if (!valid.length) return
  uploading.value = true
  try {
    await attachmentApi.upload(event.value.id, valid)
    message.success(valid.length > 1 ? `已添加 ${valid.length} 张附件` : '附件已添加')
    emit('changed')
    await reload()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    uploading.value = false
  }
}

async function onAttachmentsSelected(e: Event) {
  const input = e.target as HTMLInputElement
  const picked = Array.from(input.files || [])
  input.value = ''
  await uploadFiles(picked)
}

function onPaste(e: ClipboardEvent) {
  if (!props.show || !event.value) return
  const files = clipboardImageFiles(e)
  if (!files.length) return
  e.preventDefault()
  uploadFiles(files)
}

onMounted(() => window.addEventListener('paste', onPaste))
onBeforeUnmount(() => window.removeEventListener('paste', onPaste))

async function removeAttachment(attachmentId: string) {
  if (!event.value) return
  try {
    await attachmentApi.remove(event.value.id, attachmentId)
    message.success('附件已移入回收站，可在「设置 → 附件回收站」中恢复或下载')
    emit('changed')
    await reload()
  } catch (err) {
    message.error(errorMessage(err))
  }
}
</script>

<template>
  <n-drawer :show="show" :width="600" placement="right" @update:show="(v: boolean) => emit('update:show', v)">
    <n-drawer-content title="事件详情" closable>
      <n-spin :show="loading">
        <div v-if="event" class="space-y-6">
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <div class="flex items-center gap-2 flex-wrap">
                <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink break-all">{{ event.title }}</h2>
                <span :class="statusClassValue">
                  {{ statusText }}
                </span>
              </div>
              <div class="flex items-center gap-2 flex-wrap mt-2">
                <CategoryBadge :category-id="event.category_id" :name="event.category_name" size="sm" />
                <span class="text-[12px] text-faint">{{ isRecord ? '仅作记录' : event.repeat_label }}</span>
              </div>
            </div>
            <div class="flex gap-1.5 shrink-0 flex-wrap justify-end">
              <n-button v-if="!isRecord && !event.archived" size="small" type="primary" @click="openComplete">
                <template #icon>
                  <AppIcon name="check" :size="14" />
                </template>
                完成
              </n-button>
              <n-button size="small" secondary @click="startEdit">
                <template #icon>
                  <AppIcon name="edit" :size="14" />
                </template>
                编辑
              </n-button>
              <n-button size="small" secondary type="error" @click="deleteEvent">删除</n-button>
            </div>
          </div>

          <div class="grid grid-cols-2 gap-3">
            <div class="lt-soft-panel px-4 py-3.5">
              <div class="lt-eyebrow !text-[10px] mb-2">{{ isRecord ? '发生日期' : '下次到期' }}</div>
              <div class="lt-num text-[18px] font-medium text-ink leading-none">{{ event.next_due_date }}</div>
              <div v-if="isRecord" class="text-[12px] mt-2 text-muted">
                {{ eventSubtitle(event) }} · 仅记录
              </div>
              <div v-else class="text-[12px] mt-2" :style="{ color: STATUS_META[event.status].color }">
                {{ eventSubtitle(event) }} · {{ daysText(event) }}
              </div>
              <div v-if="!isRecord && event.last_completed_at" class="text-[12px] text-muted mt-1.5">
                上次完成 {{ fmtDateTime(event.last_completed_at) }} · 已过
                <span class="font-medium text-ink">{{ daysSince(event.last_completed_at) }} 天</span>
              </div>
            </div>
            <div class="lt-soft-panel px-4 py-3.5">
              <div class="lt-eyebrow !text-[10px] mb-2">{{ isRecord ? '事件类型' : '提醒与重复' }}</div>
              <template v-if="isRecord">
                <div class="text-[13px] text-ink">仅作记录</div>
                <div class="text-[12px] text-faint mt-1.5">不计算到期、不发送提醒</div>
              </template>
              <template v-else>
                <div class="text-[13px] text-ink">提前 {{ event.lead_days }} 天提醒</div>
                <div class="text-[12px] text-faint mt-1.5">{{ event.repeat_label }}</div>
              </template>
            </div>
          </div>

          <div v-if="isAppliance" class="lt-soft-panel px-4 py-3.5 flex items-center justify-between gap-4">
            <div class="min-w-0">
              <div class="lt-eyebrow !text-[10px] mb-2">已购入时间</div>
              <div v-if="event.purchased_on" class="lt-num text-[16px] font-medium text-ink leading-none">
                {{ event.purchased_on }}
              </div>
              <div v-else class="text-[13px] text-faint leading-relaxed">未记录，可通过「编辑」补充购入日期</div>
            </div>
            <div v-if="event.purchased_on && purchasedDays !== null && purchasedDays >= 0" class="text-[12px] text-muted shrink-0 text-right">
              已使用 <span class="font-medium text-ink">{{ purchasedDays }} 天</span>
            </div>
          </div>

          <div v-if="event.note" class="text-[13px] text-ink-2 lt-soft-panel px-4 py-3 whitespace-pre-wrap leading-relaxed">
            {{ event.note }}
          </div>

          <div>
            <div class="flex items-center justify-between mb-2.5">
              <div class="lt-section-title">票据附件 <span class="text-faint font-normal">（{{ attachments.length }} 张）</span></div>
              <n-button size="small" secondary type="primary" :loading="uploading" @click="pickAttachments">
                <template #icon>
                  <AppIcon name="plus" :size="14" />
                </template>
                添加附件
              </n-button>
            </div>
            <input ref="attachmentInput" type="file" accept="image/png,image/jpeg" multiple class="hidden" @change="onAttachmentsSelected" />
            <EventAttachments v-if="attachments.length" :attachments="attachments" :size="88" editable @remove="removeAttachment" />
            <div v-else class="text-[13px] text-faint border border-dashed border-line rounded-xl py-7 text-center leading-relaxed">
              还没有附件，点击右上角「添加附件」选择图片，或直接 <span class="text-ink-2">Ctrl + V</span> 粘贴截图<br />
              <span class="text-[12px]">PNG / JPEG，单张 ≤ 20MB，不限张数</span>
            </div>
          </div>

          <div v-if="!isRecord">
            <div class="lt-section-title mb-3">完成记录</div>
            <div v-if="logs.length" class="space-y-3">
              <div v-for="log in logs" :key="log.id" class="flex gap-3">
                <div class="w-[7px] h-[7px] rounded-full bg-ink mt-[5px] shrink-0" />
                <div class="min-w-0">
                  <div class="text-[13px] text-ink-2">
                    <span class="lt-mono text-[12px]">{{ fmtDateTime(log.happened_at) }}</span> 完成
                    <span class="text-faint text-[12px]">（{{ log.from_due_date }} → {{ log.to_due_date || '归档' }}）</span>
                  </div>
                  <div v-if="log.note" class="text-[12px] text-muted mt-1 whitespace-pre-wrap leading-relaxed">{{ log.note }}</div>
                </div>
              </div>
            </div>
            <div v-else class="text-[12px] text-faint">尚无完成记录</div>
          </div>

          <div class="text-[11.5px] text-faint pt-4 border-t border-line">
            创建于 {{ fmtDateTime(event.created_at) }}
            <span v-if="event.last_completed_at"> · 上次完成 {{ fmtDateTime(event.last_completed_at) }}</span>
          </div>
        </div>
        <div v-else-if="!loading" class="text-[13px] text-faint py-10 text-center">未找到事件</div>
      </n-spin>
    </n-drawer-content>
  </n-drawer>

  <n-modal v-model:show="completeModal" preset="card" title="完成事件" style="width: 420px; max-width: 92vw" :bordered="false">
    <div v-if="event" class="space-y-4">
      <div class="text-[13px] text-muted leading-relaxed">
        标记「{{ event.title }}」为已完成。当前到期日：<span class="lt-mono text-[12px] text-ink">{{ event.next_due_date }}</span>
      </div>
      <div>
        <label class="lt-label">实际完成日期</label>
        <n-date-picker v-model:formatted-value="completeDate" value-format="yyyy-MM-dd" type="date" style="width: 100%" />
      </div>
      <div>
        <label class="lt-label">完成备注（可选）</label>
        <n-input v-model:value="completeNote" type="textarea" :rows="2" placeholder="例如：已换新证 / 4S 店保养" />
      </div>
      <p class="text-[12px] text-faint leading-relaxed">
        {{
          event.repeat_unit === 'none'
            ? '一次性事件完成后会归档，不再提醒。'
            : '完成后会按重复规则自动计算下一次到期日；每年固定日期（纪念日/生日）自动滚动到下一个周年日提醒，完成后推进事件按实际完成日期计算。'
        }}
      </p>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <n-button @click="completeModal = false">取消</n-button>
        <n-button type="primary" :loading="completing" @click="doComplete">确认完成</n-button>
      </div>
    </template>
  </n-modal>
</template>
