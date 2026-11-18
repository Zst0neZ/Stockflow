<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { inventoryApi, productApi, warehouseApi } from '@/api/catalog'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const activeTab = ref('stock')
const inventory = ref([])
const transactions = ref([])
const products = ref([])
const warehouses = ref([])
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref('')
const successMessage = ref('')
const filters = reactive({ keyword: '', warehouseId: '', lowStock: '' })
const transactionFilters = reactive({ type: '', productId: '', warehouseId: '', fromDate: '', toDate: '' })
const operation = reactive({ type: 'STOCK_IN', productId: '', warehouseId: '', quantity: '', reason: '', note: '' })
const inventoryPage = reactive({ page: 0, totalPages: 0, totalElements: 0 })
const transactionPage = reactive({ page: 0, totalPages: 0, totalElements: 0 })
const draftOperations = ref([])
const previewOperations = ref([])
const reviewing = ref(false)
const canWrite = computed(() => auth.isOperator)
const selectedProduct = computed(() => products.value.find((item) => String(item.id) === String(operation.productId)))
const selectedWarehouse = computed(() => warehouses.value.find((item) => String(item.id) === String(operation.warehouseId)))
const operationLabel = computed(() => ({ STOCK_IN: '入库', STOCK_OUT: '出库', ADJUSTMENT: '盘点调整' })[operation.type])

function content(result, label) {
  if (Array.isArray(result)) return result
  if (Array.isArray(result?.content)) return result.content
  throw new Error(`服务器返回的${label}格式不正确`)
}

async function loadOptions() {
  const [productResult, warehouseResult] = await Promise.all([productApi.list({ enabled: true, size: 100 }), warehouseApi.list({ enabled: true, size: 100 })])
  products.value = content(productResult, '商品列表')
  warehouses.value = content(warehouseResult, '仓库列表')
}

async function loadInventory(targetPage = inventoryPage.page) {
  loading.value = true; errorMessage.value = ''
  try {
    const result = await inventoryApi.list({ ...filters, page: targetPage, size: 20 })
    inventory.value = content(result, '库存列表')
    Object.assign(inventoryPage, { page: result.page, totalPages: result.totalPages, totalElements: result.totalElements })
  }
  catch (error) { errorMessage.value = error instanceof Error ? error.message : '加载库存失败' }
  finally { loading.value = false }
}

async function loadTransactions(targetPage = transactionPage.page) {
  loading.value = true; errorMessage.value = ''
  try {
    const result = await inventoryApi.transactions({ type: transactionFilters.type,
      productId: transactionFilters.productId, warehouseId: transactionFilters.warehouseId,
      from: startOfDay(transactionFilters.fromDate), to: dayAfter(transactionFilters.toDate),
      page: targetPage, size: 20 })
    transactions.value = content(result, '库存流水')
    Object.assign(transactionPage, { page: result.page, totalPages: result.totalPages,
      totalElements: result.totalElements })
  }
  catch (error) { errorMessage.value = error instanceof Error ? error.message : '加载库存流水失败' }
  finally { loading.value = false }
}

async function switchTab(tab) {
  activeTab.value = tab
  errorMessage.value = ''; successMessage.value = ''
  if (tab === 'stock') await loadInventory()
  if (tab === 'history') await loadTransactions()
}

function validateOperation() {
  if (!canWrite.value || saving.value) return
  if (!operation.productId || !operation.warehouseId || Number(operation.quantity) < 0 || !operation.reason.trim()) {
    errorMessage.value = '请选择商品和仓库，填写有效数量及操作原因'
    return false
  }
  if (operation.type !== 'ADJUSTMENT' && Number(operation.quantity) <= 0) {
    errorMessage.value = '入库或出库数量必须大于 0'
    return false
  }
  return true
}

function addDraft() {
  if (!validateOperation()) return
  draftOperations.value.push({ type: operation.type, productId: Number(operation.productId),
    warehouseId: Number(operation.warehouseId), quantity: Number(operation.quantity),
    reason: operation.reason.trim(), note: operation.note.trim() || null, requestId: crypto.randomUUID() })
  Object.assign(operation, { quantity: '', reason: '', note: '' })
  successMessage.value = '操作已加入待确认列表，可继续添加更多操作'
  errorMessage.value = ''
}

