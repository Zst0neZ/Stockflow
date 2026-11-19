<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { sendAiMessage, deleteAiConversation } from '@/api/ai'
import { useAuthStore } from '@/stores/auth'
import AiInventoryDraft from '@/components/AiInventoryDraft.vue'

const input = ref('')
const messages = ref([])
const sending = ref(false)
const error = ref('')
const history = ref(null)
const conversationId = ref(null)
const resetting = ref(false)
const inventoryDraft = ref(null)
const draftLocked = ref(false)
const draftKey = ref(0)
const auth = useAuthStore()
let generation = 0
const canSend = computed(() => !sending.value && !resetting.value && !draftLocked.value && input.value.trim().length > 0 && input.value.length <= 2000)
const examples = ['【仓库名称】有哪些27寸显示器？', '给【仓库名称】入库【商品名称或SKU】20个，原因是采购到货。', '查询 SKU 【商品SKU】 的库存，请按仓库列出。']

async function scrollToBottom() {
  await nextTick()
  if (history.value) history.value.scrollTop = history.value.scrollHeight
}

async function send() {
  if (!canSend.value) return
  const message = input.value.trim()
  const requestGeneration = generation
  error.value = ''
  sending.value = true
  messages.value.push({ role: 'user', text: message })
  input.value = ''
  await scrollToBottom()
  if (requestGeneration !== generation) return
  try {
    const result = await sendAiMessage(message, conversationId.value)
    if (requestGeneration !== generation) return
    if (typeof result?.reply !== 'string' || !result.reply.trim()) {
      throw new Error('AI 未返回有效回答，请重试')
    }
    messages.value.push({ role: 'assistant', text: result.reply, inventoryLookups: result.inventoryLookups || [], inventorySearches: result.inventorySearches || [] })
    conversationId.value = result.conversationId
    inventoryDraft.value = result.inventoryDraft || null
  } catch (cause) {
    if (requestGeneration !== generation) return
    error.value = cause instanceof Error ? cause.message : '发送失败，请重试'
    input.value = message
  } finally {
    if (requestGeneration === generation) {
      sending.value = false
      await scrollToBottom()
    }
  }
}

function onKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    send()
  }
}

function resetLocal() {
  generation += 1
  messages.value = []
  error.value = ''
  input.value = ''
  conversationId.value = null
  sending.value = false
  resetting.value = false
  inventoryDraft.value = null
  draftLocked.value = false
  draftKey.value += 1
}

watch(() => auth.user?.id, resetLocal, { flush: 'sync' })

async function newConversation() {
  if (sending.value || resetting.value || draftLocked.value) return
  const requestGeneration = generation
  resetting.value = true
  try {
    if (conversationId.value) await deleteAiConversation(conversationId.value)
    if (requestGeneration === generation) resetLocal()
  } catch (cause) {
    if (requestGeneration === generation) error.value = cause instanceof Error ? cause.message : '新建对话失败，请重试'
  } finally {
    if (requestGeneration === generation) resetting.value = false
  }
}
</script>

