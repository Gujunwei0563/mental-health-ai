<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import {
  checkIn,
  deleteEmotion,
  getEmotionMeta,
  getStats,
  getTrend,
  listEmotions,
} from '@/api/emotion'
import { formatDate } from '@/utils/format'

const meta = ref({ moods: [], tags: [] })
const trend = ref([])
const stats = ref({})
const monthList = ref([])
const saving = ref(false)

// 用本地日历日期，避免 UTC 时区导致 00:00-08:00 打卡记到前一天
const today = (() => {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
})()
const month = ref(today.slice(0, 7))

const form = reactive({ mood: '', score: 3, tags: [], note: '' })

const moodMap = computed(() => Object.fromEntries(meta.value.moods.map((m) => [m.code, m])))

/** 折线图坐标（1~5 分，缺值断点） */
const chart = computed(() => {
  const days = trend.value.length
  if (!days) return { path: '', points: [], w: 0, h: 0 }
  const w = 660
  const h = 168
  const padX = 26
  const padY = 18
  const x = (i) => padX + (i * (w - padX * 2)) / Math.max(days - 1, 1)
  const y = (score) => padY + ((5 - score) * (h - padY * 2)) / 4

  const segments = []
  let current = []
  trend.value.forEach((d, i) => {
    if (d.score === null || d.score === undefined) {
      if (current.length) segments.push(current)
      current = []
      return
    }
    current.push({ x: x(i), y: y(d.score), ...d })
  })
  if (current.length) segments.push(current)

  const paths = segments.map((seg) =>
    seg.length === 1
      ? ''
      : seg.map((p, i) => `${i ? 'L' : 'M'}${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' '),
  )

  return {
    w,
    h,
    paths,
    points: segments.flat(),
    area: segments
      .filter((s) => s.length > 1)
      .map(
        (seg) =>
          `${seg.map((p, i) => `${i ? 'L' : 'M'}${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ')} L${seg.at(-1).x.toFixed(1)},${h - padY} L${seg[0].x.toFixed(1)},${h - padY} Z`,
      ),
    grid: [1, 2, 3, 4, 5].map((s) => ({ score: s, y: y(s) })),
    labels: trend.value
      .map((d, i) => ({ x: x(i), date: d.date, i }))
      .filter((_, i) => i % 5 === 0),
  }
})

const distribution = computed(() => {
  const list = stats.value?.moodDistribution || []
  const max = Math.max(1, ...list.map((d) => d.count))
  return list
    .map((d) => ({ ...moodMap.value[d.mood], count: d.count, pct: Math.round((d.count / max) * 100) }))
    .filter((d) => d.label)
    .sort((a, b) => b.count - a.count)
})

/** 月历热力：把当月按周铺开 */
const calendar = computed(() => {
  const [year, mon] = month.value.split('-').map(Number)
  const first = new Date(year, mon - 1, 1)
  const offset = (first.getDay() + 6) % 7 // 周一起始
  const days = new Date(year, mon, 0).getDate()
  const map = Object.fromEntries(monthList.value.map((e) => [e.date, e]))
  const cells = Array.from({ length: offset }, () => null)
  for (let d = 1; d <= days; d += 1) {
    const date = `${month.value}-${String(d).padStart(2, '0')}`
    cells.push({ date, day: d, record: map[date] })
  }
  const weeks = []
  for (let i = 0; i < cells.length; i += 7) weeks.push(cells.slice(i, i + 7))
  return weeks
})

async function loadAll() {
  const [m, t, s, list] = await Promise.all([
    getEmotionMeta(),
    getTrend({ days: 30 }),
    getStats(),
    listEmotions({ month: month.value }),
  ])
  meta.value = m || { moods: [], tags: [] }
  trend.value = t?.series || []
  stats.value = s || {}
  monthList.value = list || []
  const hit = monthList.value.find((e) => e.date === today)
  if (hit) Object.assign(form, { mood: hit.mood, score: hit.score, tags: hit.tags || [], note: hit.note || '' })
}

onMounted(loadAll)

async function submit() {
  if (!form.mood) return ElMessage.warning('先选一个今天的情绪吧')
  saving.value = true
  try {
    await checkIn({ ...form, date: today })
    ElMessage.success('打卡成功，谢谢你愿意记录下来')
    await loadAll()
  } finally {
    saving.value = false
  }
}

async function remove(record) {
  await ElMessageBox.confirm(`确定删除 ${record.date} 的打卡记录吗？`, '删除记录', {
    type: 'warning',
  })
  await deleteEmotion(record.id)
  ElMessage.success('已删除')
  await loadAll()
}

function shiftMonth(step) {
  const [y, m] = month.value.split('-').map(Number)
  const next = new Date(y, m - 1 + step, 1)
  if (next > new Date()) return
  month.value = `${next.getFullYear()}-${String(next.getMonth() + 1).padStart(2, '0')}`
  listEmotions({ month: month.value }).then((list) => (monthList.value = list || []))
}

const todayRecord = computed(() => monthList.value.find((e) => e.date === today))

function cellStyle(record) {
  if (!record) return {}
  const color = moodMap.value[record.mood]?.color || '#5b8c7b'
  const alpha = 0.14 + (record.score / 5) * 0.5
  return { background: `color-mix(in srgb, ${color} ${Math.round(alpha * 100)}%, white)`, color }
}
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1>情绪打卡</h1>
        <p>每天 30 秒记录一次。看见情绪的起伏，本身就是一种照顾。</p>
      </div>
      <el-tag v-if="stats.streakDays" type="success" effect="light" round>
        <el-icon><Sunny /></el-icon>已连续记录 {{ stats.streakDays }} 天
      </el-tag>
    </header>

    <div class="emo-grid">
      <!-- 打卡卡片 -->
      <section class="card checkin">
        <h2 class="checkin__title">
          {{ todayRecord ? '今天已经记录过，可以修改' : '今天感觉怎么样？' }}
        </h2>

        <div class="moods">
          <button
            v-for="m in meta.moods"
            :key="m.code"
            class="moods__item"
            :class="{ 'is-on': form.mood === m.code }"
            :style="form.mood === m.code ? { borderColor: m.color, background: `color-mix(in srgb, ${m.color} 12%, white)` } : {}"
            @click="form.mood = m.code"
          >
            <span class="moods__emoji">{{ m.emoji }}</span>
            <span class="moods__label">{{ m.label }}</span>
          </button>
        </div>

        <div class="field">
          <label>能量水平</label>
          <el-slider v-model="form.score" :min="1" :max="5" :step="1" show-stops :marks="{ 1: '很低', 3: '一般', 5: '充沛' }" />
        </div>

        <div class="field">
          <label>今天和什么有关</label>
          <div class="tags">
            <el-check-tag v-for="t in meta.tags" :key="t" :checked="form.tags.includes(t)" @change="
              form.tags.includes(t)
                ? (form.tags = form.tags.filter((x) => x !== t))
                : form.tags.push(t)
            ">
              {{ t }}
            </el-check-tag>
          </div>
        </div>

        <div class="field">
          <label>想对自己说点什么</label>
          <el-input
            v-model="form.note"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="一句话就好：发生了什么 / 我需要什么 / 我做到了什么"
          />
        </div>

        <div class="checkin__foot">
          <span class="checkin__hint"><el-icon><Lock /></el-icon>仅自己可见</span>
          <el-button type="primary" round :loading="saving" @click="submit">
            {{ todayRecord ? '更新今日记录' : '完成打卡' }}
          </el-button>
        </div>
      </section>

      <!-- 统计 -->
      <section class="card stat">
        <div class="stat__row">
          <div class="stat__item">
            <strong>{{ stats.totalCheckins ?? 0 }}</strong>
            <span>累计打卡</span>
          </div>
          <div class="stat__item">
            <strong>{{ stats.avgScore ?? '—' }}</strong>
            <span>平均能量</span>
          </div>
          <div class="stat__item">
            <strong>{{ stats.streakDays ?? 0 }}</strong>
            <span>连续天数</span>
          </div>
        </div>
        <div class="stat__dist">
          <p class="block__label">情绪分布</p>
          <div v-for="d in distribution" :key="d.code" class="dist">
            <span class="dist__name">{{ d.emoji }} {{ d.label }}</span>
            <span class="dist__bar"><i :style="{ width: d.pct + '%', background: d.color }"></i></span>
            <span class="dist__num">{{ d.count }}</span>
          </div>
          <p v-if="!distribution.length" class="dist__empty">还没有数据，先完成一次打卡吧</p>
        </div>
      </section>
    </div>

    <!-- 趋势 -->
    <section class="card chart">
      <div class="chart__head">
        <div>
          <h2>近 30 天情绪曲线</h2>
          <p>曲线越高代表当日能量越充沛</p>
        </div>
        <el-button size="small" text @click="loadAll">
          <el-icon><Refresh /></el-icon>刷新
        </el-button>
      </div>
      <svg
        v-if="chart.points.length"
        class="chart__svg"
        :viewBox="`0 0 ${chart.w} ${chart.h}`"
        preserveAspectRatio="none"
      >
        <defs>
          <linearGradient id="areaFill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stop-color="#5b8c7b" stop-opacity="0.28" />
            <stop offset="100%" stop-color="#5b8c7b" stop-opacity="0" />
          </linearGradient>
        </defs>
        <g>
          <line
            v-for="g in chart.grid"
            :key="g.score"
            :y1="g.y"
            :y2="g.y"
            x1="26"
            :x2="chart.w - 26"
            stroke="#e3e9e6"
            stroke-dasharray="3 4"
          />
          <text v-for="g in chart.grid" :key="`t${g.score}`" x="8" :y="g.y + 4" class="axis">
            {{ g.score }}
          </text>
        </g>
        <path v-for="(a, i) in chart.area" :key="`a${i}`" :d="a" fill="url(#areaFill)" />
        <path
          v-for="(p, i) in chart.paths"
          :key="`p${i}`"
          :d="p"
          fill="none"
          stroke="#5b8c7b"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
        <circle
          v-for="pt in chart.points"
          :key="pt.date"
          :cx="pt.x"
          :cy="pt.y"
          r="3.2"
          :fill="moodMap[pt.mood]?.color || '#5b8c7b'"
          stroke="#fff"
          stroke-width="1.4"
        >
          <title>{{ pt.date }} · {{ moodMap[pt.mood]?.label || '—' }} · 能量 {{ pt.score }}</title>
        </circle>
        <text v-for="l in chart.labels" :key="l.date" :x="l.x" :y="chart.h - 2" class="axis">
          {{ l.date.slice(5) }}
        </text>
      </svg>
      <el-empty v-else description="暂无趋势数据" :image-size="72" />
    </section>

    <!-- 月历 -->
    <section class="card cal">
      <div class="cal__head">
        <h2>情绪月历</h2>
        <div class="cal__switch">
          <el-button size="small" text @click="shiftMonth(-1)"><el-icon><ArrowLeft /></el-icon></el-button>
          <span>{{ month }}</span>
          <el-button size="small" text :disabled="month === today.slice(0, 7)" @click="shiftMonth(1)">
            <el-icon><ArrowRight /></el-icon>
          </el-button>
        </div>
      </div>
      <div class="cal__weekdays">
        <span v-for="w in ['一', '二', '三', '四', '五', '六', '日']" :key="w">{{ w }}</span>
      </div>
      <div v-for="(week, wi) in calendar" :key="wi" class="cal__row">
        <div
          v-for="(cell, ci) in week"
          :key="ci"
          class="cal__cell"
          :class="{ 'is-empty': !cell, 'is-today': cell?.date === today }"
          :style="cell?.record ? cellStyle(cell.record) : {}"
          :title="cell?.record ? `${cell.record.date} ${moodMap[cell.record.mood]?.label} 能量${cell.record.score}` : ''"
        >
          <template v-if="cell">
            <span class="cal__day">{{ cell.day }}</span>
            <span v-if="cell.record" class="cal__emoji">{{ moodMap[cell.record.mood]?.emoji }}</span>
          </template>
        </div>
      </div>
    </section>

    <!-- 明细 -->
    <section v-if="monthList.length" class="card list">
      <h2 class="list__title">{{ month }} 的记录</h2>
      <div v-for="r in [...monthList].reverse()" :key="r.id" class="list__row">
        <span class="list__emoji" :style="{ background: `color-mix(in srgb, ${moodMap[r.mood]?.color || '#5b8c7b'} 16%, white)` }">
          {{ moodMap[r.mood]?.emoji || '·' }}
        </span>
        <div class="list__main">
          <strong>{{ moodMap[r.mood]?.label || r.mood }} · 能量 {{ r.score }}</strong>
          <p v-if="r.note">{{ r.note }}</p>
          <div v-if="r.tags?.length" class="list__tags">
            <span v-for="t in r.tags" :key="t">{{ t }}</span>
          </div>
        </div>
        <div class="list__side">
          <span>{{ formatDate(r.date, false) }}</span>
          <el-button link size="small" type="danger" @click="remove(r)">删除</el-button>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.emo-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.5fr) minmax(240px, 1fr);
  gap: 16px;
  margin-bottom: 16px;
}

