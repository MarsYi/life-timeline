<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import {
  NButton,
  NCheckbox,
  NDatePicker,
  NDrawer,
  NDrawerContent,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NRadioButton,
  NRadioGroup,
  NSpin,
  useMessage,
} from 'naive-ui'
import { attachmentApi, eventApi } from '../api'
import { errorMessage } from '../api/http'
import type { Attachment, Category, EventItem } from '../types'
import { fmtSize, todayStr } from '../utils/format'
import { categoryTheme, isApplianceCategory } from '../utils/category'
import { clipboardImageFiles, filterValidImages } from '../utils/attachment'
import EventAttachments from './EventAttachments.vue'
import AppIcon from './AppIcon.vue'
import CategoryBadge from './CategoryBadge.vue'

const props = defineProps<{ show: boolean; eventId: string | null; categories: Category[] }>()
const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'saved', ev: EventItem): void
}>()

const message = useMessage()
const loading = ref(false)
const saving = ref(false)
const attachmentInput = ref<HTMLInputElement | null>(null)
const existingAttachments = ref<Attachment[]>([])
const pendingFiles = ref<File[]>([])

const form = reactive({
  title: '',
  category_id: '',
  mode: 'reminder' as 'reminder' | 'record',
  calendar_type: 'solar' as 'solar' | 'lunar',
  lunar_month: 8 as number | null,
  lunar_day: 15 as number | null,
  lunar_is_leap: false,
  next_due_date: null as string | null,
  purchased_on: null as string | null,
  repeat_unit: 'none' as 'none' | 'day' | 'month' | 'year',
  repeat_interval: 1,
  repeat_mode: 'fixed_schedule' as 'fixed_schedule' | 'after_completion',
  lead_days: 7,
  note: '',
})

const isEdit = computed(() => !!props.eventId)
const isRecord = computed(() => form.mode === 'record')
const title = computed(() => {
  if (isEdit.value) return isRecord.value ? '编辑记录' : '编辑事件'
  return isRecord.value ? '新建记录' : '新建事件'
})
const selectedCategory = computed(() => props.categories.find((c) => c.id === form.category_id))
const isAppliance = computed(() => isApplianceCategory(form.category_id, selectedCategory.value?.name))

const lunarMonths = [
  { label: '正月', value: 1 }, { label: '二月', value: 2 }, { label: '三月', value: 3 },
  { label: '四月', value: 4 }, { label: '五月', value: 5 }, { label: '六月', value: 6 },
  { label: '七月', value: 7 }, { label: '八月', value: 8 }, { label: '九月', value: 9 },
  { label: '十月', value: 10 }, { label: '冬月', value: 11 }, { label: '腊月', value: 12 },
]

function lunarDayLabel(d: number): string {
  const digits = ['一', '二', '三', '四', '五', '六', '七', '八', '九', '十']
  if (d <= 10) return `初${digits[d - 1]}`
  if (d < 20) return `十${digits[d - 11]}`
  if (d === 20) return '二十'
  if (d < 30) return `廿${digits[d - 21]}`
  return '三十'
}

const lunarDays = Array.from({ length: 30 }, (_, i) => ({ label: lunarDayLabel(i + 1), value: i + 1 }))

const repeatUnitOptions = [
  { label: '不重复', value: 'none' },
  { label: '按天', value: 'day' },
  { label: '按月', value: 'month' },
  { label: '按年', value: 'year' },
]

const repeatUnitLabel = computed(() => {
  if (form.repeat_unit === 'day') return form.repeat_interval === 1 ? '天' : '天'
  if (form.repeat_unit === 'month') return '个月'
  return '年'
})

const categoryChoices = computed(() =>
  props.categories.map((c) => ({ ...c, theme: categoryTheme(c.id, c.name) })),
)

type QuickTemplate = {
  key: string
  label: string
  title: string
  categoryId: string
  leadDays: number
  repeatUnit: 'none' | 'year'
}

