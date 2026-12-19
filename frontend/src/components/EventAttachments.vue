<script setup lang="ts">
import { NButton, NImage, NImageGroup } from 'naive-ui'
import type { Attachment } from '../types'

withDefaults(defineProps<{ attachments: Attachment[]; size?: number; editable?: boolean }>(), {
  size: 76,
  editable: false,
})
defineEmits<{ (e: 'remove', id: string): void }>()
</script>

<template>
  <n-image-group v-if="attachments.length">
    <div class="flex flex-wrap gap-2">
      <div v-for="att in attachments" :key="att.id" class="relative">
        <n-image
          :src="att.thumb_url"
          :preview-src="att.original_url"
          object-fit="cover"
          class="rounded-[10px] overflow-hidden border border-line"
          :img-props="{ style: { width: size + 'px', height: size + 'px', objectFit: 'cover', display: 'block' } }"
        />
        <n-button
          v-if="editable"
          size="tiny"
          circle
          type="error"
          secondary
          class="absolute -top-1.5 -right-1.5"
          @click.stop="$emit('remove', att.id)"
        >
          ×
        </n-button>
      </div>
    </div>
  </n-image-group>
</template>
