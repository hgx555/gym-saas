import { createRouter, createWebHistory } from 'vue-router'
import HomeView from '../views/HomeView.vue'

const routes = [
  { path: '/', name: 'home', component: HomeView, meta: { title: '首页' } }
  // TODO(C): 按角色加路由，meta.roles 控制访问
  //   会员：/my/card /my/booking /my/bodytest
  //   教练：/coach/slots /coach/credits
  //   前台：/desk/card /desk/checkin /desk/reminder
  //   店长：/manager/commission /manager/payroll /manager/config
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