function removeDraft(index) {
  draftOperations.value.splice(index, 1)
  previewOperations.value = []
  reviewing.value = false
}

async function previewDrafts() {
  if (!draftOperations.value.length || saving.value) return
  saving.value = true; errorMessage.value = ''; successMessage.value = ''
  try {
    const result = await inventoryApi.previewBatch(draftOperations.value)
    previewOperations.value = result.operations
    reviewing.value = true
    if (!result.valid) errorMessage.value = '部分操作未通过验证，请删除或修改后重新预览'
  } catch (error) { errorMessage.value = error instanceof Error ? error.message : '预览库存操作失败' }
  finally { saving.value = false }
}

async function confirmBatch() {
  if (!reviewing.value || previewOperations.value.some((item) => !item.valid) || saving.value) return
  saving.value = true; errorMessage.value = ''; successMessage.value = ''
  try {
    const result = await inventoryApi.operateBatch(draftOperations.value)
    successMessage.value = `已完成 ${result.transactions.length} 条库存操作，库存和流水已同步更新`
    draftOperations.value = []; previewOperations.value = []; reviewing.value = false
    await loadInventory()
  } catch (error) { errorMessage.value = error instanceof Error ? error.message : '批量库存操作失败' }
  finally { saving.value = false }
}

function typeName(type) { return ({ STOCK_IN: '入库', STOCK_OUT: '出库', ADJUSTMENT: '盘点调整' })[type] || type }
function formatTime(value) { return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value)) : '—' }
function startOfDay(value) { return value ? new Date(`${value}T00:00:00`).toISOString() : '' }
function dayAfter(value) { if (!value) return ''; const date = new Date(`${value}T00:00:00`); date.setDate(date.getDate() + 1); return date.toISOString() }
function productName(id) { return products.value.find((item) => String(item.id) === String(id))?.name || `商品 ${id}` }
function warehouseName(id) { return warehouses.value.find((item) => String(item.id) === String(id))?.name || `仓库 ${id}` }

onMounted(async () => {
  loading.value = true
  try { await Promise.all([loadOptions(), loadInventory()]) }
  catch (error) { errorMessage.value = error instanceof Error ? error.message : '初始化库存页面失败'; loading.value = false }
})
</script>

