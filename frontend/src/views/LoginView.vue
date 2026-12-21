<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NInput, useMessage } from 'naive-ui'
import { useAuthStore } from '../stores/auth'
import { errorMessage } from '../api/http'
import AppIcon from '../components/AppIcon.vue'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const message = useMessage()

const password = ref('')
const loading = ref(false)

async function submit() {
  if (loading.value) return
  if (!password.value) {
    message.warning('请输入密码')
    return
  }
  loading.value = true
  try {
    await auth.login(password.value)
    message.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' && route.query.redirect.startsWith('/') ? route.query.redirect : '/'
    router.replace(redirect)
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="min-h-screen grid lg:grid-cols-[1.05fr_1fr]">
    <!-- cover -->
    <section class="lt-cover-glow lt-grid-bg relative hidden lg:flex flex-col justify-between p-12 xl:p-16 border-r border-line overflow-hidden">
      <div class="relative z-10 flex items-center gap-2.5">
        <span
          class="w-7 h-7 rounded-[8px] bg-accent text-white flex items-center justify-center text-[13px] font-semibold leading-none select-none shadow-sm"
        >
          时
        </span>
        <span class="text-[14px] font-semibold tracking-[-0.01em] text-ink">人生时间线</span>
      </div>

      <div class="relative z-10 max-w-[420px]">
        <div class="lt-eyebrow mb-5">Personal Almanac</div>
        <h1 class="text-[42px] xl:text-[48px] font-semibold tracking-[-0.035em] leading-[1.16] text-ink">
          把重要日子，<br />留在时间线上。
        </h1>
        <p class="mt-5 text-[14px] leading-[1.8] text-muted max-w-[340px]">
          生日、证件、保养与每一张票据，按日期排成一条线；到期之前，让提醒先到。
        </p>
      </div>

      <div class="relative z-10 flex items-center gap-5 text-[11.5px] text-muted/80">
        <span class="inline-flex items-center gap-1.5"><AppIcon name="calendar" :size="14" /> 公历 · 农历</span>
        <span class="inline-flex items-center gap-1.5"><AppIcon name="bell" :size="14" /> 飞书提醒</span>
        <span class="inline-flex items-center gap-1.5"><AppIcon name="layers" :size="14" /> 自托管</span>
      </div>
    </section>

    <!-- form -->
    <section class="flex items-center justify-center px-6 py-12 sm:px-10">
      <div class="w-full max-w-[360px]">
        <div class="lg:hidden flex items-center gap-2.5 mb-10">
          <span
            class="w-7 h-7 rounded-[8px] bg-accent text-white flex items-center justify-center text-[13px] font-semibold"
          >
            时
          </span>
          <span class="text-[14px] font-semibold tracking-[-0.01em] text-ink">人生时间线</span>
        </div>

        <div class="lt-eyebrow mb-3">Sign in</div>
        <h2 class="text-[26px] font-semibold tracking-[-0.025em] text-ink leading-tight">登录</h2>
        <p class="mt-2 text-[13px] text-muted">输入密码进入。</p>

        <form class="mt-8 space-y-5" @submit.prevent="submit">
          <div>
            <label class="lt-label">密码</label>
            <n-input
              v-model:value="password"
              type="password"
              show-password-on="click"
              placeholder="请输入密码"
              size="large"
              autocomplete="current-password" autofocus
            />
          </div>
          <n-button type="primary" size="large" block :loading="loading" attr-type="submit">
            进入时间线
          </n-button>
        </form>

        <p class="text-[11.5px] text-faint mt-8 leading-[1.8] border-t border-line pt-5">
          初始密码由服务端的 <code class="lt-code">APP_PASSWORD</code> 决定，登录后可在「设置 → 账号安全」中修改。
        </p>
      </div>
    </section>
  </div>
</template>
