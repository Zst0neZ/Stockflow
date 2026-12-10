<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { inventoryApi } from '@/api/catalog'
import {
  inventoryExecutionPayload, isInventoryExecutionRejection, isStaleInventoryPreview,
  matchesInventoryPreview, MAX_INVENTORY_BATCH_SIZE,
} from '@/api/inventoryBatch'
import { useAuthStore } from '@/stores/auth'

const props = defineProps({ draft: { type: Object, default: null }, disabled: Boolean })
const emit = defineEmits(['locked'])
const auth = useAuthStore()
const items = ref([])
const unresolved = ref([])
const preview = ref(null)
const busy = ref(false)
const pendingExecution = ref(null)
const error = ref('')
const success = ref('')
let generation = 0
const labels = { STOCK_IN: '入库', STOCK_OUT: '出库', ADJUSTMENT: '盘点调整' }
const executionPayload = computed(() => pendingExecution.value ?? inventoryExecutionPayload(payload(), preview.value))
const canConfirm = computed(() => auth.isOperator && !props.disabled && !busy.value && executionPayload.value !== null)
onBeforeUnmount(() => { generation += 1 })

watch(() => props.draft, (draft) => {
  if (!draft) return
  unresolved.value = draft.unresolvedItems || []
  success.value = ''
  if (unresolved.value.length || pendingExecution.value) return
  if (items.value.length + draft.items.length > MAX_INVENTORY_BATCH_SIZE) {
    error.value = `待确认列表最多 ${MAX_INVENTORY_BATCH_SIZE} 条，请先处理已有草稿`
    return
  }
  for (const item of draft.items) {
    const operation = { ...item.operation, requestId: crypto.randomUUID() }
    delete operation.expectedInventoryVersion
    items.value.push({ ...item, operation })
  }
  invalidate()
}, { immediate: true })

watch(() => auth.user?.id, () => {
  generation += 1
  items.value = []; unresolved.value = []; preview.value = null
  busy.value = false; pendingExecution.value = null; error.value = ''; success.value = ''
  emit('locked', false)
}, { flush: 'sync' })

function invalidate() { preview.value = null; error.value = '' }
function edit() {
  invalidate()
}
function remove(index) {
  if (props.disabled || busy.value || pendingExecution.value) return
  items.value.splice(index, 1)
  invalidate()
}
function payload() {
  return items.value.map((item) => ({ ...item.operation }))
}
async function check() {
  if (props.disabled || busy.value || pendingExecution.value || !items.value.length) return
  const requestGeneration = generation
  busy.value = true; error.value = ''; preview.value = null
  emit('locked', true)
  try {
    const result = await inventoryApi.previewBatch(payload())
    if (requestGeneration !== generation) return
    if (!matchesInventoryPreview(payload(), result)) {
      throw new Error('库存预览与当前草稿不匹配，请重新预览')
    }
    preview.value = result
    if (result.valid && !executionPayload.value) error.value = '库存预览结果不完整，请重新预览'
  } catch (cause) {
    if (requestGeneration === generation) error.value = cause?.message || '预览失败'
  } finally {
    if (requestGeneration === generation) { busy.value = false; emit('locked', false) }
  }
}
async function confirm() {
  if (!canConfirm.value) return
  const requestGeneration = generation
  const retrying = pendingExecution.value !== null
  pendingExecution.value = executionPayload.value
  busy.value = true; error.value = ''
  emit('locked', true)
  try {
    const result = await inventoryApi.operateBatch(pendingExecution.value)
    if (requestGeneration !== generation) return
    if (!Array.isArray(result?.transactions) || result.transactions.length !== pendingExecution.value.length) {
      throw new Error('执行结果不完整，请核对流水或重试')
    }
    success.value = `已确认执行 ${result.transactions.length} 条库存操作，可到库存流水查看。`
    items.value = []; preview.value = null; pendingExecution.value = null
  } catch (cause) {
    if (requestGeneration !== generation) return
    const stale = isStaleInventoryPreview(cause)
    const message = cause?.message || '执行失败'
    if (stale || (!retrying && isInventoryExecutionRejection(cause))) {
      pendingExecution.value = null
      preview.value = null
      error.value = stale ? '库存已变化，请重新预览后再确认。' : message
    } else {
      error.value = `${message}。草稿及请求编号已保留，重试相同操作不会重复入账。`
    }
  } finally {
    if (requestGeneration === generation) { busy.value = false; emit('locked', pendingExecution.value !== null) }
  }
}
function discard() {
  if (busy.value) return
  items.value = []; preview.value = null; pendingExecution.value = null; error.value = ''
  emit('locked', false)
}
</script>

