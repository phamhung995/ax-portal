<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Scale } from 'lucide-vue-next'
import PrismBadge from '@/design-system/components/PrismBadge.vue'
import PrismButton from '@/design-system/components/PrismButton.vue'
import PrismDialog from '@/design-system/components/PrismDialog.vue'
import PrismEmptyState from '@/design-system/components/PrismEmptyState.vue'
import PrismRadioGroup from '@/design-system/components/PrismRadioGroup.vue'
import PrismTable from '@/design-system/components/PrismTable.vue'
import PrismTextarea from '@/design-system/components/PrismTextarea.vue'
import { bountyApi } from '@/features/gamification/api'
import type { BountyDispute, DisputeDecision } from '@/features/gamification/types'
import { toUserError } from '@/lib/api'
import { toastError, toastSuccess } from '@/lib/toast'
import { useI18nStore } from '@/stores/i18n'

/**
 * Admin bounty dispute queue (BA §11.3): escrow stays locked while a claim
 * is disputed; the admin decides AWARD (pay the claim), REFUND (return the
 * escrow to the requester) or REJECT_CLAIM (dismiss the claim, bounty
 * stays open for others).
 */
const { t, formatDateTime } = useI18nStore()

const disputes = ref<BountyDispute[]>([])
const loading = ref(true)
const loadError = ref('')

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    disputes.value = await bountyApi.disputes()
  } catch (err) {
    loadError.value = toUserError(err).message
  } finally {
    loading.value = false
  }
}

const columns = computed(() => [
  { key: 'requestTitle', label: t('app.bounty.disputeRequest') },
  { key: 'bountyPoints', label: t('app.bounty.disputePoints') },
  { key: 'skillName', label: t('app.bounty.disputeSkill') },
  { key: 'claimantName', label: t('app.bounty.disputeClaimant') },
  { key: 'requesterName', label: t('app.bounty.disputeRequester') },
  { key: 'disputeReason', label: t('app.bounty.disputeReason') },
  { key: 'createdAt', label: t('app.bounty.disputeTime') },
  { key: 'actions', label: t('app.bounty.disputeActions') },
])

const resolveTarget = ref<BountyDispute | null>(null)
const decision = ref<DisputeDecision>('AWARD')
const note = ref('')
const resolving = ref(false)

const decisionOptions = computed(() => [
  { value: 'AWARD', label: t('app.bounty.decisionAward') },
  { value: 'REFUND', label: t('app.bounty.decisionRefund') },
  { value: 'REJECT_CLAIM', label: t('app.bounty.decisionRejectClaim') },
])

function openResolve(dispute: BountyDispute) {
  resolveTarget.value = dispute
  decision.value = 'AWARD'
  note.value = ''
}

async function confirmResolve() {
  const target = resolveTarget.value
  if (!target || resolving.value) return
  resolving.value = true
  try {
    await bountyApi.resolveDispute(target.claimId, decision.value, note.value)
    toastSuccess(t('app.bounty.disputeResolved'))
    resolveTarget.value = null
    await load()
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    resolving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="disputes">
    <PrismEmptyState
      v-if="loadError"
      :title="t('app.bounty.disputesLoadError')"
      :description="loadError"
    >
      <PrismButton variant="secondary" @click="load">{{ t('app.common.retry') }}</PrismButton>
    </PrismEmptyState>

    <PrismTable
      v-else
      :columns="columns"
      :rows="disputes"
      row-key="claimId"
      :loading="loading"
      :caption="t('app.bounty.disputesTitle')"
      :empty-text="t('app.bounty.disputesEmpty')"
    >
      <template #cell-requestTitle="{ row }">
        <span class="dispute-title">{{ (row as BountyDispute).requestTitle ?? '—' }}</span>
      </template>
      <template #cell-bountyPoints="{ row }">
        <PrismBadge tone="warning">{{ (row as BountyDispute).bountyPoints }}</PrismBadge>
      </template>
      <template #cell-skillName="{ row }">
        {{ (row as BountyDispute).skillName ?? '—' }}
      </template>
      <template #cell-claimantName="{ row }">
        {{ (row as BountyDispute).claimantName ?? '—' }}
      </template>
      <template #cell-requesterName="{ row }">
        {{ (row as BountyDispute).requesterName ?? (row as BountyDispute).creatorName ?? '—' }}
      </template>
      <template #cell-disputeReason="{ row }">
        <span class="dispute-reason" :title="(row as BountyDispute).disputeReason ?? ''">
          {{ (row as BountyDispute).disputeReason || '—' }}
        </span>
      </template>
      <template #cell-createdAt="{ row }">
        {{ formatDateTime((row as BountyDispute).createdAt) }}
      </template>
      <template #cell-actions="{ row }">
        <PrismButton variant="secondary" @click="openResolve(row as BountyDispute)">
          <Scale :size="14" aria-hidden="true" /> {{ t('app.bounty.resolve') }}
        </PrismButton>
      </template>
    </PrismTable>

    <PrismDialog
      :model-value="resolveTarget !== null"
      :title="t('app.bounty.resolveTitle')"
      size="md"
      @update:model-value="resolveTarget = $event ? resolveTarget : null"
    >
      <div v-if="resolveTarget" class="resolve">
        <p class="resolve-summary">
          {{
            t('app.bounty.resolveSummary', {
              request: resolveTarget.requestTitle ?? '—',
              points: resolveTarget.bountyPoints,
              skill: resolveTarget.skillName ?? '—',
              claimant: resolveTarget.claimantName ?? '—',
              requester: resolveTarget.requesterName ?? resolveTarget.creatorName ?? '—',
            })
          }}
        </p>
        <p v-if="resolveTarget.disputeReason" class="resolve-reason">
          {{ t('app.bounty.disputeReason') }}: {{ resolveTarget.disputeReason }}
        </p>
        <PrismRadioGroup
          v-model="decision"
          :label="t('app.bounty.decisionLabel')"
          :options="decisionOptions"
        />
        <PrismTextarea
          v-model="note"
          :label="t('app.bounty.resolveNote')"
          :placeholder="t('app.bounty.resolveNotePh')"
          :rows="3"
          :maxlength="500"
        />
      </div>
      <template #footer>
        <PrismButton variant="secondary" :disabled="resolving" @click="resolveTarget = null">
          {{ t('app.common.cancel') }}
        </PrismButton>
        <PrismButton :loading="resolving" @click="confirmResolve">
          {{ t('app.bounty.resolveConfirm') }}
        </PrismButton>
      </template>
    </PrismDialog>
  </div>
</template>

<style scoped>
.disputes {
  display: grid;
  gap: var(--ds-space-4);
}
.dispute-title {
  font-weight: var(--ds-text-weight-semibold);
  color: var(--ds-color-text-primary);
}
.dispute-reason {
  display: block;
  max-width: 260px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--ds-color-text-secondary);
}
.resolve {
  display: grid;
  gap: var(--ds-space-4);
}
.resolve-summary {
  margin: 0;
  color: var(--ds-color-text-primary);
  line-height: var(--ds-text-lh-body);
}
.resolve-reason {
  margin: 0;
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-secondary);
}
</style>
