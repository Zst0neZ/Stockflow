import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { request } from '@/api/request'
import AdminDashboardView from '@/views/AdminDashboardView.vue'

vi.mock('@/api/request', () => ({ request: vi.fn() }))

const users = [
  { id: '10', username: 'admin_local', displayName: '管理员', enabled: true, roles: ['admin'] },
  { id: '7', username: 'viewer_test', displayName: '测试用户', enabled: true, roles: ['viewer'] },
]

describe('Admin Dashboard', () => {
  beforeEach(() => {
    request.mockReset()
    setActivePinia(createPinia())
    useAuthStore().setSession('admin-token', { ...users[0] })
  })

  async function render() {
    const wrapper = mount(AdminDashboardView, {
      global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } },
    })
    await flushPromises()
    return wrapper
  }

  it('loads users and prevents editing the current admin', async () => {
    request.mockResolvedValueOnce(structuredClone(users))
    const wrapper = await render()
    expect(request).toHaveBeenCalledWith('/users')
    expect(wrapper.text()).toContain('viewer_test')
    expect(wrapper.get('[data-test="edit-10"]').attributes('disabled')).toBeDefined()
    expect(wrapper.get('[data-test="edit-7"]').attributes('disabled')).toBeUndefined()
  })

  it('confirms a role change, sends it and shows the returned roles', async () => {
    request.mockResolvedValueOnce(structuredClone(users))
    request.mockResolvedValueOnce({ ...users[1], roles: ['admin', 'viewer'] })
    const wrapper = await render()
    await wrapper.get('[data-test="edit-7"]').trigger('click')
    await wrapper.get('#role-admin').setValue(true)
    await wrapper.get('form').trigger('submit')
    expect(request).toHaveBeenCalledTimes(1)
    await wrapper.get('[data-test="confirm-save"]').trigger('click')
    await flushPromises()
    expect(request).toHaveBeenLastCalledWith('/users/7/roles', {
      method: 'PUT',
      body: { roles: ['viewer', 'admin'] },
    })
    expect(wrapper.find('[role="status"].alert-success').text()).toContain('需要重新登录')
    expect(wrapper.get('[data-test="review-roles"]').attributes('disabled')).toBeDefined()
  })

  it('does not submit an empty role selection', async () => {
    request.mockResolvedValueOnce(structuredClone(users))
    const wrapper = await render()
    await wrapper.get('[data-test="edit-7"]').trigger('click')
    await wrapper.get('#role-viewer').setValue(false)
    await wrapper.get('form').trigger('submit')
    expect(wrapper.get('[role="alert"]').text()).toContain('至少选择一个角色')
    expect(request).toHaveBeenCalledTimes(1)
  })

  it('shows backend rejection without pretending the update succeeded', async () => {
    request.mockResolvedValueOnce(structuredClone(users))
    request.mockRejectedValueOnce(new Error('不能移除最后一个启用管理员的角色'))
    const wrapper = await render()
    await wrapper.get('[data-test="edit-7"]').trigger('click')
    await wrapper.get('#role-operator').setValue(true)
    await wrapper.get('form').trigger('submit')
    await wrapper.get('[data-test="confirm-save"]').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="alert"]').text()).toContain('不能移除最后一个启用管理员')
    expect(wrapper.find('.alert-success').exists()).toBe(false)
  })

  it('supports search and load errors', async () => {
    request.mockResolvedValueOnce(structuredClone(users))
    const wrapper = await render()
    await wrapper.get('#user-search').setValue('does-not-exist')
    expect(wrapper.text()).toContain('没有匹配的用户')
    wrapper.unmount()
    request.mockRejectedValueOnce(new Error('没有权限执行此操作'))
    const failed = await render()
    expect(failed.get('[role="alert"]').text()).toBe('没有权限执行此操作')
  })
})
