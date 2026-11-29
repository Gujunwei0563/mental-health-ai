<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { isGuest } from '@/api/request'
import { APP_NAME, APP_SLOGAN } from '@/config'

const navItems = [
  { name: 'chat', label: 'AI 陪伴对话', icon: 'ChatDotRound', desc: '随时说，我在听' },
  { name: 'assessment', label: '心理测评', icon: 'DataAnalysis', desc: '6 个权威量表' },
  { name: 'knowledge', label: '知识科普', icon: 'Reading', desc: '看得懂的心理学科普' },
  { name: 'emotion', label: '情绪打卡', icon: 'Sunny', desc: '每天 30 秒记录' },
  { name: 'profile', label: '个人中心', icon: 'User', desc: '数据与设置' },
]

const app = useAppStore()
const user = useUserStore()
const route = useRoute()
const router = useRouter()

// 游客只能看可浏览内容，隐藏纯个人数据模块（情绪打卡、个人中心）
const visibleNavItems = computed(() =>
  isGuest() ? navItems.filter((i) => ['chat', 'assessment', 'knowledge'].includes(i.name)) : navItems,
)

const activeName = computed(() => {
  const name = route.name
  if (name === 'assessment-detail') return 'assessment'
  if (name === 'knowledge-detail') return 'knowledge'
  return name
})

function go(item) {
  app.closeMobileNav()
  router.push({ name: item.name })
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}

async function logout() {
  await user.logout()
  ElMessage.success('已退出登录，照顾好自己')
  router.push('/login')
}

// el-dropdown 的 command 会对每个菜单项触发，必须按值分发，不能把 logout 直接绑在 @command 上
function handleCommand(command) {
  if (command === 'logout') return logout()
  if (command === 'profile') return router.push('/profile')
  if (command === 'emotion') return router.push('/emotion')
  if (command === 'login') return router.push('/login')
}
</script>

<template>
  <div class="layout" :class="{ 'layout--collapsed': app.sidebarCollapsed }">
    <!-- 侧边导航 -->
    <aside class="layout__side" :class="{ 'is-mobile-open': app.mobileNav }">
      <div class="brand" @click="router.push('/chat')">
        <div class="brand__logo">
          <svg viewBox="0 0 32 32" width="26" height="26" aria-hidden="true">
            <path
              d="M16 27c-6.2-4.2-11-8.3-11-13.3A6.7 6.7 0 0 1 16 9.3 6.7 6.7 0 0 1 27 13.7c0 5-4.8 9.1-11 13.3Z"
              fill="#fff"
            />
          </svg>
        </div>
        <div v-show="!app.sidebarCollapsed" class="brand__text">
          <div class="brand__name">{{ APP_NAME }}</div>
          <div class="brand__slogan">{{ APP_SLOGAN }}</div>
        </div>
      </div>

      <nav class="nav">
        <button
          v-for="item in visibleNavItems"
          :key="item.name"
          class="nav__item"
          :class="{ 'is-active': activeName === item.name }"
          :title="item.label"
          @click="go(item)"
        >
          <el-icon :size="18"><component :is="item.icon" /></el-icon>
          <span v-show="!app.sidebarCollapsed" class="nav__label">
            <em>{{ item.label }}</em>
            <i>{{ item.desc }}</i>
          </span>
        </button>
      </nav>

      <div class="side-foot">
        <button class="sos" @click="openCrisis">
          <el-icon :size="16"><Warning /></el-icon>
          <span v-show="!app.sidebarCollapsed">我需要紧急帮助</span>
        </button>
        <p v-show="!app.sidebarCollapsed" class="side-foot__tip">
          本应用不构成医疗诊断<br />危机情况请立即拨打热线
        </p>
      </div>
    </aside>

    <div v-if="app.mobileNav" class="mask" @click="app.closeMobileNav()"></div>

    <!-- 主区域 -->
    <section class="layout__main">
      <header class="topbar">
        <el-button class="topbar__toggle" text @click="app.toggleSidebar()">
          <el-icon :size="18"><Fold v-if="!app.sidebarCollapsed" /><Expand v-else /></el-icon>
        </el-button>
        <el-button class="topbar__mobile" text @click="app.openMobileNav()">
          <el-icon :size="18"><Menu /></el-icon>
        </el-button>

        <div class="topbar__title">
          <strong>{{ route.meta.title || APP_SLOGAN }}</strong>
          <span class="topbar__badge">
            <el-icon :size="12"><CircleCheck /></el-icon>
            匿名保护已开启
          </span>
        </div>

        <div class="topbar__right">
          <el-button text @click="openCrisis">
            <el-icon><Phone /></el-icon>
            <span class="hide-sm">求助热线</span>
          </el-button>
          <el-dropdown trigger="click" @command="handleCommand">
            <div class="user">
              <el-avatar :size="30" :src="user.avatar">
                {{ user.nickname.slice(0, 1) }}
              </el-avatar>
              <span class="user__name hide-sm">{{ user.nickname }}</span>
              <el-icon :size="12"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu v-if="isGuest()">
                <el-dropdown-item command="login">
                  <el-icon><User /></el-icon>登录 / 注册
                </el-dropdown-item>
              </el-dropdown-menu>
              <el-dropdown-menu v-else>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>个人资料
                </el-dropdown-item>
                <el-dropdown-item command="emotion">
                  <el-icon><Sunny /></el-icon>今日打卡
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="layout__body">
        <RouterView v-slot="{ Component, route: childRoute }">
          <transition name="fade-slide" mode="out-in">
            <component :is="Component" :key="childRoute.path" />
          </transition>
        </RouterView>
      </main>
    </section>
  </div>