const quickTemplates = computed<QuickTemplate[]>(() => {
  const categoryId = (name: string) => props.categories.find((c) => c.name === name)?.id
  const defs = [
    { key: 'id-card', label: '身份证到期', title: '身份证到期', categoryName: '证件', leadDays: 60, repeatUnit: 'none' },
    { key: 'passport', label: '护照/签证到期', title: '护照/签证到期', categoryName: '证件', leadDays: 60, repeatUnit: 'none' },
    { key: 'driver-license', label: '驾驶证换证', title: '驾驶证换证', categoryName: '证件', leadDays: 60, repeatUnit: 'none' },
    { key: 'vehicle-check', label: '车辆年检', title: '车辆年检', categoryName: '车辆保养', leadDays: 30, repeatUnit: 'year' },
    { key: 'car-insurance', label: '车险续保', title: '车险续保', categoryName: '车辆保养', leadDays: 30, repeatUnit: 'year' },
    { key: 'medicine', label: '药品有效期', title: '药品有效期', categoryName: '药品', leadDays: 30, repeatUnit: 'none' },
    { key: 'checkup', label: '年度体检', title: '年度体检', categoryName: '健康医疗', leadDays: 14, repeatUnit: 'year' },
    { key: 'report', label: '复查/接种提醒', title: '复查/接种提醒', categoryName: '健康医疗', leadDays: 7, repeatUnit: 'none' },
    { key: 'warranty', label: '家电/数码质保', title: '家电/数码质保', categoryName: '家电数码', leadDays: 30, repeatUnit: 'none' },
    { key: 'filter', label: '滤芯/耗材更换', title: '滤芯/耗材更换', categoryName: '家电数码', leadDays: 7, repeatUnit: 'none' },
    { key: 'subscription', label: '会员/订阅续费', title: '会员/订阅续费', categoryName: '家电数码', leadDays: 14, repeatUnit: 'none' },
    { key: 'property-fee', label: '物业费缴纳', title: '物业费缴纳', categoryName: '居家生活', leadDays: 14, repeatUnit: 'none' },
    { key: 'insurance', label: '保险续费', title: '保险续费', categoryName: '居家生活', leadDays: 30, repeatUnit: 'year' },
    { key: 'broadband', label: '宽带/套餐到期', title: '宽带/套餐到期', categoryName: '居家生活', leadDays: 14, repeatUnit: 'none' },
    { key: 'contract', label: '合同/证书续期', title: '合同/证书续期', categoryName: '工作学习', leadDays: 30, repeatUnit: 'none' },
  ] as const
  return defs.flatMap(({ categoryName, ...rest }) => {
    const id = categoryId(categoryName)
    return id ? [{ ...rest, categoryId: id }] : []
  })
})

function applyTemplate(t: QuickTemplate) {
  form.title = t.title
  form.category_id = t.categoryId
  form.mode = 'reminder'
  form.calendar_type = 'solar'
  form.repeat_unit = t.repeatUnit
  form.repeat_interval = 1
  form.repeat_mode = 'fixed_schedule'
  form.lead_days = t.leadDays
}

function reset() {
  form.title = ''
  form.category_id = props.categories[0]?.id || ''
  form.mode = 'reminder'
  form.calendar_type = 'solar'
  form.lunar_month = 8
  form.lunar_day = 15
  form.lunar_is_leap = false
  form.next_due_date = null
  form.purchased_on = null
  form.repeat_unit = 'none'
  form.repeat_interval = 1
  form.repeat_mode = 'fixed_schedule'
  form.lead_days = 7
  form.note = ''
  existingAttachments.value = []
  pendingFiles.value = []
}

