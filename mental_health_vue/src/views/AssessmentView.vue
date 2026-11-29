<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

import { getCategories, listAssessments, listRecords } from '@/api/assessment'
import { isGuest } from '@/api/request'
import { formatNumber } from '@/utils/format'
import { useChatStore } from '@/stores/chat'

const router = useRouter()
const chat = useChatStore()

const categories = ref([{ code: 'all', name: '全部', icon: 'Grid' }])
const list = ref([])
const records = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 6
const loading = ref(false)
const keyword = ref('')
const category = ref('all')
const sort = ref('default')

const levelColor = {
  normal: '#5b8c7b',
  mild: '#e0a33f',
  moderate: '#d98c5f',
  'moderately-severe': '#e07a5f',
  severe: '#e05a5a',
}

async function load() {
  loading.value = true
  try {
    const data = await listAssessments({
      page: page.value,
      pageSize,
      category: category.value,
      keyword: keyword.value || undefined,
      sort: sort.value === 'default' ? undefined : sort.value,
    })
    list.value = data?.list || []
    total.value = data?.total || 0
  } finally {
    loading.value = false
  }
}

async function loadRecords() {
  const data = await listRecords({ page: 1, pageSize: 5 })
  records.value = data?.list || []
}

onMounted(async () => {
  categories.value = [...categories.value, ...(await getCategories())]
  // 游客只看公开量表，跳过个人测评记录（受保护接口，避免无谓 401）
  await load()
  if (!isGuest()) await loadRecords()
})

function pick(code) {
  category.value = code
  page.value = 1
  load()
}

function search() {
  page.value = 1
  load()
}

function start(id) {
  router.push(`/assessment/${id}`)
}

/** 把量表结果带到对话里，让 AI 帮你解读 */
function askAbout(scale) {
  chat.newSession()
  router.push({ path: '/chat', query: { q: `我刚做完 ${scale.code} 测评，想请你帮我解读一下结果，并告诉我接下来可以做些什么。` } })
}

const isEmpty = computed(() => !loading.value && !list.value.length)
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1>心理测评</h1>
        <p>使用国际通用量表做一次自我盘点。分数不是标签，而是了解自己的工作起点。</p>
      </div>
      <el-button @click="load">
        <el-icon><Refresh /></el-icon>刷新
      </el-button>
    </header>

    <div class="toolbar card">
      <div class="cats">
        <button
          v-for="c in categories"
          :key="c.code"
          class="cats__item"
          :class="{ 'is-on': category === c.code }"
          @click="pick(c.code)"
        >
          <el-icon><component :is="c.icon || 'Histogram'" /></el-icon>{{ c.name }}
        </button>
      </div>
      <div class="toolbar__right">
        <el-input
          v-model="keyword"
          placeholder="搜索量表名称或编号"
          clearable
          style="width: 200px"
          prefix-icon="Search"
          @keyup.enter="search"
          @clear="search"
        />
        <el-select v-model="sort" style="width: 130px" @change="search">
          <el-option label="综合推荐" value="default" />
          <el-option label="最多人在测" value="popular" />
        </el-select>
      </div>
    </div>

    <div v-loading="loading" class="grid">
      <article v-for="s in list" :key="s.id" class="card card-hover scale-card">
        <div class="scale-card__cover">
          <img :src="s.cover" :alt="s.title" loading="lazy" />
          <span class="scale-card__cat">{{ s.categoryName }}</span>
        </div>
        <div class="scale-card__body">
          <h3>{{ s.title }}</h3>
          <p>{{ s.brief }}</p>
          <div class="scale-card__meta">
            <span><el-icon><Timer /></el-icon>约 {{ s.duration }} 分钟</span>
            <span><el-icon><List /></el-icon>{{ s.questionCount }} 题</span>
            <span><el-icon><View /></el-icon>{{ formatNumber(s.takeCount) }} 人测过</span>
          </div>
          <div class="scale-card__foot">
            <el-button text size="small" @click="askAbout(s)">
              <el-icon><ChatDotRound /></el-icon>让 AI 解读
            </el-button>
            <el-button type="primary" round size="small" @click="start(s.id)">开始测评</el-button>
          </div>
        </div>
      </article>

      <el-empty v-if="isEmpty" class="grid__empty" description="没有匹配的量表，换个关键词试试" />
    </div>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      class="pager"
      layout="prev, pager, next"
      :total="total"
      :page-size="pageSize"
      @current-change="load"
    />

    <section v-if="records.length" class="records">
      <h2 class="section-title"><el-icon><Histogram /></el-icon>我的测评记录</h2>
      <div class="card records__card">
        <el-table :data="records" size="default" :show-header="true">
          <el-table-column prop="scaleTitle" label="量表" min-width="180" />
          <el-table-column label="得分" width="120">
            <template #default="{ row }">
              <strong :style="{ color: levelColor[row.level] || '#45554f' }">{{ row.score }}</strong>
              <span class="muted">/ {{ row.maxScore }}</span>
            </template>
          </el-table-column>
          <el-table-column label="结果解读" min-width="150">
            <template #default="{ row }">
              <el-tag
                size="small"
                effect="light"
                :style="{ color: levelColor[row.level], borderColor: levelColor[row.level] }"
              >
                {{ row.levelName }}
              </el-tag>
              <el-tag v-if="row.riskFlag" size="small" type="danger" effect="dark" style="margin-left: 6px">
                高危提示
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="advice" label="建议" min-width="260" show-overflow-tooltip />
          <el-table-column label="操作" width="90" align="right">
            <template #default="{ row }">
              <el-button link size="small" @click="start(row.scaleId)">再测一次</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
  padding: 12px 14px;
  margin-bottom: 16px;

  &__right {
    display: flex;
    gap: 8px;
  }
}

