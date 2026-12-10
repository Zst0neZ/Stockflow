import { expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { productApi } from '@/api/catalog'
import ProductManagementView from '@/views/ProductManagementView.vue'

vi.mock('@/api/catalog', () => ({ productApi: { list: vi.fn() } }))

it('refreshes the current product page using its page number', async () => {
  setActivePinia(createPinia())
  productApi.list.mockImplementation(async ({ page }) => ({
    content: [], page, totalPages: 2, totalElements: 25,
  }))
  const wrapper = mount(ProductManagementView)
  await flushPromises()

  await wrapper.findAll('button').find((button) => button.text() === '下一页').trigger('click')
  await flushPromises()
  await wrapper.findAll('button').find((button) => button.text() === '刷新').trigger('click')
  await flushPromises()

  expect(productApi.list).toHaveBeenLastCalledWith({ keyword: '', enabled: '', page: 1, size: 20 })
})
