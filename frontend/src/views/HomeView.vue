<script setup>
import { RouterLink, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()

function logout() {
  auth.logout()
  router.replace({ name: 'login' })
}
</script>

<template>
  <main class="container py-5">
    <section v-if="auth.user" class="card border-0 shadow-sm">
      <div class="card-body p-4">
        <h1 class="h3">欢迎，{{ auth.user.displayName }}</h1>

        <p class="text-body-secondary">你已成功登录 StockFlow。</p>

        <dl class="row mb-4">
          <dt class="col-sm-3">用户 ID</dt>
          <dd class="col-sm-9">{{ auth.user.id }}</dd>

          <dt class="col-sm-3">账号</dt>
          <dd class="col-sm-9">{{ auth.user.username }}</dd>

          <dt class="col-sm-3">角色</dt>
          <dd class="col-sm-9">
            {{ auth.user.roles.join('、') }}
          </dd>
        </dl>

        <RouterLink v-if="auth.isAdmin" to="/admin" class="btn btn-primary me-2 mb-2">
          管理用户与角色
        </RouterLink>
        <RouterLink to="/products" class="btn btn-outline-primary me-2 mb-2">
          商品管理
        </RouterLink>
        <RouterLink to="/inventory" class="btn btn-outline-primary me-2 mb-2">
          库存管理
        </RouterLink>
        <RouterLink to="/warehouses" class="btn btn-outline-primary me-2 mb-2">
          仓库管理
        </RouterLink>
        <button class="btn btn-outline-danger mb-2" @click="logout">退出登录</button>
        <RouterLink to="/ai" class="btn btn-outline-primary ms-2 mb-2">AI Chat</RouterLink>
      </div>
    </section>
  </main>
</template>
