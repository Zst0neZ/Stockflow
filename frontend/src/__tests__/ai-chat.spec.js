import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import AiChatView from '@/views/AiChatView.vue'
import { sendAiMessage, deleteAiConversation } from '@/api/ai'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'

vi.mock('@/api/ai', () => ({ sendAiMessage: vi.fn(), deleteAiConversation: vi.fn() }))

describe('AI Chat', () => {
  beforeEach(() => { vi.resetAllMocks(); setActivePinia(createPinia()) })

  it('does not call the API on load or when choosing an example', async () => {
    const wrapper = mount(AiChatView)
    await wrapper.findAll('button')[1].trigger('click')
    expect(wrapper.get('textarea').element.value).toContain('27寸显示器')
    expect(sendAiMessage).not.toHaveBeenCalled()
    await wrapper.get('textarea').setValue('   ')
    await wrapper.get('form').trigger('submit')
    expect(sendAiMessage).not.toHaveBeenCalled()
  })

  it('blocks duplicate sends and displays the answer as text', async () => {
    let resolve
    sendAiMessage.mockReturnValue(new Promise((done) => { resolve = done }))
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue(' 什么是安全库存？ ')
    await wrapper.get('form').trigger('submit')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(sendAiMessage).toHaveBeenCalledExactlyOnceWith('什么是安全库存？', null)
    expect(wrapper.get('textarea').element.disabled).toBe(true)
    resolve({ reply: '<script>alert(1)</script>' })
    await flushPromises()
    expect(wrapper.text()).toContain('<script>alert(1)</script>')
    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.get('textarea').element.disabled).toBe(false)
  })

  it('preserves the question for retry when the backend fails', async () => {
    sendAiMessage.mockRejectedValue(new Error('AI 尚未启用'))
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('什么是安全库存？')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.get('[role="alert"]').text()).toBe('AI 尚未启用')
    expect(wrapper.get('textarea').element.value).toBe('什么是安全库存？')
    expect(wrapper.get('button[type="submit"]').element.disabled).toBe(false)
  })

  it('renders database source rows independently from the model answer', async () => {
    sendAiMessage.mockResolvedValue({ reply: '查询完成', inventoryLookups: [{
      sku: 'SKU-1', status: 'FOUND', message: '按启用仓库查询', queriedAt: '2026-11-18T05:00:00Z',
      inventory: { page: 0, totalElements: 21, totalPages: 2, content: [{
        productId: 1, warehouseId: 1, sku: 'SKU-1', productName: '电脑',
        warehouseCode: 'MEL-01', warehouseName: '墨尔本仓', quantity: 0,
        safetyStock: 10, unit: '台', lowStock: true,
      }] },
    }] })
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('查询SKU-1库存')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.get('table').text()).toContain('MEL-01')
    expect(wrapper.get('table').text()).toContain('0 台')
    expect(wrapper.get('table').text()).toContain('低库存')
    expect(wrapper.text()).toContain('还有更多结果')
  })

  it('reuses the conversation and new conversation removes server context', async () => {
    sendAiMessage.mockResolvedValue({ reply: '已查询', inventoryLookups: [], conversationId: 'session-1' })
    deleteAiConversation.mockResolvedValue(null)
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('查询SKU-1库存')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    await wrapper.get('textarea').setValue('哪些仓库低库存？')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(sendAiMessage).toHaveBeenNthCalledWith(2, '哪些仓库低库存？', 'session-1')
    await wrapper.findAll('button').find((button) => button.text() === '新建对话').trigger('click')
    await flushPromises()
    expect(deleteAiConversation).toHaveBeenCalledWith('session-1')
    expect(wrapper.text()).not.toContain('已查询')
    await wrapper.get('textarea').setValue('新的问题')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(sendAiMessage).toHaveBeenLastCalledWith('新的问题', null)
  })

  it('keeps the existing conversation if deletion fails', async () => {
    sendAiMessage.mockResolvedValue({ reply: '回答', conversationId: 'session-1' })
    deleteAiConversation.mockRejectedValue(new Error('无法连接服务器'))
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('问题')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    await wrapper.findAll('button').find((button) => button.text() === '新建对话').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="alert"]').text()).toContain('无法连接服务器')
    expect(wrapper.text()).toContain('回答')
    await wrapper.get('textarea').setValue('继续')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(sendAiMessage).toHaveBeenLastCalledWith('继续', 'session-1')
  })

  it('displays structured proposals as unexecuted editable drafts', async () => {
    useAuthStore().setSession('token', { id: 1, roles: ['operator'] })
    sendAiMessage.mockResolvedValue({ reply: '草稿已生成，尚未执行', conversationId: 'session-1', inventoryDraft: {
      items: [{ operation: { type: 'STOCK_IN', productId: 1, warehouseId: 2, quantity: 20, reason: '采购', note: null },
        sku: 'SKU-1', productName: '电脑', unit: '台', warehouseCode: 'MEL-01', warehouseName: '墨尔本仓' }], unresolvedItems: [],
    } })
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('SKU-1 MEL-01入库20台')
    await wrapper.get('form').trigger('submit'); await flushPromises()
    expect(wrapper.get('[aria-label="AI 库存操作草稿"]').text()).toContain('SKU-1')
    expect(wrapper.findAll('button').find((button) => button.text().includes('确认执行')).element.disabled).toBe(true)
    expect(wrapper.get('input[type="number"]').element.value).toBe('20')
  })

  it('discards a pending response after switching accounts', async () => {
    const auth = useAuthStore()
    auth.setSession('token-1', { id: '1', roles: ['viewer'] })
    let resolve
    sendAiMessage.mockReturnValue(new Promise((done) => { resolve = done }))
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('用户1的问题')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    auth.setSession('token-2', { id: '2', roles: ['viewer'] })
    await flushPromises()
    resolve({ reply: '用户1的秘密回答', conversationId: 'session-1' })
    await flushPromises()
    expect(wrapper.text()).not.toContain('用户1的秘密回答')
    expect(wrapper.text()).not.toContain('用户1的问题')
    expect(wrapper.get('textarea').element.disabled).toBe(false)
  })

  it('displays keyword search results and warehouse choices from the backend', async () => {
    sendAiMessage.mockResolvedValue({ reply: '已搜索', inventorySearches: [{
      keyword: '27寸 显示器', warehouseReference: '墨尔本中心仓库', status: 'FOUND', message: '查询完成',
      queriedAt: '2026-11-19T00:00:00Z', warehouseCandidates: [],
      inventory: { page: 0, totalElements: 1, totalPages: 1, content: [{ productId: 1, warehouseId: 2,
        sku: 'DEMO-MONITOR-27', productName: '27 英寸显示器', warehouseCode: 'DEMO-MEL', warehouseName: '墨尔本中心仓',
        quantity: 8, safetyStock: 6, unit: '台', lowStock: false }] },
    }] })
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('墨尔本中心仓库，都有什么27寸显示器')
    await wrapper.get('form').trigger('submit'); await flushPromises()
    expect(wrapper.get('table').text()).toContain('DEMO-MONITOR-27')
    expect(wrapper.get('table').text()).toContain('8 台')
    expect(wrapper.text()).toContain('1 条匹配记录')
    sendAiMessage.mockResolvedValue({ reply: '请选择仓库', inventorySearches: [{ keyword: '显示器', message: '多个仓库',
      inventory: { page: 0, totalElements: 0, totalPages: 0, content: [] },
      warehouseCandidates: [{ code: 'MEL-1', name: '中心仓', enabled: true }, { code: 'MEL-2', name: '备用仓', enabled: false }],
    }] })
    await wrapper.get('textarea').setValue('墨尔本有什么显示器')
    await wrapper.get('form').trigger('submit'); await flushPromises()
    expect(wrapper.text()).toContain('MEL-1 · 中心仓（启用）')
    expect(wrapper.text()).toContain('MEL-2 · 备用仓（停用）')
  })

  it('marks approximate results instead of presenting them as an exact match', async () => {
    sendAiMessage.mockResolvedValue({ reply: '找到近似商品', inventorySearches: [{ keyword: '28寸 显示器', status: 'APPROXIMATE_MATCH',
      message: '未命中全部关键词，不代表完全符合原条件', inventory: { page: 0, totalElements: 1, totalPages: 1,
        content: [{ productId: 1, warehouseId: 2, sku: 'MONITOR-27', productName: '27 英寸显示器', quantity: 20, unit: '台' }] },
    }] })
    const wrapper = mount(AiChatView)
    await wrapper.get('textarea').setValue('有28寸显示器吗')
    await wrapper.get('form').trigger('submit'); await flushPromises()
    expect(wrapper.get('.badge').text()).toBe('近似结果，请核对规格')
    expect(wrapper.get('table').text()).toContain('27 英寸显示器')
  })
})
