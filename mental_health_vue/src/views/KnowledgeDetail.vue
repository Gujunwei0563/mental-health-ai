<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import { getArticle, toggleFavorite } from '@/api/knowledge'
import { isGuest } from '@/api/request'
import { renderMarkdown } from '@/utils/markdown'
import { formatDate, formatNumber } from '@/utils/format'
import { useChatStore } from '@/stores/chat'

const route = useRoute()
const router = useRouter()
const chat = useChatStore()

const art = ref(null)
const detailRef = ref(null)
const loading = ref(true)
const reading = ref(false)
const progress = ref(0)

const html = computed(() => renderMarkdown(art.value?.body || ''))

const toc = computed(() => {
  const matches = [...String(art.value?.body || '').matchAll(/^#{2,3} (.+)$/gm)]
  return matches.map((m, i) => ({
    level: m[0].startsWith('### ') ? 3 : 2,
    text: m[1].trim(),
    id: `sec-${i}`,
  }))
})

function injectIds() {
  // 给渲染出的标题补锚点 id，配合 TOC 使用。
  // markdown 渲染规则：#→h2、##→h3、###→h4；TOC 只匹配 ##/###（即 h3/h4），
  // 所以这里必须选 h3, h4 才能与 TOC 的 sec-0/1/2 顺序严格对应（原先选 h2/h3 导致错位）。
  const root = document.getElementById('article-body')
  if (!root) return
  root.querySelectorAll('h3, h4').forEach((el, i) => {
    el.id = `sec-${i}`
  })
}

async function load() {
  loading.value = true
  progress.value = 0
  try {
    art.value = await getArticle(route.params.id)
  } catch {
    // 拦截器已弹出后端具体原因，这里只做跳转，避免把网络/500 误报成「文章不存在」
    router.replace('/knowledge')
    return
  } finally {
    loading.value = false
  }
  await nextTick()
  injectIds()
}

onMounted(load)
watch(() => route.params.id, load)

function jump(id) {
  document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

async function fav() {
  if (isGuest()) {
    ElMessage.info('登录后即可收藏文章，先来登录吧～')
    router.push({ name: 'login', query: { redirect: route.fullPath } })
    return
  }
  const res = await toggleFavorite(art.value.id)
  art.value.favorited = res?.favorited
  ElMessage.success(res?.favorited ? '已加入收藏' : '已取消收藏')
}

function askAi() {
  chat.newSession()
  router.push({
    path: '/chat',
    query: { q: `我刚读了《${art.value.title}》，里面提到的方法我想试着用在${art.value.tags?.[0] || '自己的情况'}上，能帮我一起设计一个可执行的计划吗？` },
  })
}

function onScroll() {
  const el = detailRef.value
  if (!el) return
  const max = el.scrollHeight - el.clientHeight
  progress.value = max > 0 ? Math.min(100, Math.round((el.scrollTop / max) * 100)) : 0
}

onMounted(() => detailRef.value?.addEventListener('scroll', onScroll, { passive: true }))
onBeforeUnmount(() => detailRef.value?.removeEventListener('scroll', onScroll))
</script>

<template>
  <div ref="detailRef" v-loading="loading" class="detail">
    <div class="detail__bar">
      <button class="back" @click="router.push('/knowledge')">
        <el-icon><ArrowLeft /></el-icon>知识科普
      </button>
      <span v-if="progress > 2" class="detail__pct">{{ progress }}%</span>
    </div>

    <template v-if="art">
      <div class="detail__progress"><i :style="{ width: progress + '%' }"></i></div>

      <article class="paper card">
        <header class="paper__head">
          <el-breadcrumb separator="/">
            <el-breadcrumb-item>知识科普</el-breadcrumb-item>
            <el-breadcrumb-item>{{ art.categoryName }}</el-breadcrumb-item>
          </el-breadcrumb>
          <h1>{{ art.title }}</h1>
          <p class="paper__summary">{{ art.summary }}</p>
          <div class="paper__meta">
            <span class="paper__author">
              <span class="paper__avatar">{{ art.author?.slice(0, 1) }}</span>{{ art.author }}
            </span>
            <span>{{ formatDate(art.publishedAt, false) }}</span>
            <span><el-icon><Clock /></el-icon>{{ art.readMinutes }} 分钟</span>
            <span><el-icon><View /></el-icon>{{ formatNumber(art.viewCount) }}</span>
            <span><el-icon><Star /></el-icon>{{ formatNumber(art.likeCount) }}</span>
          </div>
          <div class="paper__actions">
            <el-button
              size="small"
              round
              :type="art.favorited ? 'warning' : 'default'"
              :plain="!art.favorited"
              @click="fav"
            >
              <el-icon><component :is="art.favorited ? 'StarFilled' : 'Star'" /></el-icon>
              {{ art.favorited ? '已收藏' : '收藏' }}
            </el-button>
            <el-button size="small" round type="primary" @click="askAi">
              <el-icon><ChatDotRound /></el-icon>和 AI 讨论这篇
            </el-button>
            <el-button
              size="small"
              round
              :type="reading ? 'success' : 'default'"
              :plain="!reading"
              @click="reading = !reading"
            >
              <el-icon><component :is="reading ? 'Reading' : 'View'" /></el-icon>
              {{ reading ? '专注阅读中' : '专注模式' }}
            </el-button>
          </div>
          <figure v-if="art.cover && !reading" class="paper__cover">
            <img :src="art.cover" :alt="art.title" />
          </figure>
        </header>

        <div class="paper__layout" :class="{ 'is-alone': reading }">
          <nav v-if="toc.length && !reading" class="toc">
            <p class="toc__title"><el-icon><Menu /></el-icon>本文目录</p>
            <button
              v-for="t in toc"
              :key="t.id"
              class="toc__item"
              :class="{ 'is-sub': t.level === 3 }"
              @click="jump(t.id)"
            >
              {{ t.text }}
            </button>
          </nav>
          <div id="article-body" class="md-body paper__body" v-html="html"></div>
        </div>

        <footer class="paper__foot">
          <div class="paper__tags">
            <el-tag v-for="t in art.tags" :key="t" class="tag-plain" effect="plain">{{ t }}</el-tag>
          </div>
          <p class="paper__note">
            本文为心理健康科普内容，不构成诊断或治疗建议。如困扰持续影响生活，建议联系学校心理咨询中心或专业机构。
          </p>
        </footer>
      </article>

      <section v-if="art.related?.length" class="related">
        <h2 class="related__title">延伸阅读</h2>
        <div class="related__grid">
          <button
            v-for="r in art.related"
            :key="r.id"
            class="related__item card card-hover"
            @click="router.push(`/knowledge/${r.id}`)"
          >
            <span class="related__cat">{{ art.categoryName }}</span>
            <strong>{{ r.title }}</strong>
            <em>{{ r.summary }}</em>
          </button>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped lang="scss">
.detail {
  // 父容器 .layout__body 是 height:100% + overflow:hidden，
  // 本页必须自己声明高度与纵向滚动，否则长文章超出视口后被裁掉、无法下拉。
  height: 100%;
  overflow-y: auto;
  max-width: 1080px;
  margin: 0 auto;
  padding: 14px 20px 60px;
  @include scrollbar(6px);

  &__bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 8px;
  }

  &__pct {
    font-size: 11.5px;
    color: $text-placeholder;
  }

  &__progress {
    position: sticky;
    top: 0;
    z-index: 9;
    height: 2px;
    margin: 0 -20px 14px;
    background: $gray-200;

    i {
      display: block;
      height: 100%;
      background: linear-gradient(90deg, $color-primary, $color-lavender);
      transition: width 0.1s linear;
    }
  }
}

.back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 0;
  border: none;
  background: none;
  font-size: 13px;
  color: $text-secondary;
  cursor: pointer;

  &:hover {
    color: $color-primary-dark;
  }
}

.paper {
  padding: 0 0 22px;
  overflow: hidden;

  &__head {
    padding: 26px 30px 20px;
    border-bottom: 1px solid $gray-100;
  }

  h1 {
    margin: 12px 0 10px;
    font-size: 27px;
    font-weight: 600;
    line-height: 1.45;
    color: $text-primary;
  }

  &__summary {
    margin: 0;
    font-size: 14.5px;
    line-height: 1.8;
    color: $text-secondary;
  }

  &__meta {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 14px;
    margin: 14px 0 16px;
    font-size: 12px;
    color: $text-placeholder;

    span {
      display: inline-flex;
      align-items: center;
      gap: 4px;
    }
  }

  &__author {
    color: $text-regular !important;
    font-weight: 500;
  }

  &__avatar {
    display: grid;
    place-items: center;
    width: 22px;
    height: 22px;
    border-radius: $radius-full;
    background: rgba($color-primary, 0.14);
    color: $color-primary-dark;
    font-size: 11px;
  }

  &__actions {
    display: flex;
    gap: 8px;
    flex-wrap: wrap;
  }

  &__cover {
    margin: 18px 0 0;
    border-radius: $radius-lg;
    overflow: hidden;

    img {
      width: 100%;
      max-height: 320px;
      object-fit: cover;
      display: block;
    }
  }

  &__layout {
    display: grid;
    grid-template-columns: 200px minmax(0, 1fr);
    gap: 28px;
    padding: 22px 30px 0;

    &.is-alone {
      grid-template-columns: minmax(0, 720px);
      justify-content: center;
    }
  }

  &__body {
    font-size: 15.5px;
    line-height: 1.95;
  }

  &__foot {
    margin: 26px 30px 0;
    padding-top: 16px;
    border-top: 1px solid $gray-100;
  }

  &__tags {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }

  &__note {
    margin: 12px 0 0;
    padding: 10px 12px;
    border-radius: $radius-md;
    background: $bg-soft;
    font-size: 12px;
    line-height: 1.75;
    color: $text-secondary;
  }
}

.toc {
  position: sticky;
  top: 24px;
  align-self: start;
  max-height: calc(100vh - 60px);
  overflow-y: auto;
  padding-right: 6px;
  border-right: 1px solid $gray-100;
  @include scrollbar(4px);

  &__title {
    display: flex;
    align-items: center;
    gap: 5px;
    margin: 0 0 8px;
    font-size: 12px;
    font-weight: 600;
    color: $text-secondary;
  }

  &__item {
    display: block;
    width: 100%;
    padding: 5px 8px;
    border: none;
    border-radius: 6px;
    background: none;
    text-align: left;
    font-size: 12px;
    line-height: 1.55;
    color: $text-secondary;
    cursor: pointer;
    @include ellipsis(2);

    &:hover {
      background: $gray-100;
      color: $color-primary-dark;
    }

    &.is-sub {
      padding-left: 16px;
      font-size: 11.5px;
      color: $text-placeholder;
    }
  }
}

.related {
  margin-top: 26px;

  &__title {
    margin: 0 0 12px;
    font-size: 16px;
    font-weight: 600;
    color: $text-primary;
  }

  &__grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
    gap: 12px;
  }

  &__item {
    display: flex;
    flex-direction: column;
    gap: 6px;
    padding: 14px;
    border: 1px solid $gray-200;
    background: $bg-card;
    text-align: left;
    cursor: pointer;

    strong {
      font-size: 14px;
      font-weight: 600;
      line-height: 1.5;
      color: $text-primary;
    }

    em {
      font-style: normal;
      font-size: 12px;
      line-height: 1.7;
      color: $text-secondary;
      @include ellipsis(2);
    }

    &:hover strong {
      color: $color-primary-dark;
    }
  }

  &__cat {
    font-size: 11px;
    color: $text-placeholder;
  }
}

@include respond-down($bp-md) {
  .paper__layout {
    grid-template-columns: minmax(0, 1fr);

    &.is-alone {
      grid-template-columns: minmax(0, 1fr);
    }
  }

  .toc {
    position: static;
    max-height: none;
    border-right: none;
    border-bottom: 1px solid $gray-100;
    padding-bottom: 8px;
  }

  .paper__head {
    padding: 18px 16px 16px;

    h1 {
      font-size: 21px;
    }
  }

  .paper__layout,
  .paper__foot {
    padding-left: 16px;
    padding-right: 16px;
    margin-left: 0;
    margin-right: 0;
  }
}
</style>
