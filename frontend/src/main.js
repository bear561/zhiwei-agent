import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { Lazyload } from 'vant'
import App from './App.vue'
import router from './router'
// Vant 函数式组件不走模板按需解析，样式需手动引入
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import './assets/styles/main.css'

createApp(App).use(createPinia()).use(router).use(Lazyload).mount('#app')
