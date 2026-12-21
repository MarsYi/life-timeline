<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { NButton, NInput, useDialog, useMessage } from 'naive-ui'
import { categoryApi } from '../../api'
import { errorMessage } from '../../api/http'
import type { Category } from '../../types'
import CategoryBadge from '../CategoryBadge.vue'

const message = useMessage()
const dialog = useDialog()

const categories = ref<Category[]>([])
const newName = ref('')
const adding = ref(false)
const editingId = ref<string | null>(null)
const editingName = ref('')

async function loadCategories() {
  try {
    categories.value = await categoryApi.list()
  } catch (err) {
    message.error(errorMessage(err))
  }
}

async function addCategory() {
  const name = newName.value.trim()
  if (!name) {
    message.warning('请输入分类名称')
    return
  }
  adding.value = true
  try {
    await categoryApi.create(name)
    newName.value = ''
    message.success('分类已添加')
    await loadCategories()
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    adding.value = false
  }
}

function startEdit(c: Category) {
  editingId.value = c.id
  editingName.value = c.name
}

function cancelEdit() {
  editingId.value = null
  editingName.value = ''
}

async function saveEdit(c: Category) {
  const name = editingName.value.trim()
  if (!name) {
    message.warning('分类名称不能为空')
    return
  }
  try {
    await categoryApi.update(c.id, { name })
    message.success('分类已更新')
    cancelEdit()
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

onMounted(() => {
  loadCategories()
})
</script>

<template>
  <section class="space-y-7">
    <div>
      <div class="lt-eyebrow mb-2">Categories</div>
      <h2 class="text-[18px] font-semibold tracking-[-0.015em] text-ink">分类管理</h2>
      <p class="text-[13px] text-muted mt-1.5">预置分类不可删除；已被事件使用的分类也无法删除。</p>
    </div>

    <div class="max-w-xl space-y-4">
      <div class="flex gap-2">
        <n-input v-model:value="newName" placeholder="新分类名称，例如：保险" maxlength="50" @keyup.enter="addCategory" />
        <n-button type="primary" :loading="adding" @click="addCategory">添加分类</n-button>
      </div>

      <div class="border border-line rounded-xl divide-y divide-line">
        <div v-for="c in categories" :key="c.id" class="flex items-center justify-between gap-2 px-4 py-2.5">
          <template v-if="editingId === c.id">
            <n-input v-model:value="editingName" size="small" maxlength="50" class="max-w-xs" @keyup.enter="saveEdit(c)" />
            <div class="flex gap-1.5">
              <n-button size="small" type="primary" @click="saveEdit(c)">保存</n-button>
              <n-button size="small" @click="cancelEdit">取消</n-button>
            </div>
          </template>
          <template v-else>
            <div class="flex items-center gap-2 min-w-0">
              <CategoryBadge variant="tile" size="sm" :category-id="c.id" :name="c.name" />
              <span class="text-[13.5px] text-ink truncate">{{ c.name }}</span>
              <span v-if="c.is_preset" class="text-[10.5px] text-faint border border-line rounded px-1.5 py-0.5 leading-none">预设</span>
            </div>
            <div class="flex gap-1 shrink-0">
              <n-button size="tiny" quaternary @click="startEdit(c)">重命名</n-button>
              <n-button size="tiny" quaternary type="error" :disabled="c.is_preset" @click="deleteCategory(c)">删除</n-button>
            </div>
          </template>
        </div>
        <div v-if="!categories.length" class="px-4 py-8 text-center text-[13px] text-faint">暂无分类</div>
      </div>
      <p class="text-[12px] text-faint leading-relaxed">预设分类（生日、证件、车辆保养、纪念日、其他、药品、家电数码、健康医疗、居家生活、工作学习）不可删除。每个分类会自动分配颜色与图标，方便在时间线和日历中快速识别。</p>
    </div>
  </section>
</template>
