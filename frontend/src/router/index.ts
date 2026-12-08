import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore, ensureSession, TOKEN_KEY, REFRESH_KEY } from '@/stores/auth'
import { useI18nStore } from '@/stores/i18n'
import { isIntroductionEnabled } from '@/config/introduction'

/**
 * Landing path after login / on the root route. On local + dev the
 * Introduction page is shown ONCE per session (sessionStorage flag set by
 * IntroductionView on mount) — afterwards the user lands on Home normally.
 */
export function landingPath(): string {
  if (isIntroductionEnabled() && !sessionStorage.getItem('ax-intro-seen')) {
    return '/introduction'
  }
  return '/home'
}

// Khung cố định (07/12/2026): meta.frame quyết định cách cuộn trong card
// nội dung — 'dense' màn bảng (trên/dưới cố định, bảng cuộn giữa),
// 'split' hai cột cuộn riêng (AI News, Skill Market), 'light' cuộn cả
// card như trang thường (Home, Settings, Introduction). AppShell đọc
// meta này; màn mới BẮT BUỘC khai frame (mặc định 'light').
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      redirect: () => landingPath(),
    },
    // Guest (unauthenticated) routes
    {
      path: '/login',
      name: 'login',
      component: () => import('@/features/auth/views/LoginView.vue'),
      meta: { requiresGuest: true },
    },
    {
      path: '/register',
      name: 'register',
      component: () => import('@/features/auth/views/RegisterView.vue'),
      meta: { requiresGuest: true },
    },
    {
      path: '/forgot-password',
      name: 'forgot-password',
      component: () => import('@/features/auth/views/ForgotPasswordView.vue'),
      meta: { requiresGuest: true },
    },
    {
      path: '/reset-password',
      name: 'reset-password',
      component: () => import('@/features/auth/views/ResetPasswordView.vue'),
      meta: { requiresGuest: true },
    },
    // Authenticated routes (wrapped in AppShell)
    {
      path: '/home',
      name: 'home',
      component: () => import('@/features/home/views/HomeView.vue'),
      meta: { requiresAuth: true, frame: 'light' },
    },
    {
      path: '/skills',
      name: 'skills',
      component: () => import('@/features/skills/views/SkillManagementView.vue'),
      meta: { requiresAuth: true, frame: 'dense' },
    },
    {
      path: '/ai-news',
      name: 'ai-news',
      component: () => import('@/features/ai-news/views/AiNewsView.vue'),
      meta: { requiresAuth: true, frame: 'split' },
    },
    {
      path: '/skill-market',
      name: 'skill-market',
      component: () => import('@/features/skill-market/views/SkillRequestManagementView.vue'),
      meta: { requiresAuth: true, frame: 'split' },
    },
    {
      path: '/skill-market/:id',
      name: 'skill-market-detail',
      component: () => import('@/features/skill-market/views/SkillRequestDetailView.vue'),
      meta: { requiresAuth: true, frame: 'split' },
    },
    {
      path: '/contributors/:userId',
      name: 'contributor-profile',
      component: () => import('@/features/users/views/ContributorProfileView.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/ai-tools',
      name: 'ai-tools',
      component: () => import('@/features/ai-tools/views/AiToolManagementView.vue'),
      meta: { requiresAuth: true, frame: 'dense' },
    },
    {
      path: '/mcps',
      name: 'mcps',
      component: () => import('@/features/mcp/views/McpManagementView.vue'),
      meta: { requiresAuth: true, frame: 'dense' },
    },
    {
      path: '/users',
      name: 'users',
      component: () => import('@/features/users/views/UserManagementView.vue'),
      meta: { requiresAuth: true, requiresAdmin: true, frame: 'dense' },
    },
    {
      path: '/organizations',
      name: 'organizations',
      component: () => import('@/features/orgs/views/OrganizationManagementView.vue'),
      meta: { requiresAuth: true, requiresAdmin: true, frame: 'dense' },
    },
    {
      path: '/feedback',
      name: 'feedback',
      component: () => import('@/features/feedback/views/FeedbackManagementView.vue'),
      meta: { requiresAuth: true, requiresAdmin: true, frame: 'dense' },
    },
    {
      path: '/translations',
      name: 'translations',
      component: () => import('@/features/translations/views/TranslationManagementView.vue'),
      meta: { requiresAuth: true, requiresAdmin: true, frame: 'dense' },
    },
    {
      path: '/gamification',
      name: 'gamification',
      component: () => import('@/features/gamification/views/MyPointsView.vue'),
      meta: { requiresAuth: true, frame: 'light' },
    },
    {
      path: '/admin/bounty-disputes',
      name: 'admin-bounty-disputes',
      component: () => import('@/features/gamification/views/AdminBountyDisputesView.vue'),
      meta: { requiresAuth: true, requiresAdmin: true, frame: 'dense' },
    },
    {
      path: '/settings',
      name: 'settings',
      component: () => import('@/features/users/views/SettingsView.vue'),
      meta: { requiresAuth: true, frame: 'light' },
    },
    {
      path: '/introduction',
      name: 'introduction',
      component: () => import('@/features/app/IntroductionView.vue'),
      meta: { requiresAuth: true, frame: 'light' },
    },
    {
      path: '/access-denied',
      name: 'access-denied',
      component: () => import('@/features/app/AccessDeniedView.vue'),
      meta: { requiresAuth: true, frame: 'light' },
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: '/home',
    },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()

  // Resolve the session FIRST so the i18n fetch below runs with a valid
  // token. An expired access token is silently refreshed so the user is
  // not bounced to /home first.
  //
  // When the destination is a guest page (e.g. /login) and a token exists,
  // force a server-side verification (refresh) BEFORE redirecting to /home.
  // A stale/blacklisted token (e.g. after logout) must not render Home first
  // and then bounce back to login — the login page must appear directly.
  if (auth.isAuthenticated) {
    const ok = await ensureSession(!!to.meta.requiresGuest)
    if (ok) {
      auth.token = localStorage.getItem(TOKEN_KEY) ?? auth.token
      auth.refreshToken = localStorage.getItem(REFRESH_KEY) ?? auth.refreshToken
    } else {
      auth.clearSession()
    }
  }

  // Load i18n preferences + messages BEFORE rendering: the first render
  // must already have the full message set, otherwise a brief flash of raw
  // i18n keys is visible (stale/empty cache). init() is idempotent for
  // successful bootstraps; a failed one (e.g. 401 before login) is
  // retried on the next navigation.
  if (to.meta.requiresAuth || to.meta.requiresGuest) {
    const i18n = useI18nStore()
    await i18n.init()
  }

  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  if (to.meta.requiresGuest && auth.isAuthenticated) {
    return landingPath()
  }

  if (to.meta.requiresAdmin && !auth.isAdmin) {
    return { name: 'access-denied' }
  }
})

export default router
