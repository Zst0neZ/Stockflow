<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { productApi } from '@/api/catalog'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const products = ref([])
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref('')
const successMessage = ref('')
const search = ref('')
const status = ref('')
const editingId = ref(null)
const page = ref(0)
const totalPages = ref(0)
const totalElements = ref(0)
const form = reactive({ sku: '', name: '', unit: '', safetyStock: 0 })
const canWrite = computed(() => auth.isOperator)
const title = computed(() => (editingId.value ? '编辑商品' : '新增商品'))

function listContent(result) {
  if (Array.isArray(result)) return result
  if (Array.isArray(result?.content)) return result.content
  throw new Error('服务器返回的商品列表格式不正确')
}

async function loadProducts(targetPage = page.value) {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await productApi.list({ keyword: search.value.trim(), enabled: status.value,
      page: targetPage, size: 20 })
    products.value = listContent(result)
    page.value = result.page ?? 0
    totalPages.value = result.totalPages ?? (products.value.length ? 1 : 0)
    totalElements.value = result.totalElements ?? products.value.length
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载商品失败'
  } finally {
    loading.value = false
  }
}

function resetForm() {
  editingId.value = null
  Object.assign(form, { sku: '', name: '', unit: '', safetyStock: 0 })
}

function edit(product) {
  editingId.value = product.id
  Object.assign(form, {
    sku: product.sku,
    name: product.name,
    unit: product.unit,
    safetyStock: product.safetyStock,
  })
  errorMessage.value = ''
  successMessage.value = ''
}

async function save() {
  if (saving.value || !canWrite.value) return
  if (!form.sku.trim() || !form.name.trim() || !form.unit.trim() || Number(form.safetyStock) < 0) {
    errorMessage.value = '请完整填写商品信息，安全库存不能小于 0'
    return
  }
  saving.value = true
  errorMessage.value = ''
  successMessage.value = ''
  const payload = {
    sku: form.sku.trim(),
    name: form.name.trim(),
    unit: form.unit.trim(),
    safetyStock: Number(form.safetyStock),
  }
  try {
    if (editingId.value) await productApi.update(editingId.value, payload)
    else await productApi.create(payload)
    successMessage.value = editingId.value ? '商品已更新' : '商品已创建'
    resetForm()
    await loadProducts(0)
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '保存商品失败'
  } finally {
    saving.value = false
  }
}

async function toggleStatus(product) {
  if (!canWrite.value || saving.value) return
  saving.value = true
  errorMessage.value = ''
  try {
    await productApi.setEnabled(product.id, !product.enabled)
    successMessage.value = product.enabled ? '商品已停用' : '商品已启用'
    await loadProducts()
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '更新商品状态失败'
  } finally {
    saving.value = false
  }
}

onMounted(loadProducts)
</script>

<template>
  <main class="container py-4 py-lg-5">
    <div class="d-flex flex-column flex-md-row justify-content-between gap-3 mb-4">
      <div><p class="text-primary fw-semibold mb-1">CATALOG</p><h1 class="h3 mb-1">商品管理</h1><p class="text-body-secondary mb-0">维护 SKU、计量单位和安全库存；历史商品通过停用保留。</p></div>
      <button class="btn btn-outline-primary align-self-start" :disabled="loading" @click="loadProducts()">{{ loading ? '加载中…' : '刷新' }}</button>
    </div>
    <div v-if="errorMessage" class="alert alert-danger" role="alert">{{ errorMessage }}</div>
    <div v-if="successMessage" class="alert alert-success" role="status">{{ successMessage }}</div>
    <div v-if="!canWrite" class="alert alert-info">当前账号只有查看权限；库存操作员可新增、编辑和停用商品。</div>

    <div class="row g-4 align-items-start">
      <section class="col-12 col-xl-8">
        <div class="card border-0 shadow-sm"><div class="card-body">
          <form class="row g-2 mb-3" @submit.prevent="loadProducts(0)">
            <div class="col-md-7"><label for="product-search" class="form-label">搜索</label><input id="product-search" v-model="search" class="form-control" placeholder="SKU 或商品名称" /></div>
            <div class="col-md-3"><label for="product-status" class="form-label">状态</label><select id="product-status" v-model="status" class="form-select"><option value="">全部</option><option value="true">启用</option><option value="false">停用</option></select></div>
            <div class="col-md-2 d-flex align-items-end"><button class="btn btn-primary w-100" @click="page = 0">查询</button></div>
          </form>
          <div class="table-responsive"><table class="table align-middle mb-0">
            <thead><tr><th>SKU</th><th>名称</th><th>单位</th><th>安全库存</th><th>状态</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="product in products" :key="product.id"><td class="fw-semibold">{{ product.sku }}</td><td>{{ product.name }}</td><td>{{ product.unit }}</td><td>{{ product.safetyStock }}</td><td><span class="badge" :class="product.enabled ? 'text-bg-success' : 'text-bg-secondary'">{{ product.enabled ? '启用' : '停用' }}</span></td><td><div class="d-flex gap-2"><button class="btn btn-sm btn-outline-primary" :disabled="!canWrite || saving" @click="edit(product)">编辑</button><button class="btn btn-sm" :class="product.enabled ? 'btn-outline-danger' : 'btn-outline-success'" :disabled="!canWrite || saving" @click="toggleStatus(product)">{{ product.enabled ? '停用' : '启用' }}</button></div></td></tr>
              <tr v-if="!loading && !products.length"><td colspan="6" class="text-center text-body-secondary py-4">暂无匹配商品</td></tr>
            </tbody>
          </table></div><div class="d-flex justify-content-between align-items-center mt-3"><span class="small text-body-secondary">共 {{ totalElements }} 条</span><div class="btn-group"><button class="btn btn-sm btn-outline-secondary" :disabled="page === 0" @click="loadProducts(page - 1)">上一页</button><span class="btn btn-sm btn-outline-secondary disabled">{{ totalPages ? page + 1 : 0 }} / {{ totalPages }}</span><button class="btn btn-sm btn-outline-secondary" :disabled="page + 1 >= totalPages" @click="loadProducts(page + 1)">下一页</button></div></div>
        </div></div>
      </section>
      <section class="col-12 col-xl-4">
        <div class="card border-0 shadow-sm"><div class="card-body p-4"><h2 class="h5 mb-3">{{ title }}</h2>
          <form @submit.prevent="save"><fieldset :disabled="!canWrite || saving"><div class="mb-3"><label for="sku" class="form-label">SKU</label><input id="sku" v-model="form.sku" maxlength="64" class="form-control" required /></div><div class="mb-3"><label for="product-name" class="form-label">名称</label><input id="product-name" v-model="form.name" maxlength="100" class="form-control" required /></div><div class="mb-3"><label for="unit" class="form-label">计量单位</label><input id="unit" v-model="form.unit" maxlength="20" class="form-control" placeholder="件、箱、kg" required /></div><div class="mb-3"><label for="safety-stock" class="form-label">安全库存</label><input id="safety-stock" v-model.number="form.safetyStock" type="number" min="0" step="0.001" class="form-control" required /></div><button class="btn btn-primary w-100" :disabled="saving">{{ saving ? '保存中…' : '保存商品' }}</button><button v-if="editingId" type="button" class="btn btn-link w-100 mt-2" @click="resetForm">取消编辑</button></fieldset></form>
        </div></div>
      </section>
    </div>
  </main>
</template>

<style scoped>table { min-width: 48rem; }</style>
