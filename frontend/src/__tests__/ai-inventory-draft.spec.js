import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { inventoryApi } from '@/api/catalog'
import AiInventoryDraft from '@/components/AiInventoryDraft.vue'

vi.mock('@/api/catalog', () => ({ inventoryApi: { previewBatch: vi.fn(), operateBatch: vi.fn() } }))
function draft(unresolvedItems = []) {
  return { items: [{ operation: { requestId: 'model-id', type: 'STOCK_IN', productId: 11, warehouseId: 22, quantity: 20, reason: '采购', note: null }, sku: 'SKU-1', productName: '电脑', unit: '台', warehouseCode: 'MEL-01', warehouseName: '墨尔本仓' }], unresolvedItems }
}
function button(wrapper, text) { return wrapper.findAll('button').find((item) => item.text().includes(text)) }
const validPreview = { valid: true, operations: [{ valid: true, beforeQuantity: 5, projectedAfterQuantity: 25 }] }

describe('AI inventory drafts', () => {
  beforeEach(() => {
    vi.resetAllMocks(); setActivePinia(createPinia())
    useAuthStore().setSession('token', { id: 1, roles: ['operator'] })
    inventoryApi.previewBatch.mockResolvedValue(validPreview)
    inventoryApi.operateBatch.mockResolvedValue({ transactions: [{ id: 1 }] })
  })

  it('requires preview and an explicit click, then prevents replay after success', async () => {
    const wrapper = mount(AiInventoryDraft, { props: { draft: draft() } })
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    expect(inventoryApi.operateBatch).not.toHaveBeenCalled()
    await button(wrapper, '检查并预览').trigger('click'); await flushPromises()
    expect(wrapper.text()).toContain('5 → 25')
    expect(inventoryApi.operateBatch).not.toHaveBeenCalled()
    await button(wrapper, '确认执行').trigger('click'); await flushPromises()
    expect(inventoryApi.operateBatch).toHaveBeenCalledTimes(1)
    expect(wrapper.text()).toContain('已确认执行 1 条')
    expect(button(wrapper, '确认执行')).toBeUndefined()
  })

  it('invalidates previews on edits and combines batches without reusing request ids', async () => {
    const wrapper = mount(AiInventoryDraft, { props: { draft: draft() } })
    await button(wrapper, '检查并预览').trigger('click'); await flushPromises()
    await wrapper.get('input[type="number"]').setValue('30')
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    await wrapper.setProps({ draft: draft() })
    expect(wrapper.text()).toContain('待确认库存操作（2）')
    await button(wrapper, '检查并预览').trigger('click'); await flushPromises()
    const payload = inventoryApi.previewBatch.mock.calls.at(-1)[0]
    expect(new Set(payload.map((item) => item.requestId)).size).toBe(2)
    expect(payload[0].requestId).not.toBe('model-id')
    expect(payload[0].quantity).toBe(30)
  })

  it('preserves identical requests and prevents duplicate clicks during an uncertain execution', async () => {
    let reject
    inventoryApi.operateBatch.mockReturnValueOnce(new Promise((resolve, fail) => { reject = fail }))
    const wrapper = mount(AiInventoryDraft, { props: { draft: draft() } })
    await button(wrapper, '检查并预览').trigger('click'); await flushPromises()
    await button(wrapper, '确认执行').trigger('click')
    await button(wrapper, '处理中').trigger('click')
    expect(inventoryApi.operateBatch).toHaveBeenCalledTimes(1)
    reject(new Error('网络中断')); await flushPromises()
    expect(wrapper.get('fieldset').element.disabled).toBe(true)
    await button(wrapper, '重试原批次').trigger('click'); await flushPromises()
    expect(inventoryApi.operateBatch.mock.calls[1][0]).toEqual(inventoryApi.operateBatch.mock.calls[0][0])
    expect(wrapper.text()).toContain('已确认执行')
  })

  it('blocks invalid previews, unresolved suggestions and viewers', async () => {
    const unresolved = mount(AiInventoryDraft, { props: { draft: draft(['仓库编码不明确']) } })
    expect(unresolved.text()).toContain('整轮未加入草稿')
    expect(button(unresolved, '确认执行')).toBeUndefined()
    inventoryApi.previewBatch.mockResolvedValue({ valid: false, operations: [{ valid: false, error: '库存不足' }] })
    const wrapper = mount(AiInventoryDraft, { props: { draft: draft() } })
    await button(wrapper, '检查并预览').trigger('click'); await flushPromises()
    expect(wrapper.text()).toContain('库存不足')
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    useAuthStore().user.roles = ['viewer']
    inventoryApi.previewBatch.mockResolvedValue(validPreview)
    await button(wrapper, '检查并预览').trigger('click'); await flushPromises()
    expect(button(wrapper, '确认执行').element.disabled).toBe(true)
    expect(inventoryApi.operateBatch).not.toHaveBeenCalled()
  })

  it('discards pending execution responses on account changes', async () => {
    let resolve
    inventoryApi.operateBatch.mockReturnValue(new Promise((done) => { resolve = done }))
    const wrapper = mount(AiInventoryDraft, { props: { draft: draft() } })
    await button(wrapper, '检查并预览').trigger('click'); await flushPromises()
    await button(wrapper, '确认执行').trigger('click')
    useAuthStore().setSession('other', { id: 2, roles: ['viewer'] })
    resolve({ transactions: [{ id: 1 }] }); await flushPromises()
    expect(wrapper.text()).not.toContain('已确认执行')
    expect(wrapper.find('section').exists()).toBe(false)
  })
})
