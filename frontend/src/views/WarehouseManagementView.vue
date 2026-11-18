<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { warehouseApi } from '@/api/catalog'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const warehouses = ref([])
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref('')
const successMessage = ref('')
const keyword = ref('')
const status = ref('')
const page = ref(0)
const totalPages = ref(0)
const totalElements = ref(0)
const editingId = ref(null)
const form = reactive({ code: '', name: '', address: '' })
const canWrite = computed(() => auth.isOperator)

async function loadWarehouses(targetPage = page.value) {
  loading.value = true; errorMessage.value = ''
  try {
    const result = await warehouseApi.list({ keyword: keyword.value.trim(), enabled: status.value,
      page: targetPage, size: 20 })
    warehouses.value = result.content
    page.value = result.page
    totalPages.value = result.totalPages
    totalElements.value = result.totalElements
  } catch (error) { errorMessage.value = error instanceof Error ? error.message : '加载仓库失败' }
  finally { loading.value = false }
}

function resetForm() { editingId.value = null; Object.assign(form, { code: '', name: '', address: '' }) }
function edit(item) {
  editingId.value = item.id
  Object.assign(form, { code: item.code, name: item.name, address: item.address })
  errorMessage.value = ''; successMessage.value = ''
}
async function save() {
  if (!canWrite.value || saving.value) return
  saving.value = true; errorMessage.value = ''; successMessage.value = ''
  const payload = { code: form.code.trim(), name: form.name.trim(), address: form.address.trim() }
  try {
    if (editingId.value) await warehouseApi.update(editingId.value, payload)
    else await warehouseApi.create(payload)
    successMessage.value = editingId.value ? '仓库已更新' : '仓库已创建'
    resetForm(); await loadWarehouses(0)
  } catch (error) { errorMessage.value = error instanceof Error ? error.message : '保存仓库失败' }
  finally { saving.value = false }
}
async function toggleStatus(item) {
  if (!canWrite.value || saving.value) return
  saving.value = true; errorMessage.value = ''; successMessage.value = ''
  try {
    await warehouseApi.setEnabled(item.id, !item.enabled)
    successMessage.value = item.enabled ? '仓库已停用' : '仓库已启用'
    await loadWarehouses()
  } catch (error) { errorMessage.value = error instanceof Error ? error.message : '更新仓库状态失败' }
  finally { saving.value = false }
}
onMounted(() => loadWarehouses(0))
</script>

<template>
  <main class="container py-4 py-lg-5">
    <div class="mb-4"><p class="text-primary fw-semibold mb-1">WAREHOUSES</p><h1 class="h3 mb-1">仓库管理</h1><p class="text-body-secondary mb-0">维护仓库编码、名称和地址；存在库存的仓库不能停用。</p></div>
    <div v-if="errorMessage" class="alert alert-danger">{{ errorMessage }}</div><div v-if="successMessage" class="alert alert-success">{{ successMessage }}</div>
    <div v-if="!canWrite" class="alert alert-info">当前账号只有查看权限。</div>
    <div class="row g-4 align-items-start"><section class="col-12 col-xl-8"><div class="card border-0 shadow-sm"><div class="card-body">
      <form class="row g-2 mb-3" @submit.prevent="loadWarehouses(0)"><div class="col-md-7"><label class="form-label">搜索</label><input v-model="keyword" class="form-control" placeholder="编码、名称或地址"></div><div class="col-md-3"><label class="form-label">状态</label><select v-model="status" class="form-select"><option value="">全部</option><option value="true">启用</option><option value="false">停用</option></select></div><div class="col-md-2 d-flex align-items-end"><button class="btn btn-primary w-100">查询</button></div></form>
      <div class="table-responsive"><table class="table align-middle"><thead><tr><th>编码</th><th>名称</th><th>地址</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="item in warehouses" :key="item.id"><td class="fw-semibold">{{ item.code }}</td><td>{{ item.name }}</td><td>{{ item.address }}</td><td><span class="badge" :class="item.enabled ? 'text-bg-success' : 'text-bg-secondary'">{{ item.enabled ? '启用' : '停用' }}</span></td><td><div class="d-flex gap-2"><button class="btn btn-sm btn-outline-primary" :disabled="!canWrite" @click="edit(item)">编辑</button><button class="btn btn-sm" :class="item.enabled ? 'btn-outline-danger' : 'btn-outline-success'" :disabled="!canWrite" @click="toggleStatus(item)">{{ item.enabled ? '停用' : '启用' }}</button></div></td></tr></tbody></table></div>
      <div class="d-flex justify-content-between align-items-center"><span class="small text-body-secondary">共 {{ totalElements }} 条</span><div class="btn-group"><button class="btn btn-sm btn-outline-secondary" :disabled="page === 0" @click="loadWarehouses(page - 1)">上一页</button><span class="btn btn-sm btn-outline-secondary disabled">{{ totalPages ? page + 1 : 0 }} / {{ totalPages }}</span><button class="btn btn-sm btn-outline-secondary" :disabled="page + 1 >= totalPages" @click="loadWarehouses(page + 1)">下一页</button></div></div>
    </div></div></section><section class="col-12 col-xl-4"><div class="card border-0 shadow-sm"><div class="card-body p-4"><h2 class="h5">{{ editingId ? '编辑仓库' : '新增仓库' }}</h2><form @submit.prevent="save"><fieldset :disabled="!canWrite || saving"><div class="mb-3"><label class="form-label">编码</label><input v-model="form.code" maxlength="64" class="form-control" required></div><div class="mb-3"><label class="form-label">名称</label><input v-model="form.name" maxlength="100" class="form-control" required></div><div class="mb-3"><label class="form-label">地址</label><textarea v-model="form.address" maxlength="255" class="form-control" required></textarea></div><button class="btn btn-primary w-100">{{ saving ? '保存中…' : '保存仓库' }}</button><button v-if="editingId" type="button" class="btn btn-link w-100" @click="resetForm">取消编辑</button></fieldset></form></div></div></section></div>
  </main>
</template>

<style scoped>table { min-width: 48rem; }</style>
