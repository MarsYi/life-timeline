<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'
import { categoryTheme } from '../utils/category'

const props = withDefaults(
  defineProps<{
    categoryId?: string | null
    name?: string | null
    variant?: 'badge' | 'tile'
    size?: 'sm' | 'md' | 'lg'
  }>(),
  { variant: 'badge', size: 'sm' },
)

const theme = computed(() => categoryTheme(props.categoryId, props.name))
const iconSize = computed(() => {
  if (props.variant === 'tile') {
    if (props.size === 'sm') return 14
    if (props.size === 'md') return 18
    return 20
  }
  return props.size === 'sm' ? 12 : 14
})
</script>

<template>
  <span
    v-if="variant === 'badge'"
    class="lt-cat-badge"
    :class="size === 'sm' ? 'lt-cat-badge--sm' : 'lt-cat-badge--md'"
    :style="{ color: theme.color, backgroundColor: theme.bg, borderColor: theme.border }"
  >
    <AppIcon :name="theme.icon" :size="iconSize" :stroke-width="1.8" />
    <span class="truncate">{{ name || '未分类' }}</span>
  </span>
  <span
    v-else
    class="lt-cat-tile"
    :class="`lt-cat-tile--${size}`"
    :style="{ color: theme.color, backgroundColor: theme.bg, borderColor: theme.border }"
  >
    <AppIcon :name="theme.icon" :size="iconSize" :stroke-width="1.7" />
  </span>
</template>
