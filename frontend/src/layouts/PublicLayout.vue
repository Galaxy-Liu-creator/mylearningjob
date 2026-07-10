<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { GraduationCap, LogOut, Grid, Moon, Sun } from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { usePreferenceStore } from '@/stores/preference'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const preferenceStore = usePreferenceStore()
const scrolled = ref(false)

// 产品介绍页脚仅营销页（首页）渲染；学科中心等功能页不渲染，让主体内容占满视口
const showFooter = computed(() => route.meta.showSiteFooter === true)

function onScroll() {
  scrolled.value = window.scrollY > 8
}

onMounted(() => {
  window.addEventListener('scroll', onScroll, { passive: true })
  onScroll()
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
})

async function handleLogout() {
  await userStore.logout()
  router.push('/')
}
</script>

<template>
  <div class="public-layout">
    <header class="site-header" :class="{ 'is-scrolled': scrolled }">
      <div class="ea-container header-inner">
        <RouterLink to="/" class="brand" aria-label="精英学院 首页">
          <span class="brand-mark" aria-hidden="true"><GraduationCap :size="20" :stroke-width="1.75" /></span>
          <span class="brand-text">
            <strong class="font-display">精英学院</strong>
            <small>EliteAcademy</small>
          </span>
        </RouterLink>

        <nav class="main-nav" aria-label="主导航">
          <RouterLink to="/" class="nav-link">首页</RouterLink>
          <RouterLink to="/subjects" class="nav-link">学科中心</RouterLink>
          <RouterLink to="/study/dashboard" class="nav-link">学习中心</RouterLink>
        </nav>

        <div class="header-actions">
          <button
            type="button"
            class="theme-toggle"
            :aria-label="preferenceStore.effectiveDark ? '切换到日间模式' : '切换到夜间模式'"
            @click="preferenceStore.toggleDark()"
          >
            <Sun v-if="preferenceStore.effectiveDark" :size="18" :stroke-width="1.75" />
            <Moon v-else :size="18" :stroke-width="1.75" />
          </button>
          <template v-if="userStore.isLoggedIn">
            <RouterLink :to="userStore.isAdmin ? '/admin' : '/study/dashboard'" class="user-chip">
              <span class="user-avatar" aria-hidden="true">{{ userStore.displayName.slice(0, 1) }}</span>
              <span class="user-name">{{ userStore.displayName }}</span>
            </RouterLink>
            <button type="button" class="logout-btn" aria-label="退出登录" @click="handleLogout">
              <LogOut :size="18" :stroke-width="1.75" />
            </button>
          </template>
          <template v-else>
            <RouterLink to="/login" class="login-link">登录</RouterLink>
            <RouterLink to="/register" class="register-btn">免费注册</RouterLink>
          </template>
        </div>
      </div>
    </header>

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
          <p class="footer-slogan">学术、沉静、克制的奢华。<br />为真正的求知者打造的练习场。</p>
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
          <RouterLink to="/study/profile">个人设置</RouterLink>
        </nav>
        <nav class="footer-col" aria-label="关于">
          <h4>关于</h4>
          <a href="#" @click.prevent>关于我们</a>
          <a href="#" @click.prevent>联系方式</a>
          <a href="#" @click.prevent>服务条款</a>
        </nav>
      </div>
      <div class="ea-container footer-bottom">
        <p>© 2026 EliteAcademy 精英学院 · 提升您的智慧，掌握您的未来</p>
      </div>
    </footer>
  </div>
</template>

<style scoped>
.public-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

/* ---------- 顶部导航 ---------- */
.site-header {
  position: sticky;
  top: 0;
  z-index: 10;
  background: rgba(255, 255, 255, 0.92);
  border-bottom: 1px solid transparent;
  transition: border-color var(--dur-base) var(--ease-out), backdrop-filter var(--dur-base) var(--ease-out);
}

html.dark .site-header {
  background: rgba(11, 25, 23, 0.92); /* --bg-page 同色系半透明 */
}

.site-header.is-scrolled {
  border-bottom-color: var(--border-200);
  backdrop-filter: blur(10px);
}

.header-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 68px;
  gap: 24px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  color: var(--text-900);
}

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  background: var(--ink-900);
  color: var(--accent-500);
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.1;
}

.brand-text strong {
  font-size: 18px;
  font-weight: 900;
}

.brand-text small {
  font-size: 10px;
  letter-spacing: 0.16em;
  text-transform: uppercase;
  color: var(--text-500);
}

.main-nav {
  display: flex;
  gap: 32px;
}

.nav-link {
  position: relative;
  font-size: 15px;
  font-weight: 500;
  color: var(--text-700);
  padding: 6px 0;
  transition: color var(--dur-fast) var(--ease-out);
}

.nav-link:hover {
  color: var(--primary-600);
}

.nav-link.router-link-active {
  color: var(--primary-600);
}

.nav-link.router-link-active::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -2px;
  height: 2px;
  border-radius: 2px;
  background: var(--primary-600);
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 16px;
}

.theme-toggle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  color: var(--text-500);
  transition: all var(--dur-fast) var(--ease-out);
}

.theme-toggle:hover {
  color: var(--primary-600);
  background: var(--primary-50);
}

.login-link {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-700);
}

.login-link:hover { color: var(--primary-600); }

.register-btn {
  display: inline-flex;
  align-items: center;
  height: 40px;
  padding: 0 20px;
  border-radius: var(--radius-md);
  background: var(--primary-600);
  color: #fff;
  font-size: 14px;
  font-weight: 500;
  transition: background-color var(--dur-fast) var(--ease-out), transform var(--dur-fast) var(--ease-out), box-shadow var(--dur-fast) var(--ease-out);
}

.register-btn:hover {
  background: var(--primary-700);
  transform: translateY(-1px);
  box-shadow: var(--shadow-lift);
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 12px 4px 4px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  color: var(--text-900);
  transition: background-color var(--dur-fast) var(--ease-out);
}

.user-chip:hover { background: var(--primary-50); }

.user-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: var(--primary-600);
  color: #fff;
  font-size: 13px;
  font-weight: 700;
}

.user-name { font-size: 14px; font-weight: 500; }

.logout-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: var(--radius-sm);
  color: var(--text-500);
  transition: color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}

.logout-btn:hover {
  color: var(--danger-600);
  background: var(--danger-50);
}

.site-main {
  flex: 1;
}

/* ---------- 页脚 ---------- */
.site-footer {
  background: var(--ink-900);
  color: var(--on-dark);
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
  color: var(--on-dark);
  margin-bottom: 12px;
}

.footer-slogan {
  font-size: 14px;
  line-height: 24px;
  color: var(--on-dark-muted);
}

.footer-col {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.footer-col h4 {
  color: var(--on-dark);
  font-size: 14px;
  letter-spacing: 0.1em;
  margin-bottom: 4px;
}

.footer-col a {
  font-size: 14px;
  color: var(--on-dark-muted);
  transition: color var(--dur-fast) var(--ease-out);
}

.footer-col a:hover { color: var(--accent-500); }

.footer-bottom {
  border-top: 1px solid rgba(242, 247, 245, 0.12);
  padding-top: 20px;
  padding-bottom: 28px;
  font-size: 13px;
  color: var(--on-dark-muted);
}

@media (max-width: 768px) {
  .main-nav { display: none; }
  .footer-inner { grid-template-columns: 1fr 1fr; padding-top: 48px; }
}
</style>