</template>

<style scoped lang="scss">
.layout {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: $bg-page;

  &__side {
    flex: 0 0 $sidebar-width;
    width: $sidebar-width;
    display: flex;
    flex-direction: column;
    gap: 10px;
    padding: 16px 12px 14px;
    background: $bg-sidebar;
    border-right: 1px solid rgba($gray-200, 0.9);
    transition: flex-basis $duration-base $ease-out, width $duration-base $ease-out;
    z-index: 30;
  }

  &__main {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
  }

  &__body {
    flex: 1;
    min-height: 0;
    overflow: hidden;
  }
}

.layout--collapsed .layout__side {
  flex-basis: $sidebar-width-collapsed;
  width: $sidebar-width-collapsed;
}

/* —— 品牌 —— */
.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 6px 12px;
  cursor: pointer;

  &__logo {
    display: grid;
    place-items: center;
    width: 38px;
    height: 38px;
    flex: 0 0 38px;
    border-radius: 12px;
    background: linear-gradient(135deg, $color-primary, $color-lavender);
    box-shadow: 0 6px 16px rgba($color-primary, 0.35);
  }

  &__name {
    font-size: 17px;
    font-weight: 700;
    letter-spacing: 2px;
    color: $gray-900;
  }

  &__slogan {
    font-size: 11px;
    color: $text-secondary;
    white-space: nowrap;
  }
}

/* —— 导航 —— */
.nav {
  display: flex;
  flex-direction: column;
  gap: 4px;
  flex: 1;
  overflow-y: auto;
  @include scrollbar;

  &__item {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 9px 10px;
    border: none;
    border-radius: 12px;
    background: transparent;
    color: $text-regular;
    cursor: pointer;
    text-align: left;
    font-size: 14px;
    transition: background $duration-fast, color $duration-fast, transform $duration-fast;

    .el-icon {
      color: $gray-500;
      transition: color $duration-fast;
    }

    &:hover {
      background: rgba($color-primary, 0.08);
      transform: translateX(2px);
    }

    &.is-active {
      background: $white;
      color: $color-primary-dark;
      font-weight: 600;
      box-shadow: $shadow-xs;

      .el-icon {
        color: $color-primary;
      }
    }
  }

  &__label {
    display: flex;
    flex-direction: column;
    line-height: 1.35;

    em {
      font-style: normal;
    }
    i {
      font-style: normal;
      font-size: 11px;
      color: $text-placeholder;
      font-weight: 400;
    }
  }
}

.side-foot {
  padding-top: 10px;
  border-top: 1px dashed rgba($gray-300, 0.8);

  .sos {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    width: 100%;
    padding: 9px 8px;
    font-size: 13px;
    border: 1px solid rgba($color-danger, 0.35);
    border-radius: 12px;
    background: rgba($color-danger, 0.06);
    color: $color-danger;
    cursor: pointer;
    transition: background $duration-fast;

    &:hover {
      background: rgba($color-danger, 0.12);
    }
  }

  &__tip {
    margin-top: 8px;
    font-size: 11px;
    line-height: 1.6;
    color: $text-placeholder;
    text-align: center;
  }
}

/* —— 顶栏 —— */
.topbar {
  height: $header-height;
  flex: 0 0 $header-height;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 16px;
  background: rgba($white, 0.86);
  backdrop-filter: blur(8px);
  border-bottom: 1px solid rgba($gray-200, 0.85);

  &__title {
    display: flex;
    align-items: center;
    gap: 12px;
    font-size: 15px;
    min-width: 0;

    strong {
      font-weight: 600;
      letter-spacing: 0.4px;
    }
  }

  &__badge {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 2px 9px;
    font-size: 11px;
    border-radius: $radius-full;
    background: rgba($color-primary, 0.1);
    color: $color-primary-dark;
  }

  &__right {
    margin-left: auto;
    display: flex;
    align-items: center;
    gap: 6px;
  }

  &__mobile {
    display: none !important;
  }
}

.user {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px 4px 4px;
  border-radius: $radius-full;
  cursor: pointer;
  outline: none;
  transition: background $duration-fast;

  &:hover {
    background: $gray-100;
  }

  &__name {
    font-size: 13px;
    color: $text-regular;
  }
}

.mask {
  position: fixed;
  inset: 0;
  background: rgba(20, 30, 27, 0.35);
  z-index: 25;
}

@include respond-down($bp-md) {
  .layout__side {
    position: fixed;
    left: 0;
    top: 0;
    bottom: 0;
    transform: translateX(-100%);
    transition: transform $duration-base $ease-out;

    &.is-mobile-open {
      transform: translateX(0);
    }
  }

  .layout,
  .layout--collapsed {
    .layout__side {
      flex-basis: $sidebar-width;
      width: $sidebar-width;
    }
  }

  .topbar__toggle {
    display: none !important;
  }

  .topbar__mobile {
    display: inline-flex !important;
  }
}

@include respond-down($bp-sm) {
  .hide-sm {
    display: none;
  }
  .topbar__badge {
    display: none;
  }
}
</style>
