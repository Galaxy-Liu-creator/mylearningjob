import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/styles/tokens.css'
import '@/styles/element.css'
import App from './App.vue'
import router from './router'
import { usePreferenceStore } from '@/stores/preference'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })

// 偏好（主题/字号）：挂载前应用避免闪烁；index.html 内联脚本已做首帧兜底
usePreferenceStore().init()

app.mount('#app')
