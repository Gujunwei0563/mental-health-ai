<script setup>
import CrisisDialog from '@/components/common/CrisisDialog.vue'
</script>

<template>
  <RouterView />
  <!-- 危机干预弹窗挂在全局：任何页面（含登录页）都可以通过 app:crisis 事件唤起 -->
  <CrisisDialog />
</template>
