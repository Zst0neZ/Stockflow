import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import router from '@/router'
import { useAuthStore } from '@/stores/auth'

describe('admin route access', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('redirects anonymous users to login', async () => {
    await router.push('/admin')
    expect(router.currentRoute.value.name).toBe('login')
  })

  it('redirects viewers and operators to home', async () => {
    for (const role of ['viewer', 'operator']) {
      useAuthStore().setSession('token', { id: '7', roles: [role] })
      await router.push('/login')
      await router.push('/admin')
      expect(router.currentRoute.value.name).toBe('home')
    }
  })

  it('allows admin and multi-role users', async () => {
    for (const roles of [['admin'], ['admin', 'operator']]) {
      useAuthStore().setSession('token', { id: '10', roles })
      await router.push('/login')
      await router.push('/admin')
      expect(router.currentRoute.value.name).toBe('admin')
    }
  })
})
