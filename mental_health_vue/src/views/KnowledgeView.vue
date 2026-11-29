<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

import ArticleCard from '@/components/knowledge/ArticleCard.vue'
import { getHotKeywords, getKnowledgeCategories, listArticles, toggleFavorite } from '@/api/knowledge'
import { isGuest } from '@/api/request'

const categories = ref([])
const keywords = ref([])
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 6
const loading = ref(false)
const keyword = ref('')
const category = ref('all')
const sort = ref('hot')

async function load() {
  loading.value = true
  try {
    const data = await listArticles({
      page: page.value,
      pageSize,
      category: category.value === 'all' ? undefined : category.value,
      keyword: keyword.value || undefined,
      sort: sort.value,
    })
    list.value = data?.list || []
    total.value = data?.total || 0
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  const [cats, hots] = await Promise.all([getKnowledgeCategories(), getHotKeywords()])
  categories.value = cats || []
  keywords.value = hots || []
  await load()
})

function pick(code) {
  category.value = code
  page.value = 1
  load()
}

function search(kw) {
  if (kw !== undefined) keyword.value = kw
  page.value = 1
  load()
}

async function onFavorite(article) {
  if (isGuest()) {
    ElMessage.info('登录后即可收藏文章，先来登录吧～')
    return
  }
  const res = await toggleFavorite(article.id)
  article.favorited = res?.favorited
  ElMessage.success(article.favorited ? '已加入收藏' : '已取消收藏')
}
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1>心理健康知识</h1>
        <p>基于 CBT、正念与接纳承诺疗法的科普文章，把「道理」变成可操作的下一步。</p>
      </div>
    </header>

    <div class="hero card">
      <div class="hero__search">
        <el-input
          v-model="keyword"
          size="large"
          placeholder="搜索困扰或主题，例如「失眠」「答辩焦虑」「室友关系」"
          clearable
          prefix-icon="Search"
          @keyup.enter="search()"
          @clear="search()"
        >
          <template #append>
            <el-button type="primary" @click="search()">搜索</el-button>
          </template>
        </el-input>
        <div class="hero__hots">
          <span class="hero__hots-label">热门：</span>
          <button v-for="k in keywords" :key="k" class="hero__kw" @click="search(k)">
            {{ k }}
          </button>
        </div>
      </div>
    </div>

    <div class="filter card">
      <div class="cats">
        <button
          v-for="c in categories"
          :key="c.code"
          class="cats__item"
          :class="{ 'is-on': category === c.code }"
          @click="pick(c.code)"
        >
          {{ c.name }}<em v-if="c.count">{{ c.count }}</em>
        </button>
      </div>
      <el-radio-group v-model="sort" size="small" @change="search(undefined)">
        <el-radio-button value="hot">最热</el-radio-button>
        <el-radio-button value="latest">最新</el-radio-button>
      </el-radio-group>
    </div>

    <div v-loading="loading" class="grid">
      <ArticleCard
        v-for="a in list"
        :key="a.id"
        :article="a"
        class="card card-hover"
        @favorite="onFavorite"
      />
      <el-empty v-if="!loading && !list.length" class="grid__empty" description="没有找到相关文章" />
    </div>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      class="pager"
      background
      layout="prev, pager, next, jumper"
      :total="total"
      :page-size="pageSize"
      @current-change="load"
    />
  </div>
</template>

<style scoped lang="scss">
.hero {
  padding: 26px 24px;
  margin-bottom: 14px;
  background:
    radial-gradient(120% 140% at 12% 0%, rgba($color-primary, 0.12) 0%, transparent 55%),
    radial-gradient(100% 130% at 88% 100%, rgba($color-lavender, 0.14) 0%, transparent 55%),
    $bg-card;

  &__search {
    max-width: 720px;
    margin: 0 auto;
  }

  &__hots {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
    margin-top: 12px;
  }

  &__hots-label {
    font-size: 12.5px;
    color: $text-placeholder;
  }

  &__kw {
    padding: 3px 10px;
    border: none;
    border-radius: $radius-full;
    background: rgba($white, 0.75);
    box-shadow: inset 0 0 0 1px $gray-200;
    font-size: 12px;
    color: $text-secondary;
    cursor: pointer;
    transition: all $duration-fast;

    &:hover {
      color: $color-primary-dark;
      box-shadow: inset 0 0 0 1px rgba($color-primary, 0.5);
    }
  }
}

.filter {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 14px;
  margin-bottom: 16px;
}

.cats {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;

  &__item {
    display: inline-flex;
    align-items: baseline;
    gap: 4px;
    padding: 6px 13px;
    border: 1px solid transparent;
    border-radius: $radius-full;
    background: $gray-100;
    font-size: 13px;
    color: $text-secondary;
    cursor: pointer;
    transition: all $duration-fast;

    em {
      font-style: normal;
      font-size: 10.5px;
      opacity: 0.65;
    }

    &:hover {
      color: $color-primary-dark;
    }

    &.is-on {
      border-color: $color-primary;
      background: rgba($color-primary, 0.1);
      color: $color-primary-dark;
      font-weight: 600;
    }
  }
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(330px, 1fr));
  gap: 16px;
  min-height: 200px;

  &__empty {
    grid-column: 1 / -1;
  }
}

.pager {
  justify-content: center;
  margin: 22px 0 8px;
}

@include respond-down($bp-sm) {
  .hero {
    padding: 16px 12px;
  }

  .grid {
    grid-template-columns: 1fr;
  }
}
</style>
