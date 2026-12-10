import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { inventoryApi, productApi, warehouseApi } from '@/api/catalog'
import InventoryManagementView from '@/views/InventoryManagementView.vue'

vi.mock('@/api/catalog', () => ({
  inventoryApi: { list: vi.fn(), previewBatch: vi.fn(), operateBatch: vi.fn() },
  productApi: { list: vi.fn() },
  warehouseApi: { list: vi.fn() },
}))

function button(wrapper, text) {
  return wrapper.findAll('button').find((item) => item.text().includes(text))
}

function preview(operations, version = 4) {
  return {
    valid: true,
    operations: operations.map(({ requestId }) => ({
      requestId, valid: true, beforeQuantity: 5, projectedAfterQuantity: 10, inventoryVersion: version,
    })),
  }
}

async function openOperations() {
  const wrapper = mount(InventoryManagementView)
  await flushPromises()
  await button(wrapper, '库存操作').trigger('click')
  await wrapper.get('#operation-product').setValue('11')
  await wrapper.get('#operation-warehouse').setValue('22')
  return wrapper
}

async function addOperation(wrapper, { type = 'STOCK_IN', quantity = '5' } = {}) {
  await wrapper.get('#operation-type').setValue(type)
  await wrapper.get('#operation-quantity').setValue(quantity)
  await wrapper.get('#operation-reason').setValue('库存调整测试')
  await wrapper.get('form').trigger('submit')
}

