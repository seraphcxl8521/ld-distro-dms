import { createRouter, createWebHistory, type RouteMeta, type RouteRecordRaw } from 'vue-router'
import { hasPermission } from '@/utils/permission'
import { usePlatformAuthStore } from '@/stores/platformAuth'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { useAppStore } from '@/stores/app'
import { platformRoutes } from './modules/platform'
import { distributorRoutes } from './modules/distributor'
import { orderRoutes } from './modules/order'
import { commissionRoutes } from './modules/commission'
import { settlementRoutes } from './modules/settlement'
import { systemRoutes } from './modules/system'

/** 路由 meta 约定：channel 标识通道，tenant 端 permission 由全局守卫校验 */
declare module 'vue-router' {
  interface RouteMeta {
    channel?: 'platform' | 'tenant'
    title?: string
    permission?: string | string[]
    menuGroup?: string
    /** 不在侧边栏展示（如规则新建/编辑子页面） */
    hidden?: boolean
    /** 子页面高亮的侧边栏菜单名 */
    activeMenu?: string
  }
}

const CHANNEL_LOGIN_PATH = {
  platform: '/platform/login',
  tenant: '/tenant/login',
} as const

const CHANNEL_HOME_PATH = {
  platform: '/platform/tenants',
  tenant: '/tenant/workbench',
} as const

const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/tenant/login' },
  {
    path: '/platform/login',
    name: 'platform-login',
    component: () => import('@/views/auth/PlatformLoginView.vue'),
    meta: { title: '平台端登录' },
  },
  {
    path: '/tenant/login',
    name: 'tenant-login',
    component: () => import('@/views/auth/TenantLoginView.vue'),
    meta: { title: '租户端登录' },
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/views/error/ForbiddenView.vue'),
    meta: { title: '无权限访问' },
  },
  {
    path: '/404',
    name: 'not-found',
    component: () => import('@/views/error/NotFoundView.vue'),
    meta: { title: '页面不存在' },
  },
  {
    path: '/platform',
    component: () => import('@/layouts/AdminLayout.vue'),
    redirect: CHANNEL_HOME_PATH.platform,
    children: platformRoutes,
  },
  {
    path: '/tenant',
    component: () => import('@/layouts/AdminLayout.vue'),
    redirect: CHANNEL_HOME_PATH.tenant,
    children: [
      {
        path: 'workbench',
        name: 'tenant-workbench',
        component: () => import('@/views/PlaceholderView.vue'),
        meta: { channel: 'tenant', title: '运营工作台' },
      },
      ...distributorRoutes,
      ...orderRoutes,
      ...commissionRoutes,
      ...settlementRoutes,
      ...systemRoutes,
    ],
  },
  { path: '/:pathMatch(.*)*', name: 'not-found-catch-all', redirect: '/404' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

/** 仅接受站内绝对路径，避免开放重定向 */
function resolveRedirect(value: unknown): string | null {
  if (typeof value !== 'string') return null
  if (!value.startsWith('/') || value.startsWith('//')) return null
  return value
}

router.beforeEach(async (to) => {
  const platformAuth = usePlatformAuthStore()
  const tenantAuth = useTenantAuthStore()
  const appStore = useAppStore()

  if (to.meta.channel === 'platform') {
    appStore.setChannel('platform')
    if (!platformAuth.isAuthenticated) {
      return { path: CHANNEL_LOGIN_PATH.platform, query: { redirect: to.fullPath } }
    }
    if (!platformAuth.admin) {
      try {
        await platformAuth.fetchMe()
      } catch {
        // 会话失效时 http 拦截器已清理 Token，回登录页保留原目标地址
        return { path: CHANNEL_LOGIN_PATH.platform, query: { redirect: to.fullPath } }
      }
    }
    return true
  }

  if (to.meta.channel === 'tenant') {
    appStore.setChannel('tenant')
    if (!tenantAuth.isAuthenticated) {
      return { path: CHANNEL_LOGIN_PATH.tenant, query: { redirect: to.fullPath } }
    }
    if (!tenantAuth.user) {
      try {
        await tenantAuth.fetchMe()
      } catch {
        return { path: CHANNEL_LOGIN_PATH.tenant, query: { redirect: to.fullPath } }
      }
    }
    if (!hasPermission(tenantAuth.permissions, to.meta.permission)) {
      return { path: '/403', query: { from: to.fullPath } }
    }
    return true
  }

  return true
})

router.afterEach((to) => {
  document.title = `${to.meta.title ?? '管理后台'} - ld-distro-dms`
})

export { CHANNEL_HOME_PATH, CHANNEL_LOGIN_PATH, resolveRedirect }
export default router
