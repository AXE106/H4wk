import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import App from './App.vue'
import router from './router'
import { t, localizeMessage, localizeAlertMessage, locale } from './i18n'
import './styles/tokens.css'
import './styles/index.css'

const app = createApp(App)

app.config.globalProperties.$t = t
app.config.globalProperties.$localizeMessage = localizeMessage
app.config.globalProperties.$localizeAlertMessage = localizeAlertMessage

for (const [name, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(name, component)
}

app.use(createPinia())
app.use(router)
app.use(ElementPlus)
app.provide('appLocale', locale)
app.mount('#app')