function fill(ev: EventItem) {
  form.title = ev.title
  form.category_id = ev.category_id
  form.mode = ev.mode === 'record' ? 'record' : 'reminder'
  form.calendar_type = ev.calendar_type
  form.lunar_month = ev.lunar_month
  form.lunar_day = ev.lunar_day
  form.lunar_is_leap = ev.lunar_is_leap
  form.next_due_date = (form.mode === 'record' || ev.calendar_type === 'solar') ? ev.next_due_date : null
  form.purchased_on = ev.purchased_on ?? null
  form.repeat_unit = ev.repeat_unit
  form.repeat_interval = ev.repeat_interval || 1
  form.repeat_mode = ev.repeat_mode
  form.lead_days = ev.lead_days
  form.note = ev.note
  existingAttachments.value = ev.attachments || []
}

async function loadEvent() {
  if (!props.eventId) return
  loading.value = true
  try {
    const ev = await eventApi.get(props.eventId)
    fill(ev)
  } catch (err) {
    message.error(errorMessage(err))
    emit('update:show', false)
  } finally {
    loading.value = false
  }
}

watch(
  () => props.show,
  (v) => {
    if (!v) return
    pendingFiles.value = []
    if (props.eventId) {
      loadEvent()
    } else {
      reset()
    }
  },
)

watch(isAppliance, (appliance) => {
  if (!appliance) form.purchased_on = null
})

watch(
  () => form.mode,
  (mode) => {
    if (mode === 'record') {
      if (!form.next_due_date || form.next_due_date > todayStr()) form.next_due_date = todayStr()
      form.calendar_type = 'solar'
      form.repeat_unit = 'none'
      form.repeat_interval = 1
      form.repeat_mode = 'fixed_schedule'
    } else if (!form.next_due_date) {
      form.next_due_date = todayStr()
    }
  },
)

watch(
  () => form.calendar_type,
  (cal) => {
    if (form.mode === 'record') return
    if (cal === 'lunar') {
      form.repeat_unit = 'year'
      form.repeat_interval = 1
      form.repeat_mode = 'fixed_schedule'
    }
  },
)

function isFutureDate(ts: number): boolean {
  const end = new Date()
  end.setHours(23, 59, 59, 999)
  return ts > end.getTime()
}

function pickFiles() {
  attachmentInput.value?.click()
}

function addFiles(candidates: File[]) {
  if (!candidates.length) return
  const { valid, errors } = filterValidImages(candidates)
  errors.slice(0, 3).forEach((err) => message.warning(err))
  if (valid.length) pendingFiles.value = [...pendingFiles.value, ...valid]
}

function onFilesSelected(e: Event) {
  const input = e.target as HTMLInputElement
  const picked = Array.from(input.files || [])
  input.value = ''
  addFiles(picked)
}

function onPaste(e: ClipboardEvent) {
  if (!props.show) return
  const files = clipboardImageFiles(e)
  if (!files.length) return
  e.preventDefault()
  addFiles(files)
}

onMounted(() => window.addEventListener('paste', onPaste))
onBeforeUnmount(() => window.removeEventListener('paste', onPaste))

function removePendingFile(idx: number) {
  pendingFiles.value.splice(idx, 1)
}

async function removeExistingAttachment(id: string) {
  if (!props.eventId) return
  try {
    await attachmentApi.remove(props.eventId, id)
    existingAttachments.value = existingAttachments.value.filter((a) => a.id !== id)
    message.success('附件已移入回收站，可在「设置 → 附件回收站」中恢复')
  } catch (err) {
    message.error(errorMessage(err))
  }
}

