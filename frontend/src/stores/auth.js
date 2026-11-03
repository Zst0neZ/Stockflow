import { ref, computed } from 'vue'
import { defineStore } from 'pinia'

export const useAuthStore = defineStore('auth', () => {
  const token = ref('')
  const user = ref(null)

  const isLoggedIn = computed(() => Boolean(token.value))
  const isAdmin = computed(() => user.value?.roles?.includes('admin') === true)
  const isOperator = computed(() => user.value?.roles?.includes('operator') === true)

  function setSession(accessToken, userInfo) {
    token.value = accessToken
    user.value = userInfo
  }

  function logout() {
    token.value = ''
    user.value = null
  }

  return {
    token,
    user,
    isLoggedIn,
    isAdmin,
    isOperator,
    setSession,
    logout,
  }
})
