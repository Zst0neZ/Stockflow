import { createRouter, createWebHistory } from 'vue-router'
import LoginView from '../views/LoginView.vue'
import RegisterView from '../views/RegisterView.vue'
import HomeView from "@/views/HomeView.vue";
import {useAuthStore} from "@/stores/auth.js";

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: "/",
      redirect: "/home"
    },
    {
      path: '/login',
      name: 'login',
      component: LoginView
    },
    {
      path: '/register',
      name: 'register',
      component: RegisterView
    },
    {
      path: '/home',
      name: 'home',
      component: HomeView,
      meta:{
        requiresAuth: true
      }
    }
  ],
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if(to.meta.requiresAuth && !auth.isLoggedIn){
    return {name: 'login'}
  }
})

export default router
