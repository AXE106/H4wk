import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import ConsoleLayout from '@/layouts/ConsoleLayout.vue'
import { TOKEN_KEY } from '@/utils/request'
import { useUserStore } from '@/stores/user'
import { PAGE_DEFINITIONS, PAGE_PERMISSION, type PageKind, type PageDefinition } from '@/config/pages'

/**
 * 页面权限由 PAGE_PERMISSION 统一映射。路由元数据声明 PageKind，
 * 菜单、工作区入口和路由守卫共用权限键；后端仍独立鉴权。
 */
const consoleChildren: RouteRecordRaw[] = (Object.entries(PAGE_DEFINITIONS) as [PageKind, PageDefinition][])
  .map(([pageKind, page]) => ({
    path: page.path.slice(1),
    name: page.routeName,
    // 子路由只提供元数据；页面内容由 ConsoleLayout 的工作区标签承载。
    component: { render: () => null },
    meta: { title: page.title, pageKind, scope: page.scope }
  }))

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/LoginView.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/403',
    name: 'Forbidden',
    component: () => import('@/views/error/ErrorView.vue'),
    props: { kind: 'forbidden' },
    meta: { public: true, title: '无访问权限' }
  },
  {
    path: '/404',
    name: 'NotFound',
    component: () => import('@/views/error/ErrorView.vue'),
    props: { kind: 'not-found' },
    meta: { public: true, title: '页面不存在' }
  },
  {
    path: '/',
    component: ConsoleLayout,
    redirect: '/workbench',
    children: consoleChildren
  },
  { path: '/:pathMatch(.*)*', name: 'CatchAll', redirect: '/404' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach(async (to) => {
  const token = localStorage.getItem(TOKEN_KEY)
  const userStore = useUserStore()

  // 1. 公开页面：已登录用户不再停留在登录页
  if (to.meta.public) {
    if (to.name === 'Login' && token) return { path: '/workbench' }
    return true
  }

  // 2. 未登录：跳转登录页并保留目标地址
  if (!token) {
    return { name: 'Login', query: { redirect: to.fullPath } }
  }

  // 3. 已登录但用户资料未加载：先拉取（刷新深层路由 / 直接打开 URL 的关键）
  if (!userStore.profile) {
    try {
      await userStore.loadProfile()
    } catch {
      // loadProfile 内部已清理本地状态，重定向到登录页
      return { name: 'Login', query: { redirect: to.fullPath } }
    }
  }

  // 4. 权限校验：路由显式声明 PageKind，避免 route name 与权限表键不一致。
  const pageKind = typeof to.meta.pageKind === 'string' ? to.meta.pageKind as PageKind : undefined
  if (pageKind && Object.prototype.hasOwnProperty.call(PAGE_PERMISSION, pageKind)) {
    const requiredPermissions = PAGE_PERMISSION[pageKind]
    if (!requiredPermissions.every(permission => userStore.can(permission))) {
      return { name: 'Forbidden' }
    }
  }

  return true
})

export default router