.checkin {
  padding: 20px;

  &__title {
    margin: 0 0 14px;
    font-size: 16px;
    font-weight: 600;
    color: $text-primary;
  }

  &__foot {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-top: 16px;
  }

  &__hint {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    font-size: 12px;
    color: $text-placeholder;
  }
}

.moods {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(78px, 1fr));
  gap: 8px;

  &__item {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 3px;
    padding: 11px 4px;
    border: 1px solid $gray-200;
    border-radius: $radius-md;
    background: $white;
    cursor: pointer;
    transition: all $duration-fast;

    &:hover {
      transform: translateY(-2px);
      box-shadow: $shadow-sm;
    }

    &.is-on {
      font-weight: 600;
    }
  }

  &__emoji {
    font-size: 22px;
    line-height: 1;
  }

  &__label {
    font-size: 12px;
    color: $text-regular;
  }
}

.field {
  margin-top: 18px;

  > label {
    display: block;
    margin-bottom: 8px;
    font-size: 13px;
    font-weight: 500;
    color: $text-regular;
  }
}

.tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;

  :deep(.el-check-tag) {
    border-radius: $radius-full;
    background: $gray-100;
    font-size: 12.5px;
  }

  :deep(.el-check-tag.is-checked) {
    background: rgba($color-primary, 0.14);
    color: $color-primary-dark;
  }
}