describe('manual inventory operations', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    setActivePinia(createPinia())
    useAuthStore().setSession('token', { id: '1', roles: ['operator'] })
    productApi.list.mockResolvedValue({ content: [{ id: 11, sku: 'SKU-1', name: '显示器', unit: '台' }] })
    warehouseApi.list.mockResolvedValue({ content: [{ id: 22, code: 'WH-1', name: '一号仓' }] })
    inventoryApi.list.mockResolvedValue({ content: [], page: 0, totalPages: 0, totalElements: 0 })
    inventoryApi.previewBatch.mockImplementation(async (operations) => preview(operations))
    inventoryApi.operateBatch.mockImplementation(async (operations) => ({
      transactions: operations.map(({ requestId }) => ({ requestId })),
    }))
  })

  it('requires a fresh complete preview after adding or removing a draft', async () => {
    const wrapper = await openOperations()
    await addOperation(wrapper)
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    expect(button(wrapper, '确认执行').element.disabled).toBe(false)

    await addOperation(wrapper, { quantity: '7' })
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    await button(wrapper, '确认执行').trigger('click')
    expect(inventoryApi.operateBatch).not.toHaveBeenCalled()
    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    expect(button(wrapper, '确认执行 2 条').element.disabled).toBe(false)

    await button(wrapper, '删除').trigger('click')
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    await button(wrapper, '确认执行').trigger('click')
    await flushPromises()
    const [reviewed] = inventoryApi.previewBatch.mock.calls.at(-1)
    expect(reviewed).toHaveLength(1)
    expect(reviewed[0].quantity).toBe(7)
    expect(inventoryApi.operateBatch).toHaveBeenCalledExactlyOnceWith(reviewed)
  })

  it('loses confirmation eligibility when refreshing the preview fails', async () => {
    const wrapper = await openOperations()
    await addOperation(wrapper)
    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    expect(button(wrapper, '确认执行').element.disabled).toBe(false)

    inventoryApi.previewBatch.mockRejectedValueOnce(new Error('网络中断'))
    await button(wrapper, '重新验证并预览').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('网络中断')
    expect(wrapper.text()).not.toContain('5 → 10')
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    expect(inventoryApi.operateBatch).not.toHaveBeenCalled()
  })

  it('does not confirm a preview for different request ids or a missing adjustment version', async () => {
    const wrapper = await openOperations()
    await addOperation(wrapper, { type: 'ADJUSTMENT' })
    inventoryApi.previewBatch
      .mockResolvedValueOnce(preview([{ requestId: 'another-operation' }]))
      .mockImplementationOnce(async (operations) => preview(operations, null))

    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('库存预览与当前草稿不匹配')
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)

    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('库存预览结果不完整')
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    expect(inventoryApi.operateBatch).not.toHaveBeenCalled()
  })

  it('locks the original payload, including the version, when execution has an uncertain result', async () => {
    const wrapper = await openOperations()
    await addOperation(wrapper, { type: 'ADJUSTMENT' })
    await addOperation(wrapper)
    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    inventoryApi.operateBatch
      .mockRejectedValueOnce(new Error('网络中断'))
      .mockRejectedValueOnce(Object.assign(new Error('没有权限执行此操作'), {
        status: 403, hasApiMessage: true,
      }))

    await button(wrapper, '确认执行').trigger('click')
    await flushPromises()
    expect(wrapper.get('fieldset').element.disabled).toBe(true)
    expect(button(wrapper, '删除').element.disabled).toBe(true)
    expect(button(wrapper, '检查全部操作')).toBeUndefined()
    expect(wrapper.text()).toContain('草稿及请求编号已保留')
    const [submitted] = inventoryApi.operateBatch.mock.calls[0]
    const [reviewed] = inventoryApi.previewBatch.mock.calls[0]
    expect(submitted).toEqual([{ ...reviewed[0], expectedInventoryVersion: 4 }, reviewed[1]])

    await button(wrapper, '重试原批次').trigger('click')
    await flushPromises()
    expect(inventoryApi.operateBatch).toHaveBeenNthCalledWith(2, submitted)
    expect(wrapper.get('fieldset').element.disabled).toBe(true)
    expect(button(wrapper, '重试原批次').element.disabled).toBe(false)

    await button(wrapper, '重试原批次').trigger('click')
    await flushPromises()
    expect(inventoryApi.operateBatch).toHaveBeenNthCalledWith(3, submitted)
    expect(wrapper.text()).toContain('已完成 2 条库存操作')
  })

  it('unlocks editing after an explicit business rejection on the first submission', async () => {
    const wrapper = await openOperations()
    await addOperation(wrapper, { type: 'STOCK_OUT' })
    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    inventoryApi.operateBatch.mockRejectedValueOnce(Object.assign(new Error('库存不足，当前库存为 0'), {
      status: 409, hasApiMessage: true,
    }))

    await button(wrapper, '确认执行').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('库存不足，当前库存为 0')
    expect(wrapper.get('fieldset').element.disabled).toBe(false)
    expect(button(wrapper, '删除').element.disabled).toBe(false)
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
  })

  it('keeps the draft and requires a new preview and confirm after a stale rejection', async () => {
    const wrapper = await openOperations()
    await addOperation(wrapper, { type: 'ADJUSTMENT' })
    inventoryApi.previewBatch
      .mockImplementationOnce(async (operations) => preview(operations, -1))
      .mockImplementationOnce(async (operations) => preview(operations, 0))
    inventoryApi.operateBatch.mockRejectedValueOnce(Object.assign(new Error('库存已变化'), {
      status: 409, code: 'INVENTORY_PREVIEW_STALE',
    }))

    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    await button(wrapper, '确认执行').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('库存已变化，请重新预览后再确认')
    expect(wrapper.get('fieldset').element.disabled).toBe(false)
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    expect(button(wrapper, '重试原批次')).toBeUndefined()

    await button(wrapper, '检查全部操作').trigger('click')
    await flushPromises()
    expect(inventoryApi.operateBatch).toHaveBeenCalledTimes(1)
    await button(wrapper, '确认执行').trigger('click')
    await flushPromises()
    const [first, second] = inventoryApi.operateBatch.mock.calls.map(([operations]) => operations[0])
    expect(first.expectedInventoryVersion).toBe(-1)
    expect(second).toEqual({ ...first, expectedInventoryVersion: 0 })
  })
})