<template>
  <section v-if="items.length || unresolved.length || success" class="card border-primary mt-3" aria-label="AI 库存操作草稿">
    <div class="card-body">
      <h2 class="h5">待确认库存操作（{{ items.length }}）</h2>
      <p class="small text-body-secondary">草稿尚未执行。可编辑类型、数量、原因和备注，或删除操作；修改后需重新预览。盘点数量为最终实际库存。刷新或离开页面会丢失本地草稿。</p>
      <div v-if="unresolved.length" class="alert alert-warning" role="alert">
        <p class="mb-1">本轮建议有待补充信息，整轮未加入草稿，请补充缺失信息或选择对应记录：</p>
        <div v-for="item in unresolved" :key="item">{{ item }}</div>
      </div>
      <div v-if="success" class="alert alert-success" role="status">{{ success }}</div>
      <div v-if="error" class="alert alert-danger" role="alert">{{ error }}</div>
      <p v-if="items.length && !auth.isOperator" class="text-body-secondary">当前账号可查看建议；执行需要 operator 角色。</p>
      <div v-for="(item, index) in items" :key="item.operation.requestId" class="border rounded p-3 mb-2">
        <div class="d-flex justify-content-between gap-2 mb-2">
          <strong>{{ item.sku }} · {{ item.productName }} / {{ item.warehouseCode }} · {{ item.warehouseName }}</strong>
          <button class="btn btn-sm btn-outline-danger" :disabled="disabled || busy || !!pendingExecution" @click="remove(index)">删除</button>
        </div>
        <fieldset :disabled="disabled || busy || !!pendingExecution || !auth.isOperator" class="row g-2">
          <label class="col-sm-3">类型<select v-model="item.operation.type" class="form-select form-select-sm" @change="edit"><option v-for="(label, type) in labels" :key="type" :value="type">{{ label }}</option></select></label>
          <label class="col-sm-3">{{ item.operation.type === 'ADJUSTMENT' ? '实际库存' : '变更数量' }}（{{ item.unit }}）<input v-model="item.operation.quantity" type="number" min="0" step="0.001" class="form-control form-control-sm" @input="edit"></label>
          <label class="col-sm-6">原因<input v-model="item.operation.reason" maxlength="200" class="form-control form-control-sm" @input="edit"></label>
          <label class="col-12">备注<input v-model="item.operation.note" maxlength="500" class="form-control form-control-sm" @input="edit"></label>
        </fieldset>
        <div v-if="preview?.operations[index]" class="small mt-2" :class="preview.operations[index].valid ? 'text-success' : 'text-danger'">
          {{ preview.operations[index].valid ? `库存变化：${preview.operations[index].beforeQuantity} → ${preview.operations[index].projectedAfterQuantity} ${item.unit}` : preview.operations[index].error }}
        </div>
      </div>
      <div v-if="items.length" class="d-flex gap-2 flex-wrap">
        <button v-if="!pendingExecution" class="btn btn-outline-primary" :disabled="disabled || busy" @click="check">检查并预览</button>
        <button class="btn btn-success" :disabled="!canConfirm" @click="confirm">{{ busy ? '处理中…' : pendingExecution ? '重试原批次' : `确认执行 ${items.length} 条操作` }}</button>
        <button v-if="pendingExecution" class="btn btn-outline-secondary" :disabled="busy" @click="discard">已核对库存流水，放弃本地草稿</button>
      </div>
      <p v-if="pendingExecution" class="small text-body-secondary mt-2 mb-0">请求已提交，结果未确认前保留原批次。请重试，或先核对库存流水再放弃草稿。</p>
    </div>
  </section>
</template>