.cats {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;

  &__item {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 6px 14px;
    border: 1px solid $gray-200;
    border-radius: $radius-full;
    background: $white;
    font-size: 13px;
    color: $text-secondary;
    cursor: pointer;
    transition: all $duration-fast;

    &:hover {
      border-color: rgba($color-primary, 0.4);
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
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 16px;
  min-height: 160px;

  &__empty {
    grid-column: 1 / -1;
  }
}

.scale-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0;

  &__cover {
    position: relative;
    height: 128px;
    background: $bg-soft;

    img {
      width: 100%;
      height: 100%;
      object-fit: cover;
      display: block;
    }
  }

  &__cat {
    position: absolute;
    left: 10px;
    bottom: 10px;
    padding: 2px 9px;
    border-radius: $radius-full;
    background: rgba($white, 0.9);
    font-size: 11.5px;
    color: $color-primary-dark;
    box-shadow: $shadow-xs;
  }

  &__body {
    display: flex;
    flex-direction: column;
    gap: 8px;
    flex: 1;
    padding: 14px;

    h3 {
      margin: 0;
      font-size: 15px;
      font-weight: 600;
      color: $text-primary;
    }

    p {
      margin: 0;
      font-size: 12.5px;
      line-height: 1.7;
      color: $text-secondary;
      @include ellipsis(2);
    }
  }

  &__meta {
    display: flex;
    flex-wrap: wrap;
    gap: 12px;
    font-size: 11.5px;
    color: $text-placeholder;

    span {
      display: inline-flex;
      align-items: center;
      gap: 3px;
    }
  }

  &__foot {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-top: auto;
    padding-top: 6px;
    border-top: 1px solid $gray-100;
  }
}

.pager {
  justify-content: center;
  margin: 20px 0 8px;
}

.records {
  margin-top: 12px;

  &__card {
    padding: 6px 14px 14px;
  }
}

.section-title {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 26px 0 12px;
  font-size: 16px;
  font-weight: 600;
  color: $text-primary;
}

.muted {
  color: $text-placeholder;
  font-size: 12px;
}
</style>
