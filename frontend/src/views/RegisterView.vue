<script setup>
import { ref } from 'vue'
import { RouterLink, useRouter} from 'vue-router'

const router = useRouter()
const username = ref('')
const displayName = ref('')
const password = ref('')
const showPassword = ref(false)


const loading = ref(false)
const errorMessage = ref('')

const apiBaseUrl = (
  import.meta.env.VITE_API_BASE_URL || '/api'
).replace(/\/$/, '')

async function register() {
  if (loading.value) return

  loading.value = true
  errorMessage.value = ''

  try {
    const response = await fetch(`${apiBaseUrl}/auth/register`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        username: username.value,
        password: password.value,
        displayName: displayName.value,
      }),
    })

    if (!response.ok) {
      if (response.status === 409) {
        throw new Error('账号已存在，请更换账号')
      }

      if (response.status === 400) {
        throw new Error('请检查账号、密码和显示名称是否符合要求')
      }

      throw new Error('注册失败，请稍后重试')
    }

    password.value = ''

    await router.push({
      name: 'login',
      query: { registered: '1' },
    })
  } catch (error) {
    errorMessage.value =
      error instanceof TypeError
        ? '无法连接服务器，请检查网络和后端服务'
        : error.message || '注册失败'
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
              <h1 class="h3 mt-2 mb-2">创建账号</h1>
              <p class="text-body-secondary mb-0">
                填写以下信息，开始使用 StockFlow。
              </p>
            </div>

            <form @submit.prevent="register">
              <div class="mb-3">
                <label for="register-username" class="form-label">
                  账号
                </label>
                <input
                  id="register-username"
                  v-model="username"
                  name="username"
                  type="text"
                  class="form-control form-control-lg"
                  placeholder="设置你的账号"
                  autocomplete="username"
                  minlength="4"
                  maxlength="16"
                  pattern="[a-zA-Z0-9_-]{4,16}"
                  aria-describedby="username-help"
                  required
                />
                <div id="username-help" class="form-text">
                  4～16 位，可使用字母、数字、下划线和短横线。
                </div>
              </div>

              <div class="mb-3">
                <label for="register-display-name" class="form-label">
                  显示名称
                </label>
                <input
                  id="register-display-name"
                  v-model="displayName"
                  name="displayName"
                  type="text"
                  class="form-control form-control-lg"
                  placeholder="请输入显示名称"
                  autocomplete="nickname"
                  maxlength="50"
                  required
                />
              </div>

              <div class="mb-3">
                <label for="register-password" class="form-label">
                  密码
                </label>

                <div class="input-group input-group-lg">
                  <input
                    id="register-password"
                    v-model="password"
                    name="password"
                    :type="showPassword ? 'text' : 'password'"
                    class="form-control"
                    placeholder="设置登录密码"
                    autocomplete="new-password"
                    minlength="8"
                    maxlength="20"
                    aria-describedby="password-help"
                    required
                  />
                  <button
                    type="button"
                    class="btn btn-outline-secondary"
                    :aria-pressed="showPassword"
                    aria-controls="register-password"
                    @click="showPassword = !showPassword"
                  >
                    {{ showPassword ? '隐藏' : '显示' }}
                  </button>
                </div>

                <div id="password-help" class="form-text">
                  密码长度为 8～20 个字符。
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
                {{ loading ? '注册中...' : '注册' }}
              </button>
            </form>

            <p class="text-center text-body-secondary mt-4 mb-0">
              已有账号？
              <RouterLink to="/login" class="text-decoration-none">
                去登录
              </RouterLink>
            </p>
          </div>
        </section>
      </div>
    </div>
  </main>
</template>
