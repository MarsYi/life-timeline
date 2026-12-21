<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import NotifyPanel from '../components/settings/NotifyPanel.vue'
import HolidaysPanel from '../components/settings/HolidaysPanel.vue'
import TrashPanel from '../components/settings/TrashPanel.vue'
import CategoriesPanel from '../components/settings/CategoriesPanel.vue'
import AccountPanel from '../components/settings/AccountPanel.vue'

const activeTab = ref('notify')

const sections = [
  { key: 'notify', label: '飞书提醒', icon: 'bell' },
  { key: 'holidays', label: '节假日', icon: 'calendar' },
  { key: 'trash', label: '附件回收站', icon: 'trash' },
  { key: 'categories', label: '分类管理', icon: 'layers' },
  { key: 'account', label: '账号安全', icon: 'lock' },
]

const panels: Record<string, any> = {
  notify: NotifyPanel,
  holidays: HolidaysPanel,
  trash: TrashPanel,
  categories: CategoriesPanel,
  account: AccountPanel,
}

const currentPanel = computed(() => panels[activeTab.value])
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
              ? 'text-ink font-medium bg-surface border border-line lg:border-line lg:bg-surface/80 shadow-sm'
              : 'text-muted hover:text-ink hover:bg-surface/55'
          "
          @click="activeTab = s.key"
        >
          <span
            v-if="activeTab === s.key"
            class="hidden lg:block absolute left-0 top-1/2 -translate-y-1/2 w-[3px] h-4 rounded-full bg-accent"
          />
          <AppIcon :name="s.icon" :size="16" :class="activeTab === s.key ? 'text-accent' : ''" />
          <span>{{ s.label }}</span>
        </button>
      </nav>

      <!-- panels -->
      <div class="lt-card p-5 sm:p-7 min-w-0">
        <KeepAlive>
          <component :is="currentPanel" />
        </KeepAlive>
      </div>
    </div>
  </div>
</template>