<template>
  <main class="container py-4 py-lg-5">
    <div class="mb-4"><p class="text-primary fw-semibold mb-1">INVENTORY</p><h1 class="h3 mb-1">库存管理</h1><p class="text-body-secondary mb-0">查询当前库存，通过受控操作改变数量，并保留完整库存流水。</p></div>
    <ul class="nav nav-tabs mb-4"><li v-for="tab in [{id:'stock',name:'当前库存'},{id:'operate',name:'库存操作'},{id:'history',name:'操作记录'}]" :key="tab.id" class="nav-item"><button class="nav-link" :class="{ active: activeTab === tab.id }" @click="switchTab(tab.id)">{{ tab.name }}</button></li></ul>
    <div v-if="errorMessage" class="alert alert-danger" role="alert">{{ errorMessage }}</div><div v-if="successMessage" class="alert alert-success" role="status">{{ successMessage }}</div>

    <section v-if="activeTab === 'stock'" class="card border-0 shadow-sm"><div class="card-body"><form class="row g-2 mb-3" @submit.prevent="loadInventory(0)"><div class="col-md-5"><label class="form-label" for="inventory-keyword">商品</label><input id="inventory-keyword" v-model="filters.keyword" class="form-control" placeholder="SKU 或名称" /></div><div class="col-md-3"><label class="form-label" for="inventory-warehouse">仓库</label><select id="inventory-warehouse" v-model="filters.warehouseId" class="form-select"><option value="">全部仓库</option><option v-for="warehouse in warehouses" :key="warehouse.id" :value="warehouse.id">{{ warehouse.name }}</option></select></div><div class="col-md-2"><label class="form-label" for="low-stock">库存状态</label><select id="low-stock" v-model="filters.lowStock" class="form-select"><option value="">全部</option><option value="true">仅低库存</option></select></div><div class="col-md-2 d-flex align-items-end"><button class="btn btn-primary w-100">查询</button></div></form><div class="table-responsive"><table class="table align-middle mb-0"><thead><tr><th>商品</th><th>仓库</th><th>数量</th><th>安全库存</th><th>状态</th><th>更新时间</th></tr></thead><tbody><tr v-for="item in inventory" :key="`${item.productId}-${item.warehouseId}`"><td><strong>{{ item.sku }}</strong><br><span class="text-body-secondary small">{{ item.productName }}</span></td><td>{{ item.warehouseName }}</td><td>{{ item.quantity }} {{ item.unit }}</td><td>{{ item.safetyStock }} {{ item.unit }}</td><td><span class="badge" :class="item.lowStock ? 'text-bg-warning' : 'text-bg-success'">{{ item.lowStock ? '低库存' : '正常' }}</span></td><td>{{ formatTime(item.updatedAt) }}</td></tr><tr v-if="!loading && !inventory.length"><td colspan="6" class="text-center text-body-secondary py-4">暂无匹配库存</td></tr></tbody></table></div><div class="d-flex justify-content-between align-items-center mt-3"><span class="small text-body-secondary">共 {{ inventoryPage.totalElements }} 条</span><div class="btn-group"><button class="btn btn-sm btn-outline-secondary" :disabled="inventoryPage.page === 0" @click="loadInventory(inventoryPage.page - 1)">上一页</button><span class="btn btn-sm btn-outline-secondary disabled">{{ inventoryPage.totalPages ? inventoryPage.page + 1 : 0 }} / {{ inventoryPage.totalPages }}</span><button class="btn btn-sm btn-outline-secondary" :disabled="inventoryPage.page + 1 >= inventoryPage.totalPages" @click="loadInventory(inventoryPage.page + 1)">下一页</button></div></div></div></section>

    <section v-else-if="activeTab === 'operate'" class="row g-4"><div class="col-12 col-xl-5"><div v-if="!canWrite" class="alert alert-info">当前账号只有查看权限；库存操作员可执行库存操作。</div><div class="card border-0 shadow-sm"><div class="card-body p-4"><h2 class="h5 mb-3">添加库存操作</h2><form @submit.prevent="addDraft"><fieldset :disabled="!canWrite || saving"><div class="row g-3"><div class="col-12"><label class="form-label">操作类型</label><select v-model="operation.type" class="form-select"><option value="STOCK_IN">入库</option><option value="STOCK_OUT">出库</option><option value="ADJUSTMENT">盘点调整</option></select></div><div class="col-12"><label class="form-label">商品</label><select v-model="operation.productId" class="form-select" required><option value="">请选择</option><option v-for="product in products" :key="product.id" :value="product.id">{{ product.sku }} · {{ product.name }}</option></select></div><div class="col-12"><label class="form-label">仓库</label><select v-model="operation.warehouseId" class="form-select" required><option value="">请选择</option><option v-for="warehouse in warehouses" :key="warehouse.id" :value="warehouse.id">{{ warehouse.code }} · {{ warehouse.name }}</option></select></div><div class="col-12"><label class="form-label">{{ operation.type === 'ADJUSTMENT' ? '盘点后的实际数量' : '变更数量' }}</label><div class="input-group"><input v-model.number="operation.quantity" type="number" min="0" step="0.001" class="form-control" required><span class="input-group-text">{{ selectedProduct?.unit || '单位' }}</span></div></div><div class="col-12"><label class="form-label">原因</label><input v-model="operation.reason" maxlength="200" class="form-control" required></div><div class="col-12"><label class="form-label">备注（可选）</label><textarea v-model="operation.note" maxlength="500" rows="2" class="form-control"></textarea></div></div><button class="btn btn-outline-primary w-100 mt-3">加入待确认列表</button></fieldset></form></div></div></div><div class="col-12 col-xl-7"><div class="card border-0 shadow-sm"><div class="card-body p-4"><div class="d-flex justify-content-between"><h2 class="h5">待确认操作（{{ draftOperations.length }}）</h2><button v-if="draftOperations.length" class="btn btn-sm btn-outline-primary" :disabled="saving" @click="previewDrafts">重新验证并预览</button></div><p v-if="!draftOperations.length" class="text-body-secondary">可以连续添加多条操作；确认时由后端重新检查库存并在同一个事务中执行。</p><div v-for="(item, index) in draftOperations" :key="item.requestId" class="border rounded p-3 mb-2"><div class="d-flex justify-content-between gap-2"><div><strong>{{ typeName(item.type) }} · {{ productName(item.productId) }}</strong><br><span class="small text-body-secondary">{{ warehouseName(item.warehouseId) }} · {{ item.quantity }} · {{ item.reason }}</span><div v-if="previewOperations[index]" class="small mt-1" :class="previewOperations[index].valid ? 'text-success' : 'text-danger'">{{ previewOperations[index].valid ? `${previewOperations[index].beforeQuantity} → ${previewOperations[index].projectedAfterQuantity}` : previewOperations[index].error }}</div></div><button class="btn btn-sm btn-outline-danger align-self-start" :disabled="saving" @click="removeDraft(index)">删除</button></div></div><button v-if="draftOperations.length && !reviewing" class="btn btn-primary w-100 mt-3" :disabled="saving" @click="previewDrafts">检查全部操作</button><button v-if="reviewing" class="btn btn-success w-100 mt-3" :disabled="saving || previewOperations.some((item) => !item.valid)" @click="confirmBatch">{{ saving ? '执行中…' : `确认执行 ${draftOperations.length} 条操作` }}</button></div></div></div></section>

    <section v-else class="card border-0 shadow-sm"><div class="card-body"><form class="row g-2 mb-3" @submit.prevent="loadTransactions(0)"><div class="col-md-2"><label class="form-label">类型</label><select v-model="transactionFilters.type" class="form-select"><option value="">全部</option><option value="STOCK_IN">入库</option><option value="STOCK_OUT">出库</option><option value="ADJUSTMENT">盘点调整</option></select></div><div class="col-md-2"><label class="form-label">商品</label><select v-model="transactionFilters.productId" class="form-select"><option value="">全部</option><option v-for="product in products" :key="product.id" :value="product.id">{{ product.name }}</option></select></div><div class="col-md-2"><label class="form-label">仓库</label><select v-model="transactionFilters.warehouseId" class="form-select"><option value="">全部</option><option v-for="warehouse in warehouses" :key="warehouse.id" :value="warehouse.id">{{ warehouse.name }}</option></select></div><div class="col-md-2"><label class="form-label">开始日期</label><input v-model="transactionFilters.fromDate" type="date" class="form-control"></div><div class="col-md-2"><label class="form-label">结束日期</label><input v-model="transactionFilters.toDate" type="date" class="form-control"></div><div class="col-md-2 d-flex align-items-end"><button class="btn btn-primary w-100">查询流水</button></div></form><div class="table-responsive"><table class="table align-middle mb-0"><thead><tr><th>时间</th><th>类型</th><th>商品 / 仓库</th><th>变化</th><th>变更前 → 变更后</th><th>原因 / 操作人</th></tr></thead><tbody><tr v-for="item in transactions" :key="item.id"><td>{{ formatTime(item.createdAt) }}</td><td>{{ typeName(item.type) }}</td><td>{{ item.productName }}<br><span class="small text-body-secondary">{{ item.warehouseName }}</span></td><td :class="Number(item.changeQuantity) >= 0 ? 'text-success' : 'text-danger'">{{ Number(item.changeQuantity) > 0 ? '+' : '' }}{{ item.changeQuantity }} {{ item.unit }}</td><td>{{ item.beforeQuantity }} → {{ item.afterQuantity }}</td><td>{{ item.reason }}<br><span class="small text-body-secondary">{{ item.operatorDisplayName }}</span></td></tr><tr v-if="!loading && !transactions.length"><td colspan="6" class="text-center text-body-secondary py-4">暂无库存操作记录</td></tr></tbody></table></div><div class="d-flex justify-content-between align-items-center mt-3"><span class="small text-body-secondary">共 {{ transactionPage.totalElements }} 条</span><div class="btn-group"><button class="btn btn-sm btn-outline-secondary" :disabled="transactionPage.page === 0" @click="loadTransactions(transactionPage.page - 1)">上一页</button><span class="btn btn-sm btn-outline-secondary disabled">{{ transactionPage.totalPages ? transactionPage.page + 1 : 0 }} / {{ transactionPage.totalPages }}</span><button class="btn btn-sm btn-outline-secondary" :disabled="transactionPage.page + 1 >= transactionPage.totalPages" @click="loadTransactions(transactionPage.page + 1)">下一页</button></div></div></div></section>
  </main>
</template>

<style scoped>table { min-width: 58rem; }.nav-link { color: var(--bs-secondary-color); }.nav-link.active { color: var(--bs-primary); font-weight: 600; }</style>
