import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import App from '../App.vue'

describe('App navigation', () => {
  async function render(roles) {
    const pinia = createPinia()
    setActivePinia(pinia)
    if (roles) useAuthStore().setSession('token', { id: '10', roles })
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/:pathMatch(.*)*', component: { template: '<p>Page</p>' } }],
    })
    await router.push('/home')
    await router.isReady()
    return mount(App, { global: { plugins: [pinia, router] } })
  }

  it('hides the admin link from viewers', async () => {
    const wrapper = await render(['viewer'])
    expect(wrapper.text()).toContain('StockFlow')
    expect(wrapper.find('a[href="/admin"]').exists()).toBe(false)
  })

  it('shows the dashboard entry for admins', async () => {
    const wrapper = await render(['admin'])
    expect(wrapper.find('a[href="/admin"]').text()).toBe('用户管理')
  })
})
