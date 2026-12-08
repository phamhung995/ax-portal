<script setup lang="ts">
import PrismBadge from '@/design-system/components/PrismBadge.vue'
import { categoryStyle } from '@/design-system/categoryColor'

/**
 * Compact badge stack for Category / Process Stage cells:
 * shows at most 2 badges + a "+N" overflow marker.
 */
const props = defineProps<{
  items: string[]
  tone: 'category' | 'stage'
}>()

const toneMap = { category: 'neutral', stage: 'neutral' } as const
const shown = () => props.items.slice(0, 2)
const extra = () => Math.max(0, props.items.length - 2)
</script>

<template>
  <span class="bs" :class="`bs--${tone}`">
    <template v-if="items.length">
      <PrismBadge
        v-for="item in shown()"
        :key="item"
        :tone="toneMap[tone]"
        :style="tone === 'category' ? categoryStyle(item) : undefined"
      >{{ item }}</PrismBadge>
      <span v-if="extra()" class="bs-more" :title="items.slice(2).join(', ')">+{{ extra() }}</span>
    </template>
    <span v-else class="bs-empty">—</span>
  </span>
</template>

<style scoped>
.bs {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  max-width: 190px;
}
.bs--category :deep(.p-badge) {
  color: var(--cat, var(--ds-color-text-secondary));
  background: color-mix(in srgb, var(--cat, var(--ds-color-text-secondary)) 12%, transparent);
  border-color: color-mix(in srgb, var(--cat, var(--ds-color-text-secondary)) 32%, transparent);
}
.bs-more {
  color: var(--ds-color-text-muted);
  font-size: var(--ds-text-size-eyebrow);
  cursor: default;
}
.bs-empty {
  color: var(--ds-color-text-muted);
}
</style>
