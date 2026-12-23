<template>
  <div class="welcome">
    <header class="masthead">
      <div class="seal" aria-hidden="true"><span>知</span><span>味</span></div>
      <h1 class="hero">嗨，今天想吃点什么？</h1>
      <p class="hero-sub">找店、领券、查订单，说一句就行</p>
    </header>

    <section class="nearby-ticket" aria-label="发现附近">
      <div class="ticket-head">
        <h2 class="ticket-title">发现附近</h2>
        <span class="ticket-meta">5 km 内</span>
      </div>
      <div class="chips">
        <button v-for="c in nearbyChips" :key="c.label" type="button" class="chip"
          @click="emit('select', c.prompt)">{{ c.label }}</button>
      </div>
    </section>

    <div class="scene-grid">
      <button v-for="s in scenarios" :key="s.title" type="button" class="scene-card"
        :class="{ featured: s.featured }" @click="emit('select', s.prompt)">
        <span class="scene-copy">
          <span class="scene-title">{{ s.title }}</span>
          <span class="scene-sub">{{ s.subtitle }}</span>
        </span>
        <span class="scene-glyph" :class="s.tone" aria-hidden="true">{{ s.glyph }}</span>
      </button>
    </div>
  </div>
</template>

<script setup>
const emit = defineEmits(['select'])

// 场景入口：点击即把预设问题带入对话，由智能路由分发到对应专家
const nearbyChips = [
  { label: '川菜', prompt: '附近有什么好吃的川菜？' },
  { label: '火锅', prompt: '附近有什么好吃的火锅？' },
  { label: '咖啡', prompt: '附近有什么适合坐坐的咖啡店？' },
  { label: '拍照好看的店', prompt: '附近有什么拍照好看的店？' }
]

const scenarios = [
  { glyph: '单', tone: 'jade', title: '我的订单', subtitle: '查看订单状态', prompt: '查一下我的订单' },
  { glyph: '券', tone: 'onDark', title: '一键领券', subtitle: '抢美食秒杀券', prompt: '帮我抢一张秒杀券', featured: true },
  { glyph: '答', tone: 'mustard', title: '规则问答', subtitle: '状态与限购规则', prompt: '订单状态3是什么意思？' },
  { glyph: '签', tone: 'red', title: '每日签到', subtitle: '签到领积分', prompt: '帮我签到' }
]
</script>

<style scoped>
.welcome {
  --serif: "Songti SC", "STSong", "Noto Serif CJK SC", "Source Han Serif SC", "SimSun", serif;
  --sans: -apple-system, BlinkMacSystemFont, "PingFang SC", "HarmonyOS Sans SC", "Microsoft YaHei", "Helvetica Neue", sans-serif;
  --ink: #1b2a24;
  --paper: #edf1ea;
  --card: #fbfcf8;
  --red: #c8442a;
  --jade: #2e6b58;
  --mustard: #d39a2c;
  padding: 14px 2px 8px;
  color: var(--ink);
  font-family: var(--sans);
}

.masthead { margin: 4px 2px 20px; }
.seal {
  width: 34px;
  height: 46px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  margin-bottom: 16px;
  background: var(--red);
  color: #fdf7ef;
  font-family: var(--serif);
  font-size: 15px;
  font-weight: 700;
  line-height: 1.15;
  border-radius: 5px;
  transform: rotate(-3deg);
  box-shadow: 2px 2px 0 rgba(27, 42, 36, 0.16);
}
.hero {
  margin: 0 0 8px;
  font-family: var(--serif);
  font-size: 29px;
  font-weight: 700;
  line-height: 1.32;
  letter-spacing: 0.02em;
  color: var(--ink);
}
.hero-sub { margin: 0; font-size: 13.5px; line-height: 1.5; color: rgba(27, 42, 36, 0.62); }

.nearby-ticket {
  position: relative;
  margin-bottom: 12px;
  padding: 14px 16px 16px;
  background: var(--card);
  border: 1px solid rgba(27, 42, 36, 0.14);
  border-radius: 12px;
  box-shadow: 0 10px 22px -18px rgba(27, 42, 36, 0.5);
}
/* 票根左右打孔，对齐虚线分隔 */
.nearby-ticket::before,
.nearby-ticket::after {
  content: "";
  position: absolute;
  top: 42px;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  background: var(--paper);
}
.nearby-ticket::before { left: -1px; transform: translateX(-50%); }
.nearby-ticket::after { right: -1px; transform: translateX(50%); }

.ticket-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding-bottom: 12px;
  margin-bottom: 12px;
  border-bottom: 1px dashed rgba(27, 42, 36, 0.24);
}
.ticket-title {
  margin: 0;
  font-family: var(--serif);
  font-size: 19px;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: var(--ink);
}
.ticket-meta { font-size: 12px; color: rgba(27, 42, 36, 0.5); letter-spacing: 0.02em; }

.chips { display: flex; flex-wrap: wrap; gap: 8px; }
.chip {
  padding: 7px 12px;
  border: 1px solid rgba(27, 42, 36, 0.18);
  border-radius: 6px;
  background: #ffffff;
  color: var(--ink);
  font-family: inherit;
  font-size: 14px;
  line-height: 1.2;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, color 0.15s ease;
}
.chip:active { border-color: var(--red); background: #f8e8e1; color: #a2361f; }
.chip:focus-visible { outline: 2px solid var(--jade); outline-offset: 2px; }

.scene-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.scene-card {
  position: relative;
  display: block;
  min-height: 96px;
  padding: 14px;
  text-align: left;
  border: 1px solid rgba(27, 42, 36, 0.14);
  border-radius: 10px;
  background: var(--card);
  color: var(--ink);
  font-family: inherit;
  cursor: pointer;
  transition: transform 0.12s ease, border-color 0.15s ease;
}
.scene-card:active { transform: translateY(1px); }
.scene-card:focus-visible { outline: 2px solid var(--jade); outline-offset: 2px; }

.scene-copy { display: flex; flex-direction: column; gap: 5px; padding-right: 40px; }
.scene-title {
  font-family: var(--serif);
  font-size: 17px;
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: 0.02em;
}
.scene-sub { font-size: 12px; line-height: 1.45; color: rgba(27, 42, 36, 0.56); }

.scene-glyph {
  position: absolute;
  top: 11px;
  right: 11px;
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  font-family: var(--serif);
  font-size: 19px;
  font-weight: 700;
  line-height: 1;
}
.scene-glyph.jade { background: #dbe8e1; color: #235849; }
.scene-glyph.mustard { background: #f3e6c8; color: #7c5711; }
.scene-glyph.red { background: #f5dcd4; color: #a2361f; }

.scene-card.featured {
  background: var(--ink);
  border-color: var(--ink);
  color: #f7f5ee;
}
.scene-card.featured .scene-sub { color: rgba(247, 245, 238, 0.68); }
.scene-card.featured .scene-glyph { background: var(--red); color: #fff7ef; }

@media (prefers-reduced-motion: reduce) {
  .chip, .scene-card { transition: none; }
}
</style>
