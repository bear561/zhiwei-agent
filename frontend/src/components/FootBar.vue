<template>
  <van-tabbar route class="footbar" :border="false" safe-area-inset-bottom>
    <van-tabbar-item to="/" icon="home-o">首页</van-tabbar-item>
    <van-tabbar-item to="/blog/edit">
      <template #icon>
        <span class="foot-seal" aria-hidden="true">发</span>
      </template>
      发布
    </van-tabbar-item>
    <van-tabbar-item to="/chat" icon="chat-o">消息</van-tabbar-item>
    <van-tabbar-item to="/me" icon="user-o">我的</van-tabbar-item>
  </van-tabbar>
</template>

<style scoped>
.footbar {
  --van-tabbar-background: var(--z-card);
  --van-tabbar-item-text-color: var(--z-ink-45);
  --van-tabbar-item-active-color: var(--z-red);
  --van-tabbar-item-font-size: 11px;
  border-top: 1px solid var(--z-line-soft);
}
.footbar :deep(.van-tabbar-item__icon) { margin-bottom: 2px; }
.footbar::after { display: none; }

/* 发布键：朱砂小印，选中时盖章填实 */
.foot-seal {
  display: grid;
  place-items: center;
  width: 23px;
  height: 23px;
  border: 1px solid var(--z-ink);
  border-radius: 4px;
  font-family: var(--z-serif);
  font-size: 13px;
  font-weight: 700;
  line-height: 1;
  color: var(--z-ink);
  transition: background-color 0.15s ease, color 0.15s ease, border-color 0.15s ease;
}
:deep(.van-tabbar-item--active) .foot-seal {
  background: var(--z-red);
  border-color: var(--z-red);
  color: #fff7ef;
}
</style>
