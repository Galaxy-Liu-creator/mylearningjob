<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import {
  ArrowRight,
  Award,
  BookOpenCheck,
  BrainCircuit,
  LineChart,
  RotateCcw,
  TrendingUp,
} from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import { useUserStore } from '@/stores/user'
import { getSubjects } from '@/api/subject'

const router = useRouter()
const userStore = useUserStore()

const chain = [
  {
    icon: BookOpenCheck,
    title: '智能题库',
    desc: '科目章节体系组织，四大题型全面覆盖。',
  },
  {
    icon: RotateCcw,
    title: '错题闭环',
    desc: '错题自动归档，循环重练直至真正掌握。',
  },
  {
    icon: TrendingUp,
    title: '学习洞察',
    desc: '正确率与学习趋势可视化，进步有据可依。',
  },
  {
    icon: Award,
    title: '认证路径',
    desc: '阶段目标层层进阶，稳步走向专业认证。',
  },
]

interface FeaturedCard {
  tag: string
  title: string
  desc: string
  theme: string
  to: string
}

/** 接口不可用/暂无学科时的静态兜底 */
const fallbackFeatured: FeaturedCard[] = [
  {
    tag: '题库',
    title: '计算机网络原理精练',
    desc: '从概述到物理层层层递进，配套答案与解析逐题吃透。',
    theme: 'theme-a',
    to: '/subjects',
  },
  {
    tag: '专题',
    title: '网络分层模型专题',
    desc: 'OSI 七层与 TCP/IP 体系结构对照拆解，构建全局视野。',
    theme: 'theme-b',
    to: '/subjects',
  },
  {
    tag: '冲刺',
    title: '章节习题混合特训',
    desc: '四种题型混合编排，仿真考场节奏。',
    theme: 'theme-c',
    to: '/subjects',
  },
]

const themes = ['theme-a', 'theme-b', 'theme-c']
const liveFeatured = ref<FeaturedCard[]>([])

const featured = computed<FeaturedCard[]>(() =>
  liveFeatured.value.length > 0 ? liveFeatured.value : fallbackFeatured,
)

// 精选内容取真实学科：启用中且有内容的学科按题量排序取前三
onMounted(async () => {
  try {
    const subjects = await getSubjects()
    liveFeatured.value = subjects
      .filter((s) => s.status === 1 && ((s.questionCount ?? 0) > 0 || (s.resourceCount ?? 0) > 0))
      .sort((a, b) => (b.questionCount ?? 0) - (a.questionCount ?? 0))
      .slice(0, 3)
      .map((s, i) => ({
        tag: (s.questionCount ?? 0) > 0 ? '题库' : '资料',
        title: s.name,
        desc:
          s.description?.trim() ||
          `已收录 ${s.questionCount ?? 0} 道题目、${s.resourceCount ?? 0} 份学习资料，随时开练。`,
        theme: themes[i % themes.length],
        to: `/subjects/${s.id}`,
      }))
  } catch {
    // 匿名拉取失败时静默回退静态内容
  }
})

const advantages = [
  {
    icon: BookOpenCheck,
    title: '体系化题库',
    desc: '按科目与章节两级组织，覆盖单选、多选、判断与大题四种题型。',
  },
  {
    icon: BrainCircuit,
    title: '即时判分与解析',
    desc: '提交即判分，逐题展开权威解析；大题支持参考答案对照自评。',
  },
  {
    icon: LineChart,
    title: '学习数据洞察',
    desc: '正确率、连续打卡与近 30 天趋势，错题自动归档反复攻坚。',
  },
]

function startJourney() {
  router.push(userStore.isLoggedIn ? '/subjects' : '/register')
}
</script>

