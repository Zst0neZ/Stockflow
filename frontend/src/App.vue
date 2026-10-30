<script setup>
import { RouterLink, RouterView } from 'vue-router'
</script>

<template>
  <header class="header">
    <nav
      class="container d-flex flex-column flex-sm-row
             align-items-center justify-content-between gap-3 py-3"
      aria-label="主导航"
    >
      <RouterLink
        to="/"
        class="fs-4 fw-bold text-primary text-decoration-none"
      >
        StockFlow
      </RouterLink>

      <div class="d-flex flex-wrap justify-content-center gap-3">
        <RouterLink to="/home" class="nav-link">首页</RouterLink>
        <RouterLink to="/login" class="nav-link">登录</RouterLink>
        <RouterLink to="/register" class="nav-link">注册</RouterLink>
      </div>
    </nav>
  </header>
  <RouterView />
</template>

<style scoped></style>