<template>
  <main class="container py-4 py-lg-5 chat-page">
    <div class="d-flex align-items-center justify-content-between gap-3 mb-3">
      <div>
        <h1 class="h3 mb-1">AI Chat</h1>
        <p class="text-body-secondary mb-0">StockFlow 库存知识助手</p>
      </div>
      <button class="btn btn-outline-secondary btn-sm" :disabled="sending || resetting || draftLocked" @click="newConversation">
        {{ resetting ? '正在新建…' : '新建对话' }}
      </button>
    </div>
    <p class="small text-body-secondary">支持按商品名称、关键词、SKU 和仓库名称查询库存，也能用自然语言和上下文生成入库、出库、盘点草稿。请人工核对草稿，检查预览后点击确认才会执行。仅保留最近最多 5 轮上下文，闲置 30 分钟过期；刷新、离开页面或新建对话后重新开始。</p>

    <section class="card border-0 shadow-sm" aria-label="AI 聊天">
      <div ref="history" class="card-body chat-history" role="log" aria-label="聊天记录" aria-live="polite" :aria-busy="sending">
        <div v-if="!messages.length" class="text-center py-5">
          <h2 class="h5">说出商品和仓库，查询真实库存</h2>
          <p class="text-body-secondary">选择示例后，替换括号中的商品、仓库信息即可。名称、编码和连写数量都可以表达，生成后请核对真实记录。</p>
          <div class="d-flex flex-column align-items-center gap-2">
            <button v-for="example in examples" :key="example" class="btn btn-outline-primary btn-sm" @click="input = example">{{ example }}</button>
          </div>
        </div>
        <div v-for="(message, index) in messages" :key="index" class="d-flex mb-3" :class="message.role === 'user' ? 'justify-content-end' : 'justify-content-start'">
          <div class="chat-message rounded-3 p-3" :class="message.role === 'user' ? 'bg-primary text-white' : 'bg-body-tertiary'">
            <div class="small fw-semibold mb-1">{{ message.role === 'user' ? '你' : 'StockFlow AI' }}</div>
            <div class="message-text">{{ message.text }}</div>
            <section v-for="(lookup, lookupIndex) in [...(message.inventoryLookups || []), ...(message.inventorySearches || [])]" :key="lookupIndex" class="border rounded p-2 mt-3 bg-body text-body" aria-label="库存查询结果">
              <div class="small fw-semibold">数据库查询结果 · {{ lookup.sku || lookup.keyword || '全部商品' }}<span v-if="lookup.warehouseReference"> · {{ lookup.warehouseReference }}</span></div>
              <span v-if="lookup.status === 'APPROXIMATE_MATCH'" class="badge text-bg-warning my-1">近似结果，请核对规格</span>
              <p class="small mb-2">{{ lookup.message }}</p>
              <div v-for="choice in lookup.warehouseCandidates || []" :key="choice.code" class="small mb-1">仓库候选：{{ choice.code }} · {{ choice.name }}（{{ choice.enabled ? '启用' : '停用' }}）</div>
              <div v-if="lookup.inventory.content.length" class="table-responsive">
                <table class="table table-sm small mb-1">
                  <thead><tr><th>商品 / SKU</th><th>仓库</th><th>库存</th><th>安全库存</th><th>状态</th></tr></thead>
                  <tbody><tr v-for="row in lookup.inventory.content" :key="`${row.productId}-${row.warehouseId}`">
                    <td>{{ row.productName }}<br>{{ row.sku }}</td><td>{{ row.warehouseCode }} · {{ row.warehouseName }}</td>
                    <td>{{ row.quantity }} {{ row.unit }}</td><td>{{ row.safetyStock }} {{ row.unit }}</td><td>{{ row.lowStock ? '低库存' : '正常' }}</td>
                  </tr></tbody>
                </table>
              </div>
              <div class="small text-body-secondary">第 {{ lookup.inventory.page + 1 }} 页 · 共 {{ lookup.inventory.totalElements }} {{ lookup.sku ? '个启用仓库' : '条匹配记录' }} · 查询时间 {{ lookup.queriedAt }}</div>
              <p v-if="lookup.inventory.totalPages > lookup.inventory.page + 1" class="small mb-0 mt-1">还有更多结果，可以继续问“下一页”，沿用相同查询条件。</p>
            </section>
          </div>
        </div>
        <div v-if="sending" class="text-body-secondary small" role="status">
          <span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>AI 正在回答…
        </div>
      </div>
      <form class="card-footer bg-body p-3" @submit.prevent="send">
        <div v-if="error" class="alert alert-danger py-2" role="alert">{{ error }}</div>
        <label for="ai-message" class="form-label">你的问题</label>
        <textarea id="ai-message" v-model="input" class="form-control" rows="3" maxlength="2000" :disabled="sending || resetting" placeholder="例如：查询 DEMO-LAPTOP-14 的库存，然后追问哪些仓库低库存" aria-describedby="ai-input-help" @keydown="onKeydown"></textarea>
        <div class="d-flex justify-content-between align-items-center gap-3 mt-2">
          <span id="ai-input-help" class="small text-body-secondary">{{ input.length }}/2000 · Enter 发送，Shift + Enter 换行</span>
          <button class="btn btn-primary px-4" type="submit" :disabled="!canSend">{{ sending ? '发送中…' : '发送' }}</button>
        </div>
      </form>
    </section>
    <AiInventoryDraft :key="draftKey" :draft="inventoryDraft" :disabled="sending || resetting" @locked="draftLocked = $event" />
  </main>
</template>

<style scoped>
.chat-page { max-width: 960px; }
.chat-history { height: 52vh; min-height: 300px; overflow-y: auto; }
.chat-message { max-width: 88%; min-width: 100px; }
.message-text { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