<template>
  <div class="landing">
    <!-- ============ 英雄区 ============ -->
    <section class="hero">
      <div class="hero-texture" aria-hidden="true" />
      <div class="ea-container hero-inner">
        <h1 class="hero-title font-display fade-up" style="animation-delay: 0ms">
          提升您的智慧，<br class="hero-br" />掌握您的未来
        </h1>
        <p class="hero-sub fade-up" style="animation-delay: 80ms">
          精英学院汇聚体系化题库与深度解析，以学术的克制与专注，
          陪伴每一位认真的求知者走向卓越。
        </p>
        <div class="hero-actions fade-up" style="animation-delay: 160ms">
          <AppButton variant="gold" size="lg" @click="startJourney">
            立即开始学习
            <ArrowRight :size="18" :stroke-width="2" aria-hidden="true" />
          </AppButton>
          <RouterLink to="/subjects">
            <AppButton variant="ghost" size="lg">浏览题库</AppButton>
          </RouterLink>
        </div>
      </div>
    </section>

    <!-- ============ 亮点优势链 ============ -->
    <section class="chain" aria-label="平台亮点">
      <div class="ea-container">
        <header class="section-head">
          <h2 class="section-title font-display">为什么选择精英学院</h2>
          <p class="section-sub">从练习到认证，一条环环相扣的进步路径</p>
        </header>
        <div class="chain-flow">
          <template v-for="(node, index) in chain" :key="node.title">
            <article class="chain-node">
              <span class="chain-circle" aria-hidden="true">
                <component :is="node.icon" :size="40" :stroke-width="1.75" />
              </span>
              <h3 class="chain-title">{{ node.title }}</h3>
              <p class="chain-desc">{{ node.desc }}</p>
            </article>
            <div v-if="index < chain.length - 1" class="chain-link" aria-hidden="true">
              <svg class="link-h">
                <line class="chain-line" x1="0" y1="50%" x2="100%" y2="50%" />
              </svg>
              <svg class="link-v">
                <line class="chain-line" x1="50%" y1="0" x2="50%" y2="100%" />
              </svg>
            </div>
          </template>
        </div>
      </div>
    </section>

    <!-- ============ 精选板块 ============ -->
    <section class="featured">
      <div class="ea-container">
        <header class="section-head">
          <h2 class="section-title font-display">精选课程</h2>
          <p class="section-sub">为高阶学习者准备的进阶路径</p>
        </header>
        <div class="featured-grid">
          <RouterLink
            v-for="card in featured"
            :key="card.title"
            :to="card.to"
            class="featured-card"
            :class="card.theme"
          >
            <div class="featured-bg" aria-hidden="true" />
            <div class="featured-overlay" aria-hidden="true" />
            <div class="featured-content">
              <span class="featured-tag">{{ card.tag }}</span>
              <h3 class="featured-title font-display">{{ card.title }}</h3>
              <p class="featured-desc">{{ card.desc }}</p>
            </div>
          </RouterLink>
        </div>
      </div>
    </section>

    <!-- ============ 优势区 ============ -->
    <section class="advantages">
      <div class="ea-container">
        <header class="section-head">
          <h2 class="section-title font-display">为深度学习而设计</h2>
          <p class="section-sub">少即是多，专注成就深度</p>
        </header>
        <div class="advantage-grid">
          <article v-for="item in advantages" :key="item.title" class="advantage-item">
            <span class="advantage-icon" aria-hidden="true">
              <component :is="item.icon" :size="24" :stroke-width="1.75" />
            </span>
            <h3 class="advantage-title">{{ item.title }}</h3>
            <p class="advantage-desc">{{ item.desc }}</p>
          </article>
        </div>
      </div>
    </section>

    <!-- ============ 底部 CTA ============ -->
    <section class="bottom-cta">
      <div class="ea-container bottom-cta-inner">
        <h2 class="cta-title font-display">是时候，开始一场认真的练习了。</h2>
        <p class="cta-sub">注册即可使用全部题库与学习数据功能。</p>
        <AppButton variant="gold" size="lg" @click="startJourney">免费开始</AppButton>
      </div>
    </section>
  </div>
</template>

<style scoped>
/* ============ 英雄区 ============ */
.hero {
  position: relative;
  background:
    linear-gradient(180deg, rgba(11, 36, 34, 0.55), rgba(11, 36, 34, 0.92)),
    radial-gradient(1100px 480px at 75% -10%, rgba(42, 128, 116, 0.55), transparent 70%),
    radial-gradient(800px 420px at 12% 110%, rgba(201, 152, 69, 0.18), transparent 65%),
    var(--ink-900);
  color: var(--on-dark);
  overflow: hidden;
}

