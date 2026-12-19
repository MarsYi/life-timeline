<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { NButton, NInput, useDialog, useMessage } from 'naive-ui'
import { authApi } from '../../api'
import { errorMessage } from '../../api/http'
import { useAuthStore } from '../../stores/auth'
import AppIcon from '../AppIcon.vue'

const router = useRouter()
const auth = useAuthStore()
const message = useMessage()
const dialog = useDialog()

const form = reactive({ old_password: '', new_password: '', confirm_password: '' })
const changing = ref(false)

async function changePassword() {
  if (!form.old_password || !form.new_password) {
    message.warning('请填写原密码和新密码')
    return
  }
  if (form.new_password.length < 6) {
    message.warning('新密码至少 6 位')
    return
  }
  if (form.new_password !== form.confirm_password) {
    message.warning('两次输入的新密码不一致')
    return
  }
  changing.value = true
  try {
    await authApi.changePassword(form.old_password, form.new_password)
    form.old_password = ''
    form.new_password = ''
    form.confirm_password = ''
    message.success('密码已修改，其他设备上的会话已失效')
  } catch (err) {
    message.error(errorMessage(err))
  } finally {
    changing.value = false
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
</script>

<template>
  <section class="space-y-7">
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
        <n-input v-model:value="form.old_password" type="password" show-password-on="click" placeholder="原密码" autocomplete="current-password" />
        <n-input v-model:value="form.new_password" type="password" show-password-on="click" placeholder="新密码（6~72 位）" autocomplete="new-password" />
        <n-input v-model:value="form.confirm_password" type="password" show-password-on="click" placeholder="确认新密码" autocomplete="new-password" @keyup.enter="changePassword" />
        <div class="pt-1">
          <n-button type="primary" :loading="changing" @click="changePassword">修改密码</n-button>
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
</template>
