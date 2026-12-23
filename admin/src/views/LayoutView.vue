<template>
  <div class="admin-shell">
    <aside class="side">
      <div class="side-brand">
        <span class="seal" aria-hidden="true"><span>知</span><span>味</span></span>
        <div class="brand-text">
          <div class="brand-name">知味</div>
          <div class="brand-sub">商家账房</div>
        </div>
      </div>

      <nav class="side-nav" aria-label="管理端导航">
        <router-link to="/orders" class="nav-item">
          <span class="nav-glyph" aria-hidden="true">单</span>
          <span class="nav-text"><b>订单统计</b><small>单量与走势</small></span>
        </router-link>
        <router-link to="/vouchers" class="nav-item">
          <span class="nav-glyph" aria-hidden="true">券</span>
          <span class="nav-text"><b>优惠券发放</b><small>上架秒杀券</small></span>
        </router-link>
        <router-link to="/shop" class="nav-item">
          <span class="nav-glyph" aria-hidden="true">店</span>
          <span class="nav-text"><b>店铺维护</b><small>门头与营业信息</small></span>
        </router-link>
      </nav>

      <div class="side-foot">
        <div class="side-shop">{{ merchant?.name || '商家' }}</div>
        <div class="side-shop-sub">店铺 #{{ merchant?.shopId ?? '—' }}</div>
      </div>
    </aside>

    <div class="main-col">
      <header class="topbar">
        <h1 class="topbar-title">{{ pageTitle }}</h1>
        <el-button size="small" class="logout-btn" @click="doLogout">退出登录</el-button>
      </header>
      <main class="content">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import http from '@/api/http'

const router = useRouter()
const route = useRoute()
const merchant = ref(null)

const PAGE_TITLES = { '/orders': '订单统计', '/vouchers': '优惠券发放', '/shop': '店铺维护' }
const pageTitle = computed(() => PAGE_TITLES[route.path] || '商家管理端')

onMounted(async () => {
  try {
    const r = await http.get('/admin/me')
    merchant.value = r.data
  } catch { /* 401 已由 http 拦截器跳登录 */ }
})

async function doLogout() {
  try { await http.post('/admin/logout') } finally {
    sessionStorage.removeItem('adminToken')
    router.replace('/login')
  }
}
</script>

<style scoped>
.admin-shell { display: flex; height: 100vh; overflow: hidden; background: var(--z-paper); }

/* 墨色侧栏：招牌感 */
.side {
  flex-shrink: 0;
  width: 224px;
  display: flex;
  flex-direction: column;
  background: var(--z-ink);
  color: #f7f5ee;
}
.side-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 22px 18px 20px;
  border-bottom: 1px solid rgba(247, 245, 238, 0.12);
}
.seal {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 44px;
  border-radius: 5px;
  background: var(--z-red);
  color: #fdf7ef;
  font-family: var(--z-serif);
  font-size: 13.5px;
  font-weight: 700;
  line-height: 1.15;
  transform: rotate(-3deg);
  box-shadow: 2px 2px 0 rgba(0, 0, 0, 0.24);
}
.brand-name {
  font-family: var(--z-serif);
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.1em;
  line-height: 1.15;
  color: #f7f5ee;
}
.brand-sub { margin-top: 3px; font-size: 11px; letter-spacing: 0.16em; color: rgba(247, 245, 238, 0.52); }

.side-nav { flex: 1; padding: 14px 10px; display: flex; flex-direction: column; gap: 4px; }
.nav-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 9px 10px;
  border-radius: 8px;
  color: rgba(247, 245, 238, 0.74);
  text-decoration: none;
  transition: background-color 0.15s ease, color 0.15s ease;
}
.nav-item:hover { background: rgba(247, 245, 238, 0.08); color: #f7f5ee; }
.nav-glyph {
  flex-shrink: 0;
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: 1px solid rgba(247, 245, 238, 0.28);
  border-radius: 6px;
  font-family: var(--z-serif);
  font-size: 15px;
  font-weight: 700;
  line-height: 1;
}
.nav-text { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.nav-text b { font-size: 14px; font-weight: 600; letter-spacing: 0.02em; }
.nav-text small { font-size: 11px; color: rgba(247, 245, 238, 0.42); }

/* 选中：翻成纸色 + 朱砂印 */
.nav-item.router-link-active { background: #f7f5ee; color: var(--z-ink); }
.nav-item.router-link-active .nav-glyph { background: var(--z-red); border-color: var(--z-red); color: #fdf7ef; }
.nav-item.router-link-active .nav-text small { color: var(--z-ink-45); }

.side-foot {
  padding: 14px 18px 18px;
  border-top: 1px solid rgba(247, 245, 238, 0.12);
}
.side-shop {
  font-family: var(--z-serif);
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: #f7f5ee;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.side-shop-sub { margin-top: 3px; font-size: 11px; color: rgba(247, 245, 238, 0.46); }

.main-col { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.topbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 64px;
  padding: 0 28px;
  border-bottom: 1px solid var(--z-line-soft);
  background: var(--z-paper);
}
.topbar-title {
  margin: 0;
  font-family: var(--z-serif);
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: var(--z-ink);
}
.logout-btn { border-radius: 6px; border-color: var(--z-line); color: var(--z-ink); background: transparent; }
.logout-btn:hover { border-color: var(--z-red); color: var(--z-red); background: transparent; }

.content { flex: 1; overflow-y: auto; padding: 22px 28px 32px; }
</style>