/* 图书馆图片位：CSS 几何纹理（书架律动的竖向线条 + 拱顶弧） */
.hero-texture {
  position: absolute;
  inset: 0;
  background:
    repeating-linear-gradient(90deg, rgba(242, 247, 245, 0.05) 0 2px, transparent 2px 86px),
    repeating-linear-gradient(0deg, rgba(242, 247, 245, 0.03) 0 1px, transparent 1px 64px),
    radial-gradient(640px 340px at 50% -120px, rgba(242, 247, 245, 0.07), transparent 70%);
  mask-image: linear-gradient(180deg, rgba(0, 0, 0, 0.9), rgba(0, 0, 0, 0.25));
  pointer-events: none;
}

.hero-inner {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding-top: 112px;
  padding-bottom: 128px;
}

.hero-title {
  font-size: 52px;
  line-height: 1.22;
  font-weight: 900;
  color: var(--on-dark);
  letter-spacing: 0.02em;
}

.hero-sub {
  max-width: 560px;
  margin-top: 24px;
  font-size: 17px;
  line-height: 30px;
  color: var(--on-dark-muted);
}

.hero-actions {
  display: flex;
  gap: 16px;
  margin-top: 40px;
  flex-wrap: wrap;
  justify-content: center;
}

/* ============ 亮点优势链 ============ */
.chain {
  padding: 72px 0 0;
}

.chain-flow {
  display: flex;
  align-items: flex-start;
  justify-content: center;
}

.chain-node {
  position: relative;
  z-index: 1;
  flex: 0 0 auto;
  width: 216px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.chain-circle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 120px;
  height: 120px;
  border-radius: 50%;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  box-shadow: none;
  color: var(--primary-500);
  transition:
    border-color var(--dur-base) var(--ease-out),
    box-shadow var(--dur-base) var(--ease-out);
}

/* 圆圈本体不位移，仅 hover 描边变主色 */
.chain-node:hover .chain-circle {
  border-color: var(--primary-600);
}

.chain-title {
  margin-top: 18px;
  font-size: 17px;
  font-weight: 700;
}

.chain-desc {
  margin-top: 6px;
  max-width: 192px;
  font-size: 13px;
  line-height: 21px;
  color: var(--text-500);
}

/* 节点间虚线连接：stroke-dashoffset 无限线性动画，呈"虚线行进"流动 */
.chain-link {
  flex: 1 1 0;
  min-width: 32px;
  height: 120px;
  margin: 0 -34px;
}

.chain-link svg {
  display: block;
  width: 100%;
  height: 100%;
}

.link-v {
  display: none;
}

.chain-line {
  stroke: var(--primary-500);
  stroke-opacity: 0.6;
  stroke-width: 2;
  stroke-linecap: round;
  stroke-dasharray: 6 8;
  animation: ea-chain-flow 1.2s linear infinite;
}

/* 一个周期恰好等于 dasharray 之和（6+8），保证各段相位一致、循环无缝 */
@keyframes ea-chain-flow {
  to {
    stroke-dashoffset: -14;
  }
}

@media (prefers-reduced-motion: reduce) {
  .chain-line {
    animation: none;
  }
}

/* ============ 通用 section ============ */
.section-head {
  margin-bottom: 32px;
}

.section-title {
  font-size: 30px;
  font-weight: 900;
}

.section-sub {
  margin-top: 8px;
  font-size: 15px;
  color: var(--text-500);
}

/* ============ 精选板块 ============ */
.featured {
  padding: 72px 0 24px;
}

.featured-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;
}

.featured-card {
  position: relative;
  display: block;
  min-height: 300px;
  border-radius: var(--radius-xl);
  overflow: hidden;
  isolation: isolate;
}

/* 摄影图位：深青系渐变 + 几何纹理占位 */
.featured-bg {
  position: absolute;
  inset: 0;
  z-index: -2;
  transition: transform var(--dur-slow) var(--ease-out);
}