async function submit() {
  if (!form.title.trim()) {
    message.warning(isRecord.value ? '请填写记录标题' : '请填写事件标题')
    return
  }
  if (!form.category_id) {
    message.warning('请选择分类')
    return
  }

  let payload: Record<string, any>
  if (form.mode === 'record') {
    if (!form.next_due_date) {
      message.warning('请选择发生日期')
      return
    }
    if (form.next_due_date > todayStr()) {
      message.warning('发生日期不能晚于今天')
      return
    }
    payload = {
      title: form.title.trim(),
      category_id: form.category_id,
      mode: 'record',
      calendar_type: 'solar',
      next_due_date: form.next_due_date,
      repeat_unit: 'none',
      repeat_interval: 1,
      repeat_mode: 'fixed_schedule',
      lead_days: 0,
      note: form.note.trim(),
      purchased_on: isAppliance.value ? (form.purchased_on || null) : null,
    }
  } else {
    if (form.calendar_type === 'solar' && !form.next_due_date) {
      message.warning('请选择到期日期')
      return
    }
    if (form.calendar_type === 'lunar' && (!form.lunar_month || !form.lunar_day)) {
      message.warning('请选择农历月日')
      return
    }
    payload = {
      title: form.title.trim(),
      category_id: form.category_id,
      mode: 'reminder',
      calendar_type: form.calendar_type,
      lead_days: form.lead_days ?? 7,
      note: form.note.trim(),
      purchased_on: isAppliance.value ? (form.purchased_on || null) : null,
    }
    if (form.calendar_type === 'lunar') {
      payload.lunar_month = form.lunar_month
      payload.lunar_day = form.lunar_day
      payload.lunar_is_leap = form.lunar_is_leap
      payload.repeat_unit = 'year'
      payload.repeat_interval = 1
      payload.repeat_mode = 'fixed_schedule'
    } else {
      payload.next_due_date = form.next_due_date
      payload.repeat_unit = form.repeat_unit
      payload.repeat_interval = form.repeat_unit === 'none' ? 1 : (form.repeat_interval || 1)
      payload.repeat_mode = form.repeat_unit === 'none' ? 'fixed_schedule' : form.repeat_mode
    }
  }

  const noun = form.mode === 'record' ? '记录' : '事件'
  saving.value = true
  try {
    let saved: EventItem
    if (isEdit.value && props.eventId) {
      saved = await eventApi.update(props.eventId, payload)
    } else {
      saved = await eventApi.create(payload)
    }
    if (pendingFiles.value.length) {
      try {
        await attachmentApi.upload(saved.id, pendingFiles.value)
        message.success(isEdit.value ? `${noun}与附件已保存` : `${noun}与附件已创建`)
      } catch (err) {
        message.warning(
          `${noun}已保存，但附件上传失败：${errorMessage(err)}。可在${noun}详情中重新添加附件。`,
          { duration: 8000 },
        )
      }
    } else {
      message.success(isEdit.value ? `${noun}已保存` : `${noun}已创建`)
    }
    emit('saved', saved)
    emit('update:show', false)
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <n-drawer :show="show" :width="560" placement="right" @update:show="(v: boolean) => emit('update:show', v)">
    <n-drawer-content :title="title" closable>
      <n-spin :show="loading">
        <n-form label-placement="top">
          <n-form-item label="事件类型">
            <div class="w-full">
              <n-radio-group v-model:value="form.mode">
                <n-radio-button value="reminder">到期提醒</n-radio-button>
                <n-radio-button value="record">仅作记录</n-radio-button>
              </n-radio-group>
              <p class="text-[12px] text-faint mt-2 mb-0 leading-relaxed">
                {{ isRecord ? '只记录这件事发生的时间，方便日后回顾；不计算到期、不发送提醒。' : '在到期前按提前天数提醒你，并出现在时间线和日历中。' }}
              </p>
            </div>
          </n-form-item>
          <n-form-item v-if="!isEdit && !isRecord && quickTemplates.length" label="常用模板">
            <div class="flex flex-wrap gap-2">
              <n-button v-for="t in quickTemplates" :key="t.key" size="small" secondary @click="applyTemplate(t)">
                {{ t.label }}
              </n-button>
            </div>
          </n-form-item>
          <n-form-item label="事件标题" required>
            <n-input
              v-model:value="form.title"
              :placeholder="isRecord ? '例如：更换净水器滤芯、补牙记录' : '例如：爸爸生日、汽车保养、换身份证'"
              maxlength="191"
            />
          </n-form-item>
          <n-form-item label="分类" required>
            <div class="grid grid-cols-2 sm:grid-cols-3 gap-2 w-full">
              <button
                v-for="c in categoryChoices"
                :key="c.id"
                type="button"
                class="lt-cat-option"
                :class="{ 'is-selected': form.category_id === c.id }"
                :style="form.category_id === c.id ? { color: c.theme.color, backgroundColor: c.theme.bg, borderColor: c.theme.border } : undefined"
                @click="form.category_id = c.id"
              >
                <CategoryBadge variant="tile" size="sm" :category-id="c.id" :name="c.name" />
                <span class="truncate">{{ c.name }}</span>
              </button>
            </div>
          </n-form-item>
          <n-form-item v-if="isAppliance" label="已购入时间（可选）">
            <n-date-picker
              v-model:formatted-value="form.purchased_on"
              value-format="yyyy-MM-dd"
              type="date"
              clearable
              style="width: 100%"
              placeholder="选择购买日期，方便记录质保和使用时长"
            />
          </n-form-item>
          <template v-if="isRecord">
            <n-form-item label="发生日期" required>
              <n-date-picker
                v-model:formatted-value="form.next_due_date"
                value-format="yyyy-MM-dd"
                type="date"
                clearable
                style="width: 100%"
                placeholder="选择发生日期（不能晚于今天）"
                :is-date-disabled="isFutureDate"
              />
            </n-form-item>
          </template>
          <template v-else>
            <div class="grid grid-cols-2 gap-3">
              <n-form-item label="提前提醒天数">
                <n-input-number v-model:value="form.lead_days" :min="0" :max="365" :show-button="false" style="width: 100%">
                  <template #suffix>天</template>
                </n-input-number>
              </n-form-item>
              <n-form-item label="日期类型">
                <n-radio-group v-model:value="form.calendar_type">
                  <n-radio-button value="solar">公历</n-radio-button>
                  <n-radio-button value="lunar">农历</n-radio-button>
                </n-radio-group>
              </n-form-item>
            </div>

            <template v-if="form.calendar_type === 'solar'">
              <n-form-item label="下次到期日期" required>
                <n-date-picker v-model:formatted-value="form.next_due_date" value-format="yyyy-MM-dd" type="date" clearable style="width: 100%" placeholder="选择日期" />
              </n-form-item>
            </template>
            <template v-else>
              <div class="grid grid-cols-3 gap-3">
                <n-form-item label="农历月" required>
                  <n-select v-model:value="form.lunar_month" :options="lunarMonths" />
                </n-form-item>
                <n-form-item label="农历日" required>
                  <n-select v-model:value="form.lunar_day" :options="lunarDays" />
                </n-form-item>
                <n-form-item label="闰月">
                  <div class="h-10 flex items-center">
                    <n-checkbox v-model:checked="form.lunar_is_leap">闰月</n-checkbox>
                  </div>
                </n-form-item>
              </div>
              <p class="text-[12px] text-faint -mt-2 mb-4 leading-relaxed">
                农历事件按每年农历固定日期重复；当年若无对应闰月会自动按普通同月计算，农历三十缺失时按廿九。下次公历日期将在保存后自动换算。
              </p>
            </template>

            <template v-if="form.calendar_type === 'solar'">
              <div class="grid grid-cols-2 gap-3">
                <n-form-item label="重复规则">
                  <n-select v-model:value="form.repeat_unit" :options="repeatUnitOptions" />
                </n-form-item>
                <n-form-item v-if="form.repeat_unit !== 'none'" label="间隔">
                  <n-input-number v-model:value="form.repeat_interval" :min="1" :max="999" :show-button="false" style="width: 100%">
                    <template #suffix>每 {{ repeatUnitLabel }}</template>
                  </n-input-number>
                </n-form-item>
              </div>
              <template v-if="form.repeat_unit !== 'none'">
                <n-form-item label="推进方式">
                  <n-radio-group v-model:value="form.repeat_mode" class="flex flex-wrap gap-2">
                    <n-radio-button value="fixed_schedule">固定日期推进</n-radio-button>
                    <n-radio-button value="after_completion">完成后推进</n-radio-button>
                  </n-radio-group>
                </n-form-item>
                <p class="text-[12px] text-faint -mt-2 mb-4 leading-relaxed">
                  {{
                    form.repeat_unit === 'year' && form.repeat_mode === 'fixed_schedule'
                      ? '每年固定日期（纪念日/生日）会记录最初发生的日期，并自动滚动到下一个周年日提醒，不会显示逾期。'
                      : form.repeat_mode === 'fixed_schedule'
                        ? '固定日期推进：点击「完成」后，从原到期日顺延一个周期；到期未完成会一直显示为逾期。'
                        : '完成后推进：下一次到期日 = 实际完成日 + 周期（适合保养等按实际完成时间计算的周期）；到期未完成会一直显示为逾期。'
                  }}
                </p>
              </template>
            </template>
          </template>

          <n-form-item label="备注（可选）">
            <n-input v-model:value="form.note" type="textarea" :rows="2" placeholder="补充说明，例如型号、地点等" />
          </n-form-item>

          <div class="border-t border-line pt-5 mt-2">
            <div class="flex items-center justify-between gap-3 mb-3">
              <div>
                <div class="lt-section-title">附件（票据 / 发票）</div>
                <div class="text-[12px] text-faint mt-1 leading-relaxed">
                  可选，随事件一并保存；PNG / JPEG，单张 ≤ 20MB，不限张数。支持 Ctrl + V 粘贴剪贴板图片
                </div>
              </div>
              <n-button size="small" secondary type="primary" @click="pickFiles">
                <template #icon>
                  <AppIcon name="image" :size="14" />
                </template>
                选择图片（{{ existingAttachments.length + pendingFiles.length }} 张）
              </n-button>
            </div>
            <input ref="attachmentInput" type="file" accept="image/png,image/jpeg" multiple class="hidden" @change="onFilesSelected" />

            <div v-if="isEdit && existingAttachments.length" class="mb-3">
              <div class="text-[12px] text-muted mb-2">已有附件（{{ existingAttachments.length }} 张），点击 × 移入回收站</div>
              <EventAttachments :attachments="existingAttachments" :size="72" editable @remove="removeExistingAttachment" />
            </div>

            <div v-if="pendingFiles.length" class="mb-3">
              <div class="text-[12px] text-muted mb-2">待保存附件（{{ pendingFiles.length }} 张，保存事件后上传）</div>
              <div class="space-y-1.5">
                <div v-for="(f, fi) in pendingFiles" :key="fi" class="flex items-center justify-between gap-2 text-[12px] lt-soft-panel px-3 py-2">
                  <span class="truncate text-ink-2">{{ f.name }}</span>
                  <span class="text-faint shrink-0 lt-mono text-[11px]">{{ fmtSize(f.size) }}</span>
                  <n-button size="tiny" quaternary type="error" @click="removePendingFile(fi)">移除</n-button>
                </div>
              </div>
            </div>
            <div v-if="!isEdit && !pendingFiles.length" class="text-[12px] text-faint border border-dashed border-line rounded-xl py-6 text-center leading-relaxed">
              暂未添加附件（可选择图片、Ctrl + V 粘贴截图，或先保存事件后到详情中添加）
            </div>
            <div v-else-if="isEdit && !existingAttachments.length && !pendingFiles.length" class="text-[12px] text-faint border border-dashed border-line rounded-xl py-6 text-center leading-relaxed">
              暂未添加附件（可选择图片、Ctrl + V 粘贴截图，或先保存事件后到详情中添加）
            </div>
          </div>
        </n-form>
      </n-spin>
      <template #footer>
        <div class="flex justify-end gap-2">
          <n-button @click="emit('update:show', false)">取消</n-button>
          <n-button type="primary" :loading="saving" @click="submit">
            {{ isEdit ? '保存修改' : isRecord ? '创建记录' : '创建事件' }}
          </n-button>
        </div>
      </template>
    </n-drawer-content>
  </n-drawer>
</template>
