import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useUserStore } from '@/stores/user'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    component: () => import('@/layouts/PublicLayout.vue'),
    children: [
      {
        path: '',
        name: 'landing',
        component: () => import('@/views/LandingView.vue'),
        // showSiteFooter：营销页专属的产品介绍页脚；功能页（学科中心等）不声明则不渲染，主体占满视口
        meta: { title: '精英学院 EliteAcademy', showSiteFooter: true },
      },
      {
        path: 'bank',
        name: 'bank',
        // 题库已合并入「学科中心」：保留路径并重定向，避免旧链接 404
        redirect: '/subjects',
      },
    ],
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/auth/LoginView.vue'),
    meta: { title: '登录 — 精英学院' },
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/auth/RegisterView.vue'),
    meta: { title: '注册 — 精英学院' },
  },
  {
    path: '/study',
    component: () => import('@/layouts/StudyLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      { path: '', redirect: '/study/dashboard' },
      {
        path: 'dashboard',
        name: 'study-dashboard',
        component: () => import('@/views/study/DashboardView.vue'),
        meta: { title: '学习总览' },
      },
      {
        path: 'favorites',
        name: 'study-favorites',
        component: () => import('@/views/study/FavoritesView.vue'),
        meta: { title: '我的收藏' },
      },
      {
        path: 'wrong-book',
        name: 'study-wrong-book',
        component: () => import('@/views/study/WrongBookView.vue'),
        meta: { title: '错题本' },
      },
      {
        path: 'wrong-book/set/:taskId',
        name: 'study-wrong-set',
        component: () => import('@/views/study/WrongSetDetailView.vue'),
        meta: { title: '套题错题' },
      },
      {
        path: 'review',
        name: 'study-review',
        component: () => import('@/views/study/ReviewView.vue'),
        meta: { title: '今日复习' },
      },
      {
        path: 'records',
        name: 'study-records',
        component: () => import('@/views/study/RecordsView.vue'),
        meta: { title: '学习记录' },
      },
      {
        path: 'records/set/:taskId',
        name: 'study-record-set',
        component: () => import('@/views/study/RecordSetDetailView.vue'),
        meta: { title: '套题记录' },
      },
      {
        // 旧个人设置页：整体迁移至 /settings/*，按 tab 参数兼容跳转
        path: 'profile',
        redirect: (to) => {
          const tab = to.query.tab
          if (tab === 'security' || tab === 'binding') return { path: '/settings/security', query: {} }
          if (tab === 'preference') return { path: '/settings/preference', query: {} }
          return { path: '/settings/profile', query: {} }
        },
      },
    ],
  },
  {
    path: '/settings',
    component: () => import('@/layouts/SettingsLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      { path: '', redirect: '/settings/profile' },
      {
        path: 'profile',
        name: 'settings-profile',
        component: () => import('@/views/settings/ProfileSettings.vue'),
        meta: { title: '个人资料' },
      },
      {
        path: 'security',
        name: 'settings-security',
        component: () => import('@/views/settings/SecuritySettings.vue'),
        meta: { title: '账号与安全' },
      },
      {
        path: 'preference',
        name: 'settings-preference',
        component: () => import('@/views/settings/PreferenceSettings.vue'),
        meta: { title: '偏好设置' },
      },
    ],
  },
  {
    path: '/practice',
    component: () => import('@/layouts/ExamLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      {
        path: '',
        name: 'practice',
        component: () => import('@/views/practice/PracticeView.vue'),
        meta: { title: '随堂练习' },
      },
      {
        path: 'result',
        name: 'practice-result',
        component: () => import('@/views/practice/ResultView.vue'),
        meta: { title: '练习结果' },
      },
    ],
  },
  {
    path: '/admin',
    component: () => import('@/layouts/AdminLayout.vue'),
    meta: { requiresAuth: true, roles: ['ROLE_ADMIN'] },
    children: [
      { path: '', redirect: '/admin/dashboard' },
      {
        path: 'dashboard',
        name: 'admin-dashboard',
        component: () => import('@/views/admin/AdminDashboardView.vue'),
        meta: { title: '数据看板' },
      },
      {
        path: 'questions',
        name: 'admin-questions',
        component: () => import('@/views/admin/AdminQuestionsView.vue'),
        meta: { title: '题目管理' },
      },
      {
        path: 'categories',
        name: 'admin-categories',
        component: () => import('@/views/admin/AdminCategoriesView.vue'),
        meta: { title: '分类管理' },
      },
      {
        path: 'question-sets',
        name: 'admin-question-sets',
        component: () => import('@/views/admin/AdminQuestionSetsView.vue'),
        meta: { title: '套题管理' },
      },
      {
        path: 'import-reviews',
        name: 'admin-import-reviews',
        component: () => import('@/views/admin/AdminImportReviewsView.vue'),
        meta: { title: '导入审核' },
      },
      {
        path: 'users',
        name: 'admin-users',
        component: () => import('@/views/admin/AdminUsersView.vue'),
        meta: { title: '用户管理' },
      },
    ],
  },
  {
    // 题库共建：全体登录用户均可上传资料（管理员显示后台布局，用户显示学习布局）
    path: '/import',
    component: () => import('@/layouts/ImportLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      { path: '', redirect: '/import/upload' },
      {
        path: 'upload',
        name: 'import-upload',
        component: () => import('@/views/import/ImportUploadView.vue'),
        meta: { title: '上传资料' },
      },
      {
        path: ':taskId/preview',
        name: 'import-preview',
        component: () => import('@/views/import/ImportPreviewView.vue'),
        meta: { title: '导入预览' },
      },
    ],
  },
  {
    path: '/subjects',
    component: () => import('@/layouts/PublicLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      {
        path: '',
        name: 'subjects',
        component: () => import('@/views/subject/SubjectHomeView.vue'),
        meta: { title: '学科中心' },
      },
    ],
  },
  {
    // 课程独立全屏工作区：脱离全局顶栏与全站侧栏，进入课程即完全聚焦当前学科
    path: '/subjects/:subjectId',
    component: () => import('@/views/subject/SubjectDetailView.vue'),
    meta: { requiresAuth: true, title: '学科详情' },
    children: [
      {
        path: '',
        redirect: (to) => `/subjects/${to.params.subjectId}/resources`,
      },
      {
        path: 'resources',
        name: 'subject-resources',
        component: () => import('@/views/subject/SubjectResourcesView.vue'),
        meta: { title: '学习资源' },
      },
      {
        path: 'resources/:resourceId',
        name: 'subject-resource-detail',
        component: () => import('@/views/resource/ResourceDetailView.vue'),
        meta: { title: '资源详情' },
      },
      {
        path: 'questions',
        name: 'subject-questions',
        component: () => import('@/views/subject/SubjectQuestionsView.vue'),
        meta: { title: '题库' },
      },
      {
        path: 'sets/:taskId',
        name: 'subject-set-browse',
        component: () => import('@/views/subject/SubjectSetBrowseView.vue'),
        meta: { title: '套题详情' },
      },
      {
        path: 'assistant',
        name: 'subject-assistant',
        component: () => import('@/views/subject/SubjectAssistantView.vue'),
        meta: { title: 'AI 助教' },
      },
      {
        // 随机练习已合并入学科「题库」：保留旧路径兼容重定向并自动唤起随机练习弹窗
        path: 'practice',
        name: 'subject-practice',
        redirect: (to) => ({
          path: `/subjects/${to.params.subjectId}/questions`,
          query: {
            random: '1',
            ...(to.query.setId ? { setId: String(to.query.setId) } : {}),
          },
        }),
      },
      {
        path: 'wrong-book',
        name: 'subject-wrong-book',
        component: () => import('@/views/subject/SubjectWrongBookView.vue'),
        meta: { title: '错题本' },
      },
      {
        path: 'wrong-book/set/:taskId',
        name: 'subject-wrong-set',
        component: () => import('@/views/study/WrongSetDetailView.vue'),
        meta: { title: '套题错题' },
      },
      {
        path: 'records',
        name: 'subject-records',
        component: () => import('@/views/subject/SubjectRecordsView.vue'),
        meta: { title: '学习记录' },
      },
      {
        path: 'records/set/:taskId',
        name: 'subject-record-set',
        component: () => import('@/views/study/RecordSetDetailView.vue'),
        meta: { title: '套题记录' },
      },
    ],
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/views/ForbiddenView.vue'),
    meta: { title: '无权访问' },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面不存在' },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    // 学科中心：在同一学科的子标签（学习资源/题库/随机练习…）之间切换时保持滚动位置，
    // 不回弹到页面顶部，提升浏览连续性。
    if (to.params.subjectId && to.params.subjectId === from.params.subjectId) {
      return false
    }
    return { top: 0 }
  },
})

router.beforeEach((to) => {
  const userStore = useUserStore()

  // 未登录访问受保护页 → 登录页并携带 redirect
  if (to.matched.some((r) => r.meta.requiresAuth) && !userStore.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  // 生产引导管理员必须先修改一次性密码，其他业务页面暂不可访问。
  if (userStore.isLoggedIn && userStore.userInfo?.mustChangePassword && to.name !== 'settings-security') {
    return { name: 'settings-security', query: { forcePasswordChange: '1' } }
  }

  // 已登录访问登录/注册页 → 按角色落地
  if ((to.name === 'login' || to.name === 'register') && userStore.isLoggedIn) {
    return userStore.isAdmin ? '/admin' : '/study'
  }

  // 角色校验
  const requiredRoles = to.matched
    .map((r) => r.meta.roles as string[] | undefined)
    .find((roles) => Array.isArray(roles) && roles.length > 0)
  if (requiredRoles && !requiredRoles.includes(userStore.userInfo?.role ?? '')) {
    return '/403'
  }

  return true
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 精英学院 EliteAcademy` : '精英学院 EliteAcademy'
})

export default router
