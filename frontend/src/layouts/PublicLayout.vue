<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, RouterView, useRoute } from 'vue-router'
import PublicHeader from '@/components/PublicHeader.vue'

const route = useRoute()
const showFooter = computed(() => route.meta.showSiteFooter === true)
</script>

<template>
  <div class="public-layout" :class="{ 'has-workspace': route.path.startsWith('/subjects') }">
    <PublicHeader />

    <main class="site-main">
      <RouterView v-slot="{ Component }">
        <Transition name="page" mode="out-in">
          <component :is="Component" />
        </Transition>
      </RouterView>
    </main>

    <footer v-if="showFooter" class="site-footer">
      <div class="ea-container footer-inner">
        <div class="footer-brand">
          <p class="footer-logo font-display">精英学院</p>
          <p class="footer-slogan">以知识拓宽视野，以积累成就成长。<br />为认真的求知者打造的学习空间。</p>
        </div>
        <nav class="footer-col" aria-label="产品">
          <h4>产品</h4>
          <RouterLink to="/subjects">学科中心</RouterLink>
          <RouterLink to="/study/dashboard">学习中心</RouterLink>
          <RouterLink to="/study/wrong-book">错题本</RouterLink>
        </nav>
        <nav class="footer-col" aria-label="学习">
          <h4>学习</h4>
          <RouterLink to="/study/records">学习记录</RouterLink>
          <RouterLink to="/study/favorites">我的收藏</RouterLink>
          <RouterLink to="/settings/profile">个人设置</RouterLink>
        </nav>
        <nav class="footer-col" aria-label="开始学习">
          <h4>开始学习</h4>
          <RouterLink to="/register">创建账号</RouterLink>
          <RouterLink to="/login">登录学院</RouterLink>
          <RouterLink to="/import/upload">资料入库</RouterLink>
        </nav>
      </div>
      <div class="ea-container footer-bottom">
        <p>© 2026 EliteAcademy 精英学院 · 提升您的智慧，掌握您的未来</p>
      </div>
    </footer>
  </div>
</template>

<style scoped>
.public-layout { --text-500: #58716b; }
html.dark .public-layout { --text-500: #89a19b; }
.public-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

.site-main {
  flex: 1;
}

.public-layout.has-workspace :deep(.entry-header) { position: sticky; top: 0; z-index: 20; }
.public-layout.has-workspace :deep(.entry-nav a.router-link-active) { color: var(--primary-700); font-weight: 700; text-decoration: underline; text-decoration-thickness: 2px; text-underline-offset: 27px; }

/* ---------- 页脚 ---------- */
.site-footer {
  background: var(--bg-page);
  color: var(--text-700);
  border-top: 1px solid var(--border-200);
  margin-top: 0;
}

.footer-inner {
  display: grid;
  grid-template-columns: 1.6fr repeat(3, 1fr);
  gap: 40px;
  padding: 64px 24px 40px;
}

.footer-logo {
  font-size: 24px;
  font-weight: 900;
  color: var(--text-900);
  margin-bottom: 12px;
}

.footer-slogan {
  font-size: 14px;
  line-height: 24px;
  color: var(--text-500);
}

.footer-col {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.footer-col h4 {
  color: var(--text-900);
  font-size: 14px;
  letter-spacing: 0.1em;
  margin-bottom: 4px;
}

.footer-col a {
  font-size: 14px;
  color: var(--text-500);
  transition: color var(--dur-fast) var(--ease-out);
}

.footer-col a:hover { color: var(--accent-500); }

.footer-bottom {
  border-top: 1px solid var(--border-200);
  padding-top: 20px;
  padding-bottom: 28px;
  font-size: 13px;
  color: var(--text-500);
}

@media (max-width: 768px) {
  .main-nav { display: none; }
  .footer-inner { grid-template-columns: 1fr 1fr; padding-top: 48px; }
}
</style>