.stat {
  display: flex;
  flex-direction: column;
  padding: 20px;

  &__row {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 8px;
  }

  &__item {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 2px;
    padding: 12px 4px;
    border-radius: $radius-md;
    background: $bg-soft;

    strong {
      font-size: 22px;
      color: $color-primary-dark;
    }

    span {
      font-size: 11.5px;
      color: $text-secondary;
    }
  }

  &__dist {
    margin-top: 16px;
  }
}

.block__label {
  margin: 0 0 8px;
  font-size: 11.5px;
  color: $text-placeholder;
}

.dist {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 7px;
  font-size: 12px;
  color: $text-regular;

  &__name {
    flex: none;
    width: 74px;
  }

  &__bar {
    flex: 1;
    height: 7px;
    border-radius: $radius-full;
    background: $gray-100;
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      border-radius: $radius-full;
      transition: width 0.4s $ease-out;
    }
  }

  &__num {
    flex: none;
    width: 24px;
    text-align: right;
    color: $text-placeholder;
  }

  &__empty {
    margin: 0;
    font-size: 12.5px;
    color: $text-placeholder;
  }
}

.chart {
  padding: 18px 20px 8px;
  margin-bottom: 16px;

  &__head {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;

    h2 {
      margin: 0 0 3px;
      font-size: 15px;
      font-weight: 600;
      color: $text-primary;
    }

    p {
      margin: 0;
      font-size: 12px;
      color: $text-placeholder;
    }
  }

  &__svg {
    width: 100%;
    height: 190px;
    margin-top: 8px;
  }
}

