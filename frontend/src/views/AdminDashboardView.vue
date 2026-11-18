<script setup>
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { request } from '@/api/request'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const users = ref([])
const search = ref('')
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref('')
const successMessage = ref('')
const selectedId = ref(null)
const draftRoles = ref([])
const confirming = ref(false)

const roleOptions = [
  { code: 'viewer', name: '查看者', description: '查看业务数据，不授予写入或用户管理权限。' },
  {
    code: 'operator',
    name: '库存操作员',
    description: '商品、仓库和库存写操作角色，不授予用户管理权限。',
  },
  { code: 'admin', name: '管理员', description: '管理用户角色，不自动获得库存写权限。' },
]

const selectedUser = computed(() => users.value.find((user) => user.id === selectedId.value))
const enabledCount = computed(() => users.value.filter((user) => user.enabled).length)
const adminCount = computed(
  () => users.value.filter((user) => user.enabled && user.roles.includes('admin')).length,
)
const filteredUsers = computed(() => {
  const query = search.value.trim().toLowerCase()
  return users.value.filter(
    (user) => !query || `${user.username} ${user.displayName}`.toLowerCase().includes(query),
  )
})
const hasChanges = computed(
  () =>
    selectedUser.value &&
    [...draftRoles.value].sort().join(',') !== [...selectedUser.value.roles].sort().join(','),
)

function roleName(code) {
  return roleOptions.find((role) => role.code === code)?.name || code
}

async function loadUsers() {
  if (loading.value || saving.value) return
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await request('/users')
    if (!Array.isArray(result)) throw new Error('服务器返回的用户列表格式不正确')
    users.value = result
    selectedId.value = null
    confirming.value = false
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载用户失败'
  } finally {
    loading.value = false
  }
}

function editUser(user) {
  if (saving.value || user.id === auth.user?.id) return
  selectedId.value = user.id
  draftRoles.value = [...user.roles]
  confirming.value = false
  errorMessage.value = ''
  successMessage.value = ''
}

function confirmChanges() {
  if (!hasChanges.value || saving.value) return
  errorMessage.value = ''
  if (!draftRoles.value.length) {
    errorMessage.value = '至少选择一个角色'
    return
  }
  confirming.value = true
}

async function saveRoles() {
  if (saving.value || !selectedUser.value || !confirming.value || !draftRoles.value.length) return
  const id = selectedUser.value.id
  saving.value = true
  errorMessage.value = ''
  successMessage.value = ''
  try {
    const updated = await request(`/users/${id}/roles`, {
      method: 'PUT',
      body: { roles: [...draftRoles.value] },
    })
    if (!updated || updated.id !== id || !Array.isArray(updated.roles)) {
      throw new Error('服务器返回的用户信息格式不正确，请刷新列表确认结果')
    }
    users.value = users.value.map((user) => (user.id === id ? updated : user))
    draftRoles.value = [...updated.roles]
    confirming.value = false
    successMessage.value = `已更新 ${updated.username} 的角色。该用户原有登录凭证已失效，需要重新登录。`
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '保存角色失败'
    confirming.value = false
  } finally {
    saving.value = false
  }
}

onMounted(loadUsers)
</script>

