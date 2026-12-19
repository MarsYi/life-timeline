import { defineStore } from 'pinia'
import { ref } from 'vue'
import { authApi } from '../api'
import type { User } from '../types'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(null)
  const loaded = ref(false)
  const loading = ref(false)

  async function fetchMe() {
    if (loaded.value && user.value) return user.value
    loading.value = true
    try {
      const data = await authApi.me()
      user.value = data.user
      return user.value
    } catch {
      user.value = null
      return null
    } finally {
      loaded.value = true
      loading.value = false
    }
  }

  async function login(password: string) {
    const data = await authApi.login(password)
    user.value = data.user
    loaded.value = true
    return data.user
  }

  async function logout() {
    try {
      await authApi.logout()
    } finally {
      user.value = null
      loaded.value = true
    }
  }

  function clear() {
    user.value = null
    loaded.value = true
  }

  return { user, loaded, loading, fetchMe, login, logout, clear }
})
