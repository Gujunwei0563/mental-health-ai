<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { useChatStore } from '@/stores/chat'
import { fromNow } from '@/utils/format'

const chat = useChatStore()
const editingId = ref('')
const editingTitle = ref('')

const list = computed(() =>
  [...chat.sessions].sort((a, b) => (b.pinned - a.pinned) || b.updatedAt - a.updatedAt),
)

async function onCommand(cmd, session) {
  if (cmd === 'rename') {
    editingId.value = session.id
    editingTitle.value = session.title
    return
  }
  if (cmd === 'pin') {
    await chat.pinSession(session.id, !session.pinned)
    ElMessage.success(session.pinned ? '已取消置顶' : '已置顶')
  }
  if (cmd === 'delete') {
    await ElMessageBox.confirm('删除后该会话的全部对话记录将无法恢复。', '删除会话', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '再想想',
    })
    await chat.removeSession(session.id)
    ElMessage.success('已删除')
  }
}

async function commitRename(session) {
  const title = editingTitle.value.trim()
  if (title && title !== session.title) await chat.renameSession(session.id, title)
  editingId.value = ''
}

async function clearAll() {
  await ElMessageBox.confirm('将清空全部历史会话，确定继续吗？', '清空全部会话', {
    type: 'warning',
    confirmButtonText: '全部清空',
    cancelButtonText: '取消',
  })
  await chat.clearAll()
  ElMessage.success('已清空，从现在开始新的对话')
}
</script>

<template>
  <div class="sessions">
    <div class="sessions__head">
      <el-button class="new-btn" type="primary" round @click="chat.newSession()">
        <el-icon><Plus /></el-icon>新的对话
      </el-button>
      <el-input
        v-model="chat.keyword"
        size="small"
        placeholder="搜索历史会话"
        clearable
        :prefix-icon="'Search'"
        @keyup.enter="chat.loadSessions()"
        @clear="chat.loadSessions()"
      />
      <el-button size="small" text @click="chat.loadSessions()">
        <el-icon><Refresh /></el-icon>刷新
      </el-button>
    </div>

    <el-scrollbar class="sessions__body soft-scrollbar">
      <div v-if="chat.loadingSessions && !list.length" class="skeleton">
        <div v-for="i in 4" :key="i" class="skeleton__row"></div>
      </div>

      <p v-else-if="!list.length" class="empty">还没有历史会话</p>

      <button
        v-for="item in list"
        v-else
        :key="item.id"
        class="item"
        :class="{ 'is-active': item.id === chat.activeId }"
        @click="chat.openSession(item.id)"
      >
        <el-icon v-if="item.pinned" class="item__pin"><Top /></el-icon>
        <div class="item__main">
          <template v-if="editingId === item.id">
            <el-input
              v-model="editingTitle"
              size="small"
              autofocus
              @keyup.enter="commitRename(item)"
              @blur="commitRename(item)"
              @keyup.esc="editingId = ''"
            />
          </template>
          <strong v-else class="item__title">{{ item.title }}</strong>
          <div class="item__meta">
            <span>{{ fromNow(item.updatedAt) }}</span>
            <span v-if="item.mood" class="item__mood">{{ item.mood }}</span>
            <span>· {{ item.messageCount }} 条</span>
          </div>
        </div>
        <el-dropdown trigger="click" placement="bottom-end" @command="(c) => onCommand(c, item)">
          <span class="item__more" @click.stop><el-icon><MoreFilled /></el-icon></span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="rename">
                <el-icon><EditPen /></el-icon>重命名
              </el-dropdown-item>
              <el-dropdown-item command="pin">
                <el-icon><Top /></el-icon>{{ item.pinned ? '取消置顶' : '置顶' }}
              </el-dropdown-item>
              <el-dropdown-item command="delete" divided>
                <el-icon><Delete /></el-icon>删除会话
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </button>
    </el-scrollbar>

    <div v-if="list.length" class="sessions__foot">
      <el-button size="small" text type="danger" @click="clearAll">
        <el-icon><Delete /></el-icon>清空全部
      </el-button>
    </div>
  </div>
</template>

<style scoped lang="scss">
.sessions {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__head {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 12px;
    border-bottom: 1px solid $gray-200;
  }

  &__body {
    flex: 1;
    min-height: 0;
    padding: 6px 8px;
  }

  &__foot {
    padding: 6px 12px;
    border-top: 1px solid $gray-200;
    text-align: center;
  }
}

.new-btn {
  width: 100%;
  font-weight: 600;
}

.item {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 6px;
  width: 100%;
  padding: 10px 8px;
  margin-bottom: 2px;
  border: 1px solid transparent;
  border-radius: $radius-md;
  background: transparent;
  cursor: pointer;
  text-align: left;
  transition: background $duration-fast, border-color $duration-fast;

  &:hover {
    background: $gray-100;

    .item__more {
      opacity: 1;
    }
  }

  &.is-active {
    background: rgba($color-primary, 0.08);
    border-color: rgba($color-primary, 0.28);

    .item__title {
      color: $color-primary-dark;
    }
  }

  &__main {
    flex: 1;
    min-width: 0;
  }

  &__title {
    display: block;
    font-size: 13.5px;
    font-weight: 500;
    color: $text-primary;
    @include ellipsis;
  }

  &__meta {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-top: 4px;
    font-size: 11px;
    color: $text-placeholder;
  }

  &__mood {
    padding: 0 6px;
    border-radius: $radius-full;
    background: rgba($color-lavender, 0.14);
    color: darken($color-lavender, 12%);
  }

  &__pin {
    font-size: 12px;
    color: $color-sand;
    filter: brightness(0.85);
  }

  &__more {
    opacity: 0;
    padding: 2px 4px;
    border-radius: 6px;
    color: $text-secondary;
    transition: opacity $duration-fast, background $duration-fast;

    &:hover {
      background: rgba($gray-300, 0.6);
    }
  }
}

.empty {
  padding: 30px 10px;
  text-align: center;
  font-size: 13px;
  color: $text-placeholder;
}

.skeleton {
  padding: 10px 4px;
  display: flex;
  flex-direction: column;
  gap: 12px;

  &__row {
    height: 40px;
    border-radius: $radius-md;
    background: linear-gradient(90deg, $gray-100 25%, $gray-200 37%, $gray-100 63%);
    background-size: 400% 100%;
    animation: sk 1.3s ease infinite;
  }
}

@keyframes sk {
  0% {
    background-position: 100% 50%;
  }
  100% {
    background-position: 0 50%;
  }
}
</style>