<template>
  <main class="container py-4 py-lg-5">
    <div class="d-flex flex-column flex-sm-row justify-content-between gap-3 mb-4">
      <div>
        <p class="text-primary fw-semibold mb-1">ADMIN DASHBOARD</p>
        <h1 class="h3 mb-2">用户与角色管理</h1>
        <p class="text-body-secondary mb-0">查看系统用户，调整其他用户的角色组合。</p>
      </div>
      <div class="d-flex align-items-start gap-2">
        <RouterLink to="/home" class="btn btn-outline-secondary">返回首页</RouterLink>
        <button
          type="button"
          class="btn btn-outline-primary"
          :disabled="loading || saving"
          @click="loadUsers"
        >
          {{ loading ? '加载中…' : '刷新列表' }}
        </button>
      </div>
    </div>

    <div class="row g-3 mb-4">
      <div
        v-for="stat in [
          { label: '用户总数', value: users.length },
          { label: '启用账号', value: enabledCount },
          { label: '启用管理员', value: adminCount },
        ]"
        :key="stat.label"
        class="col-12 col-sm-4"
      >
        <section class="card border-0 bg-body-tertiary h-100">
          <div class="card-body">
            <p class="text-body-secondary mb-1">{{ stat.label }}</p>
            <p class="fs-3 fw-semibold mb-0">{{ loading ? '—' : stat.value }}</p>
          </div>
        </section>
      </div>
    </div>

    <div v-if="errorMessage" class="alert alert-danger" role="alert">{{ errorMessage }}</div>
    <div v-if="successMessage" class="alert alert-success" role="status">{{ successMessage }}</div>

    <div class="row g-4 align-items-start">
      <section class="col-12 col-xl-8" aria-labelledby="user-list-title">
        <div class="card border-0 shadow-sm">
          <div class="card-body">
            <h2 id="user-list-title" class="h5 mb-3">用户列表</h2>
            <label for="user-search" class="form-label">搜索账号或显示名称</label>
            <input
              id="user-search"
              v-model="search"
              type="search"
              class="form-control mb-3"
              placeholder="输入关键词"
            />
            <p v-if="loading" role="status" class="text-body-secondary py-3">正在加载用户…</p>
            <div v-else class="table-responsive">
              <table class="table align-middle mb-0">
                <caption class="small">
                  共
                  {{
                    filteredUsers.length
                  }}
                  条；当前账号不能修改自己的角色。
                </caption>
                <thead>
                  <tr>
                    <th scope="col">用户</th>
                    <th scope="col">状态</th>
                    <th scope="col">角色</th>
                    <th scope="col">操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="user in filteredUsers" :key="user.id">
                    <td>
                      <span class="fw-semibold user-label">{{ user.displayName }}</span
                      ><br /><span class="small text-body-secondary user-label">{{
                        user.username
                      }}</span
                      ><span v-if="user.id === auth.user?.id" class="badge text-bg-light ms-1"
                        >本人</span
                      >
                    </td>
                    <td>
                      <span
                        class="badge"
                        :class="user.enabled ? 'text-bg-success' : 'text-bg-secondary'"
                        >{{ user.enabled ? '启用' : '停用' }}</span
                      >
                    </td>
                    <td>
                      <div class="d-flex flex-wrap gap-1">
                        <span
                          v-for="role in user.roles"
                          :key="role"
                          class="badge text-bg-light border"
                          >{{ roleName(role) }}</span
                        >
                      </div>
                    </td>
                    <td>
                      <button
                        type="button"
                        class="btn btn-sm btn-outline-primary text-nowrap"
                        :data-test="`edit-${user.id}`"
                        :disabled="saving || user.id === auth.user?.id"
                        @click="editUser(user)"
                      >
                        编辑角色
                      </button>
                    </td>
                  </tr>
                  <tr v-if="!filteredUsers.length">
                    <td colspan="4" class="text-center text-body-secondary py-4">
                      {{ search ? '没有匹配的用户' : '暂无用户' }}
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </section>

      <section class="col-12 col-xl-4" aria-labelledby="role-editor-title">
        <div class="card border-0 shadow-sm">
          <div class="card-body p-4">
            <h2 id="role-editor-title" class="h5">角色设置</h2>
            <p v-if="!selectedUser" class="text-body-secondary mb-0">
              在列表中选择一位其他用户，编辑其角色。
            </p>
            <form v-else @submit.prevent="confirmChanges">
              <p class="user-label">
                正在编辑 <strong>{{ selectedUser.displayName }}</strong
                >（{{ selectedUser.username }}）
              </p>
              <fieldset :disabled="saving || confirming">
                <legend class="fs-6">选择角色，可多选</legend>
                <div v-for="role in roleOptions" :key="role.code" class="form-check mb-3">
                  <input
                    :id="`role-${role.code}`"
                    v-model="draftRoles"
                    :value="role.code"
                    type="checkbox"
                    class="form-check-input"
                    :aria-describedby="`role-description-${role.code}`"
                  />
                  <label :for="`role-${role.code}`" class="form-check-label fw-semibold">{{
                    role.name
                  }}</label>
                  <p :id="`role-description-${role.code}`" class="small text-body-secondary mb-0">
                    {{ role.description }}
                  </p>
                </div>
              </fieldset>
              <p class="small text-body-secondary">
                至少保留一个角色。角色修改后，该用户需要重新登录。库存业务仍在开发中，这里配置的是相应职责角色。
              </p>
              <div v-if="confirming" class="alert alert-warning" role="status">
                <p>
                  确认将角色设置为：<strong>{{ draftRoles.map(roleName).join('、') }}</strong
                  >？
                </p>
                <div class="d-flex flex-wrap gap-2">
                  <button
                    type="button"
                    class="btn btn-primary"
                    data-test="confirm-save"
                    :disabled="saving"
                    @click="saveRoles"
                  >
                    {{ saving ? '保存中…' : '确认修改' }}
                  </button>
                  <button
                    type="button"
                    class="btn btn-outline-secondary"
                    :disabled="saving"
                    @click="confirming = false"
                  >
                    取消
                  </button>
                </div>
              </div>
              <button
                v-else
                type="submit"
                class="btn btn-primary w-100"
                :disabled="!hasChanges || saving"
                data-test="review-roles"
              >
                检查并保存角色
              </button>
            </form>
          </div>
        </div>
      </section>
    </div>
  </main>
</template>

<style scoped>
.user-label {
  overflow-wrap: anywhere;
}
table {
  min-width: 36rem;
}
th,
td {
  min-width: 5rem;
}
th:first-child,
td:first-child {
  min-width: 10rem;
}
</style>
