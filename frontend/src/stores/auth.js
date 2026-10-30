import { ref, computed } from 'vue'
import { defineStore } from 'pinia'

export const useAuthStore = defineStore('auth', () => {
  const token = ref('')
  const user = ref(null)


  const isLoggedIn = computed(() => Boolean(token.value))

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
    setSession,
    logout,
  }
})
