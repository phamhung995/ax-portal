<script setup lang="ts">
import { computed } from 'vue'
import { Trophy } from 'lucide-vue-next'
import PrismBadge from '@/design-system/components/PrismBadge.vue'
import { useI18nStore } from '@/stores/i18n'

/**
 * Bounty chip on a skill request (BA §11): warning while the escrow is
 * ACTIVE, success once FULFILLED. Hidden for NONE/EXPIRED/REFUNDED and when
 * the backend has not sent bounty fields yet (older payloads).
 */
const props = defineProps<{
  points?: number | null
  status?: string | null
}>()

const { t } = useI18nStore()

const visible = computed(
  () => props.points != null && (props.status === 'ACTIVE' || props.status === 'FULFILLED'),
)
const tone = computed(() => (props.status === 'FULFILLED' ? 'success' : 'warning'))
const title = computed(() =>
  props.status === 'FULFILLED'
    ? t('app.bounty.badgeFulfilledTitle', { points: props.points ?? 0 })
    : t('app.bounty.badgeActiveTitle', { points: props.points ?? 0 }),
)
</script>

<template>
  <PrismBadge v-if="visible" :tone="tone" :title="title">
    <Trophy :size="12" aria-hidden="true" /> {{ points }}
  </PrismBadge>
</template>
