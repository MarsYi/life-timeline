<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, useDialog, useMessage } from 'naive-ui'
import { useAuthStore } from './stores/auth'
import { setUnauthorizedHandler } from './api/http'
import AppIcon from './components/AppIcon.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const dialog = useDialog()
const message = useMessage()

const navItems = [
  { name: 'timeline', label: '时间线', to: '/', icon: 'timeline' },
  { name: 'calendar', label: '日历', to: '/calendar', icon: 'calendar' },
  { name: 'settings', label: '设置', to: '/settings', icon: 'settings' },
]

const isLogin = computed(() => route.name === 'login')

setUnauthorizedHandler(() => {
  auth.clear()
  if (route.name !== 'login') {
    message.warning('登录已失效，请重新登录')
    router.replace({ name: 'login', query: { redirect: route.fullPath } })
  }
})

function logout() {
  dialog.warning({
    title: '退出登录',
    content: '确定要退出当前账号吗？',
    positiveText: '退出',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await auth.logout()
      } finally {
        router.replace({ name: 'login' })
      }
    },
  })
}
</script>

<template>
  <div v-if="isLogin" class="min-h-screen">
    <router-view />
  </div>

  <div v-else class="min-h-screen">
    <!-- desktop left rail -->
    <aside
      class="hidden md:flex md:flex-col fixed inset-y-0 left-0 w-[200px] z-40 px-4 py-5 border-r border-line bg-bg/55 backdrop-blur-sm"
    >
      <router-link to="/" class="flex items-center gap-2.5 px-3">
        <span
          class="w-7 h-7 rounded-[8px] bg-accent text-white flex items-center justify-center text-[13px] font-semibold leading-none select-none shrink-0 shadow-sm"
        >
          时
        </span>
        <span class="min-w-0">
          <span class="block text-[14px] font-semibold tracking-[-0.01em] text-ink leading-tight">人生时间线</span>
          <span class="lt-eyebrow block mt-1 !text-[9.5px]">Life Timeline</span>
        </span>
      </router-link>

      <nav class="mt-9 flex flex-col gap-1">
        <router-link
          v-for="item in navItems"
          :key="item.name"
          :to="item.to"
          class="lt-nav-item relative flex items-center gap-2.5 h-9 pl-3.5 pr-3 rounded-[9px] text-[13.5px]"
          :class="
            route.name === item.name
              ? 'text-ink font-medium bg-surface/85 border border-line shadow-sm'
              : 'text-muted border border-transparent hover:text-ink hover:bg-surface/55'
          "
        >
          <span
            v-if="route.name === item.name"
            class="absolute left-0 top-1/2 -translate-y-1/2 w-[3px] h-4 rounded-full bg-accent"
          />
          <AppIcon :name="item.icon" :size="17" :class="route.name === item.name ? 'text-accent' : ''" />
          <span>{{ item.label }}</span>
        </router-link>
      </nav>

      <div class="mt-auto pt-4 border-t border-line">
        <div class="flex items-center gap-2 px-3 py-1.5 min-w-0">
          <AppIcon name="user" :size="15" class="text-faint shrink-0" />
          <span class="text-[12.5px] text-muted truncate">{{ auth.user?.username || 'admin' }}</span>
        </div>
        <button
          type="button"
          class="lt-nav-item w-full flex items-center gap-2.5 h-9 px-3 rounded-[9px] text-[13px] text-muted hover:text-ink hover:bg-surface/60"
          @click="logout"
        >
          <AppIcon name="logout" :size="16" />
          <span>退出登录</span>
        </button>
      </div>
    </aside>

    <!-- content -->
    <div class="md:pl-[200px] min-h-screen flex flex-col">
      <!-- mobile top bar -->
      <header
        class="md:hidden sticky top-0 z-40 h-14 px-5 flex items-center justify-between bg-bg/85 backdrop-blur border-b border-line"
      >
        <router-link to="/" class="flex items-center gap-2">
          <span
            class="w-[26px] h-[26px] rounded-[7px] bg-accent text-white flex items-center justify-center text-[12px] font-semibold"
          >
            时
          </span>
          <span class="text-[14px] font-semibold tracking-[-0.01em]">人生时间线</span>
        </router-link>
        <n-button quaternary size="small" @click="logout">退出</n-button>
      </header>

      <main class="flex-1 w-full max-w-[1120px] mx-auto px-5 sm:px-8 lg:px-10 pt-6 sm:pt-9 pb-28 md:pb-12">
        <router-view v-slot="{ Component }">
          <transition name="lt-fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>

      <footer class="hidden md:block pb-6 text-center text-[11px] text-faint tracking-wide">
        人生时间线 · 数据保存在你自己的服务器
      </footer>
    </div>

    <!-- mobile bottom tab -->
    <nav
      class="md:hidden fixed bottom-0 inset-x-0 z-40 h-[60px] bg-surface/95 backdrop-blur border-t border-line grid grid-cols-3"
    >
      <router-link
        v-for="item in navItems"
        :key="item.name"
        :to="item.to"
        class="flex flex-col items-center justify-center gap-1 text-[10.5px]"
        :class="route.name === item.name ? 'text-ink font-medium' : 'text-faint'"
      >
        <AppIcon :name="item.icon" :size="19" :class="route.name === item.name ? 'text-accent' : ''" />
        <span>{{ item.label }}</span>
      </router-link>
    </nav>
  </div>
</template>
