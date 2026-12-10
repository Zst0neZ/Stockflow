import { useAuthStore } from '@/stores/auth'

const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '')

export async function request(path, options = {}) {
  const authStore = useAuthStore()

  const { method = 'GET', body, requiresAuth = true } = options

  const headers = {}

  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  const requestToken = requiresAuth ? authStore.token : ''
  if (requestToken) {
    headers.Authorization = `Bearer ${requestToken}`
  }
  let response
  try {
    response = await fetch(`${apiBaseUrl}${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    })
  } catch {
    throw new Error('无法连接服务器，请检查网络和后端服务')
  }

  const text = await response.text()
  let data = null

  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      if (response.ok) {
        throw new Error('服务器返回的数据格式不正确')
      }
    }
  }

  if (!response.ok) {
    // 旧请求的 401 不应清除用户后来重新登录获得的新 Token。
    if (response.status === 401 && requiresAuth && authStore.token === requestToken) {
      authStore.logout()

      // 在需要时加载 Router，避免与页面导入产生循环依赖
      const { default: router } = await import('@/router')
      await router.replace({ name: 'login' })
    }

    const apiMessage =
      typeof data?.message === 'string' && data.message.trim()
        ? data.message
        : null

    const error = new Error(apiMessage ?? `请求失败，状态码：${response.status}`)
    error.status = response.status
    error.hasApiMessage = apiMessage !== null
    if (typeof data?.code === 'string') error.code = data.code
    throw error
  }

  return data
}
