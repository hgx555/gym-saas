import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

import App from './App.vue'
import router from './router'
import { USE_MOCK } from './config/env'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })

/**
 * 启动流程：
 * - VITE_USE_MOCK=true 时动态加载 mock，再挂载应用；
 * - false 时完全不加载 axios-mock-adapter，生产包更小。
 * 动态 import 也保证 mock 只在开发期进入浏览器。
 */
async function bootstrap() {
  if (USE_MOCK) {
    try {
      const { setupMock } = await import('./mock')
      setupMock()
    } catch (e) {
      console.error('[gym-mock] Mock 加载失败，将尝试访问真实后端', e)
    }
  }
  app.mount('#app')
}

bootstrap()
