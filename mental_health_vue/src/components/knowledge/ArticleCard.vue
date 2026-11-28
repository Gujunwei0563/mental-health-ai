<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'

import { formatNumber } from '@/utils/format'

const props = defineProps({
  article: { type: Object, required: true },
  layout: { type: String, default: 'grid' }, // grid | row
})

const router = useRouter()
const emit = defineEmits(['favorite'])
const art = computed(() => props.article)

function open() {
  router.push(`/knowledge/${art.value.id}`)
}

function toggleFav(event) {
  event.stopPropagation()
  emit('favorite', art.value)
}
</script>

<template>
  <article class="art" :class="[`art--${props.layout}`]" @click="open">
    <div class="art__cover">
      <img :src="art.cover" :alt="art.title" loading="lazy" />
      <span v-if="art.categoryName" class="art__cat">{{ art.categoryName }}</span>
    </div>
    <div class="art__body">
      <h3>{{ art.title }}</h3>
      <p class="art__summary">{{ art.summary }}</p>
      <div v-if="art.tags?.length" class="art__tags">
        <el-tag v-for="t in art.tags.slice(0, 3)" :key="t" size="small" effect="plain" class="tag-plain">
          {{ t }}
        </el-tag>
      </div>
      <div class="art__foot">
        <span>{{ art.author }}</span>
        <span class="art__dot">·</span>
        <span>{{ art.readMinutes }} 分钟阅读</span>
        <span class="art__dot">·</span>
        <span><el-icon><View /></el-icon>{{ formatNumber(art.viewCount) }}</span>
        <button class="art__fav" :class="{ 'is-on': art.favorited }" @click="toggleFav">
          <el-icon><component :is="art.favorited ? 'StarFilled' : 'Star'" /></el-icon>
        </button>
      </div>
    </div>
  </article>
</template>

<style scoped lang="scss">
.art {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0;
  cursor: pointer;

  &--row {
    flex-direction: row;
    align-items: stretch;

    .art__cover {
      flex: none;
      width: 200px;
      height: auto;
    }
  }

  &__cover {
    position: relative;
    height: 138px;
    background: $bg-soft;

    img {
      width: 100%;
      height: 100%;
      object-fit: cover;
      display: block;
      transition: transform 0.5s $ease-out;
    }
  }

  &:hover .art__cover img {
    transform: scale(1.04);
  }

  &__cat {
    position: absolute;
    left: 10px;
    bottom: 10px;
    padding: 2px 9px;
    border-radius: $radius-full;
    background: rgba($white, 0.92);
    font-size: 11.5px;
    color: $color-primary-dark;
    box-shadow: $shadow-xs;
  }

  &__body {
    display: flex;
    flex-direction: column;
    gap: 7px;
    flex: 1;
    min-width: 0;
    padding: 14px 16px 12px;
  }

  h3 {
    margin: 0;
    font-size: 15.5px;
    font-weight: 600;
    line-height: 1.5;
    color: $text-primary;
    @include ellipsis(2);
  }

  &:hover h3 {
    color: $color-primary-dark;
  }

  &__summary {
    margin: 0;
    font-size: 12.5px;
    line-height: 1.75;
    color: $text-secondary;
    @include ellipsis(2);
  }

  &__tags {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
  }

  &__foot {
    display: flex;
    align-items: center;
    gap: 5px;
    flex-wrap: wrap;
    margin-top: auto;
    padding-top: 8px;
    border-top: 1px solid $gray-100;
    font-size: 11.5px;
    color: $text-placeholder;
  }

  &__dot {
    opacity: 0.6;
  }

  &__fav {
    display: inline-grid;
    place-items: center;
    margin-left: auto;
    padding: 2px 4px;
    border: none;
    border-radius: 6px;
    background: none;
    color: $text-placeholder;
    cursor: pointer;
    transition: all $duration-fast;

    &:hover {
      color: #e0a33f;
      background: rgba(#e0a33f, 0.12);
    }

    &.is-on {
      color: #e0a33f;
    }
  }
}

@include respond-down($bp-sm) {
  .art--row {
    flex-direction: column;

    .art__cover {
      width: 100%;
      height: 130px;
    }
  }
}
</style>
