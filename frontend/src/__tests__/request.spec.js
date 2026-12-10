import { beforeEach, afterEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { request } from '@/api/request'

const { replace } = vi.hoisted(() => ({ replace: vi.fn() }))
vi.mock('@/router', () => ({ default: { replace } }))

describe('request', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    replace.mockReset()
    vi.stubGlobal('fetch', vi.fn())
  })

  afterEach(() => vi.unstubAllGlobals())

  it('sends JSON and omits the token for public requests', async () => {
    useAuthStore().setSession('existing-token', { id: '1' })
    fetch.mockResolvedValue(new Response('{"token":"new-token"}'))
    await expect(
      request('/auth/login', {
        method: 'POST',
        requiresAuth: false,
        body: { username: 'stone' },
      }),
    ).resolves.toEqual({ token: 'new-token' })
    expect(fetch).toHaveBeenCalledWith('/api/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{"username":"stone"}',
    })
  })

  it('attaches the token and accepts an empty successful response', async () => {
    useAuthStore().setSession('valid-token', { id: '1' })
    fetch.mockResolvedValue(new Response(null, { status: 204 }))
    await expect(request('/products/1', { method: 'DELETE' })).resolves.toBeNull()
    expect(fetch.mock.calls[0][1].headers.Authorization).toBe('Bearer valid-token')
  })

  it('uses the backend message instead of translating status codes', async () => {
    fetch.mockResolvedValue(new Response('{"message":"账号已存在"}', { status: 409 }))
    await expect(request('/auth/register', { requiresAuth: false })).rejects.toThrow('账号已存在')
  })

  it('exposes the HTTP status and backend error code alongside the message', async () => {
    fetch.mockResolvedValue(new Response(
      '{"message":"库存已变化","code":"INVENTORY_PREVIEW_STALE"}', { status: 409 },
    ))
    await expect(request('/inventory/operations/batch', { method: 'POST' })).rejects.toMatchObject({
      message: '库存已变化',
      status: 409,
      code: 'INVENTORY_PREVIEW_STALE',
      hasApiMessage: true,
    })
  })

  it('does not clear the session for a public login failure', async () => {
    const auth = useAuthStore()
    auth.setSession('existing-token', { id: '1' })
    fetch.mockResolvedValue(new Response('{"message":"账号或密码错误"}', { status: 401 }))
    await expect(request('/auth/login', { requiresAuth: false })).rejects.toThrow('账号或密码错误')
    expect(auth.token).toBe('existing-token')
    expect(replace).not.toHaveBeenCalled()
  })

  it('clears an invalid session and redirects for a protected request', async () => {
    const auth = useAuthStore()
    auth.setSession('expired-token', { id: '1' })
    fetch.mockResolvedValue(new Response('{"message":"请重新登录"}', { status: 401 }))
    await expect(request('/auth/me')).rejects.toThrow('请重新登录')
    expect(auth.token).toBe('')
    expect(replace).toHaveBeenCalledWith({ name: 'login' })
  })

  it('does not clear a newer session when an old request fails', async () => {
    const auth = useAuthStore()
    auth.setSession('old-token', { id: '1' })
    fetch.mockImplementation(async () => {
      auth.setSession('new-token', { id: '1' })
      return new Response('{"message":"旧凭证无效"}', { status: 401 })
    })
    await expect(request('/auth/me')).rejects.toThrow('旧凭证无效')
    expect(auth.token).toBe('new-token')
    expect(replace).not.toHaveBeenCalled()
  })

  it('falls back safely for a non-JSON error response', async () => {
    fetch.mockResolvedValue(new Response('<html>Bad gateway</html>', { status: 502 }))
    await expect(request('/products')).rejects.toMatchObject({
      message: '请求失败，状态码：502',
      status: 502,
      hasApiMessage: false,
    })
  })
})