.theme-a .featured-bg {
  background:
    repeating-linear-gradient(135deg, rgba(242, 247, 245, 0.05) 0 3px, transparent 3px 38px),
    radial-gradient(420px 300px at 80% 20%, rgba(42, 128, 116, 0.7), transparent 70%),
    linear-gradient(160deg, var(--ink-800), var(--ink-900));
}

.theme-b .featured-bg {
  background:
    repeating-linear-gradient(0deg, rgba(242, 247, 245, 0.04) 0 2px, transparent 2px 30px),
    radial-gradient(380px 280px at 18% 16%, rgba(201, 152, 69, 0.35), transparent 70%),
    linear-gradient(200deg, #123F39, var(--ink-900));
}

.theme-c .featured-bg {
  background:
    repeating-linear-gradient(45deg, rgba(242, 247, 245, 0.05) 0 2px, transparent 2px 46px),
    radial-gradient(420px 320px at 60% 110%, rgba(25, 104, 95, 0.85), transparent 72%),
    linear-gradient(180deg, var(--ink-900), #0E2F2B);
}

.featured-overlay {
  position: absolute;
  inset: 0;
  z-index: -1;
  background: linear-gradient(180deg, transparent 30%, rgba(11, 36, 34, 0.85));
}

.featured-card:hover .featured-bg {
  transform: scale(1.04);
}

.featured-content {
  position: absolute;
  left: 24px;
  right: 24px;
  bottom: 24px;
  color: var(--on-dark);
}

.featured-tag {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 12px;
  margin-bottom: 12px;
  border-radius: 999px;
  background: rgba(201, 152, 69, 0.92);
  color: #2A1D05;
  font-size: 12px;
  font-weight: 700;
}

.featured-title {
  font-size: 22px;
  font-weight: 700;
  color: var(--on-dark);
}

.featured-desc {
  margin-top: 8px;
  font-size: 13px;
  line-height: 21px;
  color: var(--on-dark-muted);
}

/* ============ 优势区 ============ */
.advantages {
  padding: 72px 0;
}

.advantage-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 24px;
}

.advantage-item {
  padding: 28px 28px 28px 0;
  background: transparent;
  border: none;
  border-radius: 0;
  box-shadow: none;
  border-top: 2px solid var(--primary-600);
}

.advantage-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 52px;
  border-radius: 50%;
  background: var(--primary-100);
  color: var(--primary-600);
  margin-bottom: 18px;
}

.advantage-title {
  font-size: 18px;
  margin-bottom: 8px;
}

.advantage-desc {
  font-size: 14px;
  line-height: 24px;
  color: var(--text-500);
}

/* ============ 底部 CTA ============ */
.bottom-cta {
  background:
    radial-gradient(700px 320px at 50% 0%, rgba(42, 128, 116, 0.4), transparent 70%),
    var(--ink-900);
  color: var(--on-dark);
}

.bottom-cta-inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 80px 24px;
}

.cta-title {
  font-size: 32px;
  font-weight: 900;
  color: var(--on-dark);
}

.cta-sub {
  margin: 14px 0 28px;
  color: var(--on-dark-muted);
}

/* ============ 响应式 ============ */
@media (max-width: 1024px) {
  .hero-title { font-size: 42px; }
}

@media (max-width: 768px) {
  .hero-inner { padding-top: 72px; padding-bottom: 96px; }
  .hero-title { font-size: 32px; }
  .hero-br { display: none; }
  .featured-grid,
  .advantage-grid { grid-template-columns: 1fr; }
  .featured-card { min-height: 220px; }

  /* 优势链改纵向，连接线换竖直虚线段（同样流动） */
  .chain-flow {
    flex-direction: column;
    align-items: center;
  }
  .chain-node { width: auto; }
  .chain-link {
    flex: 0 0 auto;
    width: 120px;
    height: 48px;
    min-width: 0;
    margin: 14px 0;
  }
  .link-h { display: none; }
  .link-v { display: block; }
}
</style>
