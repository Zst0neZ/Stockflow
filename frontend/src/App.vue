<script setup>
import { RouterLink, RouterView } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
</script>

<template>
  <header class="header">
    <nav
      class="container d-flex flex-column flex-sm-row align-items-center justify-content-between gap-3 py-3"
      aria-label="主导航"
    >
      <RouterLink to="/" class="fs-4 fw-bold text-primary text-decoration-none">
        StockFlow
      </RouterLink>

      <div class="d-flex flex-wrap justify-content-center gap-3">
        <RouterLink to="/home" class="nav-link">首页</RouterLink>
        <RouterLink v-if="auth.isLoggedIn" to="/products" class="nav-link">商品管理</RouterLink>
        <RouterLink v-if="auth.isLoggedIn" to="/warehouses" class="nav-link">仓库管理</RouterLink>
        <RouterLink v-if="auth.isLoggedIn" to="/inventory" class="nav-link">库存管理</RouterLink>
        <RouterLink v-if="auth.isLoggedIn" to="/ai" class="nav-link">AI Chat</RouterLink>
        <RouterLink v-if="auth.isAdmin" to="/admin" class="nav-link">用户管理</RouterLink>
        <RouterLink v-if="!auth.isLoggedIn" to="/login" class="nav-link">登录</RouterLink>
        <RouterLink v-if="!auth.isLoggedIn" to="/register" class="nav-link">注册</RouterLink>
      </div>
    </nav>
  </header>
  <RouterView />
</template>

<style scoped></style>