.axis {
  font-size: 9px;
  fill: $text-placeholder;
}

.cal {
  padding: 18px 20px;
  margin-bottom: 16px;

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 12px;

    h2 {
      margin: 0;
      font-size: 15px;
      font-weight: 600;
      color: $text-primary;
    }
  }

  &__switch {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 13px;
    color: $text-regular;
  }

  &__weekdays {
    display: grid;
    grid-template-columns: repeat(7, 1fr);
    gap: 6px;
    margin-bottom: 6px;
    text-align: center;
    font-size: 11.5px;
    color: $text-placeholder;
  }

  &__row {
    display: grid;
    grid-template-columns: repeat(7, 1fr);
    gap: 6px;
    margin-bottom: 6px;
  }

  &__cell {
    position: relative;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    height: 54px;
    border: 1px solid $gray-200;
    border-radius: $radius-md;
    background: $white;
    transition: transform $duration-fast;

    &:not(.is-empty):hover {
      transform: scale(1.04);
      z-index: 1;
    }

    &.is-empty {
      border-color: transparent;
      background: transparent;
    }

    &.is-today {
      box-shadow: 0 0 0 2px rgba($color-primary, 0.45);
    }
  }

  &__day {
    font-size: 11.5px;
    color: $text-secondary;
  }

  &__emoji {
    font-size: 16px;
    line-height: 1.2;
  }
}

.list {
  padding: 18px 20px;

  &__title {
    margin: 0 0 12px;
    font-size: 15px;
    font-weight: 600;
    color: $text-primary;
  }

  &__row {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    padding: 12px 0;
    border-bottom: 1px dashed $gray-200;

    &:last-child {
      border-bottom: none;
    }
  }

  &__emoji {
    flex: none;
    display: grid;
    place-items: center;
    width: 36px;
    height: 36px;
    border-radius: $radius-md;
    font-size: 18px;
  }

  &__main {
    flex: 1;
    min-width: 0;

    strong {
      font-size: 13.5px;
      font-weight: 600;
      color: $text-primary;
    }

    p {
      margin: 3px 0 0;
      font-size: 12.5px;
      line-height: 1.7;
      color: $text-secondary;
    }
  }

  &__tags {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
    margin-top: 5px;

    span {
      padding: 1px 7px;
      border-radius: $radius-full;
      background: $gray-100;
      font-size: 11px;
      color: $text-secondary;
    }
  }

  &__side {
    flex: none;
    display: flex;
    flex-direction: column;
    align-items: flex-end;
    gap: 4px;
    font-size: 11.5px;
    color: $text-placeholder;
  }
}

@include respond-down($bp-md) {
  .emo-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
