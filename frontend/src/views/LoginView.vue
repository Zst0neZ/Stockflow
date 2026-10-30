<script setup>
import { ref } from 'vue'
import { RouterLink,useRouter,useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const username = ref('')
const password = ref('')
const errorMessage = ref('')
const showPassword = ref(false)
const loading  =ref(false)
const auth = useAuthStore()
const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL || "/api").replace(/\/$/, '')
async function login() {
  if (loading.value) return

  loading.value = true
  errorMessage.value = ''

  try{
    const response = await fetch(`${apiBaseUrl}/auth/login`,{
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        username: username.value,
        password: password.value,
      }),
    })
    if(!response.ok){
      if (response.status === 401) {
        throw new Error('账号或密码错误')
      }

      if (response.status === 403) {
        throw new Error('登录被拒绝，请检查账号状态')
      }

      throw new Error('登录失败，请稍后重试')
    }
    const data = await response.json()
    if (typeof data.token !== 'string' || !data.token) {
      throw new Error('服务器未返回有效的 Token')
    }
    if(!data.user || typeof data.user.id !== 'string'){
      throw new Error('服务器未返回有效的用户信息')
    }

    auth.setSession(data.token, data.user)
    password.value = ''
    await router.replace({ name: 'home' })
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '登录失败'
  } finally {
    loading.value = false
  }
}


</script>

<template>
  <main class="container py-4 py-md-5">
    <div class="row justify-content-center">
      <div class="col-12 col-sm-10 col-md-7 col-lg-5">
        <section class="card border-0 shadow-sm rounded-4">
          <div class="card-body p-4 p-md-5">
            <div class="mb-4">
              <span class="text-primary fw-bold">StockFlow</span>
              <h1 class="h3 mt-2 mb-2">欢迎回来</h1>
              <p class="text-body-secondary mb-0">
                登录账号，继续管理库存与采购。
              </p>
            </div>
            <div
              v-if="route.query.registered === '1'"
              class="alert alert-success"
              role="status"
            >
              注册成功，请登录。
            </div>
            <form @submit.prevent="login">
              <div class="mb-3">
                <label for="login-username" class="form-label">
                  账号
                </label>
                <input
                  id="login-username"
                  v-model="username"
                  name="username"
                  type="text"
                  class="form-control form-control-lg"
                  placeholder="请输入账号"
                  autocomplete="username"
                  required
                />
              </div>

              <div class="mb-3">
                <label for="login-password" class="form-label">
                  密码
                </label>

                <div class="input-group input-group-lg">
                  <input
                    id="login-password"
                    v-model="password"
                    name="password"
                    :type="showPassword ? 'text' : 'password'"
                    class="form-control"
                    placeholder="请输入密码"
                    autocomplete="current-password"
                    required
                  />
                  <button
                    type="button"
                    class="btn btn-outline-secondary"
                    :aria-pressed="showPassword"
                    aria-controls="login-password"
                    @click="showPassword = !showPassword"
                  >
                    {{ showPassword ? '隐藏' : '显示' }}
                  </button>
                </div>
              </div>

              <div v-if="errorMessage" class="alert alert-danger" role="alert">
                {{ errorMessage }}
              </div>

              <button
                type="submit"
                class="btn btn-primary btn-lg w-100 mt-2"
                :disabled="loading"
              >
                {{ loading ? '登录中…' : '登录' }}
              </button>
            </form>

            <p class="text-center text-body-secondary mt-4 mb-0">
              还没有账号？
              <RouterLink to="/register" class="text-decoration-none">
                创建账号
              </RouterLink>
            </p>
          </div>
        </section>
      </div>
    </div>
  </main>
</template>
