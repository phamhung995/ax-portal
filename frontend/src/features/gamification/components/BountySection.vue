<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { Coins, Trophy } from 'lucide-vue-next'
import PrismBadge from '@/design-system/components/PrismBadge.vue'
import PrismButton from '@/design-system/components/PrismButton.vue'
import PrismDialog from '@/design-system/components/PrismDialog.vue'
import PrismNumberInput from '@/design-system/components/PrismNumberInput.vue'
import PrismTextarea from '@/design-system/components/PrismTextarea.vue'
import SkillPickerDialog from '@/features/gamification/components/SkillPickerDialog.vue'
import { bountyApi, gamificationApi } from '@/features/gamification/api'
import {
  bountyStatusLabel,
  claimStatusLabel,
  claimTypeLabel,
  daysUntil,
} from '@/features/gamification/labels'
import {
  BOUNTY_MAX_POINTS,
  BOUNTY_MIN_POINTS,
  type BountyClaim,
} from '@/features/gamification/types'
import type { SkillRequestFeedItem } from '@/features/skill-market/types'
import type { SkillListItem } from '@/features/skills/types'
import { toUserError } from '@/lib/api'
import { toastError, toastSuccess } from '@/lib/toast'
import { useAuthStore } from '@/stores/auth'
import { useI18nStore } from '@/stores/i18n'

/**
 * Bounty block on the skill-request detail (BA §11): escrow status +
 * expiry countdown, claim list with BUILD/MATCH split hints, and the
 * stake / claim / accept / reject / dispute actions. Every mutation
 * reloads the claims here and asks the parent to reload the detail.
 */
const props = defineProps<{ item: SkillRequestFeedItem }>()
const emit = defineEmits(['reload'])

const auth = useAuthStore()
const { t, formatDate } = useI18nStore()
const myId = computed(() => auth.user?.userId ?? -1)

const status = computed(() => props.item.bountyStatus ?? 'NONE')
const isCreator = computed(() => props.item.isRequestCreator)
const canStake = computed(
  () => isCreator.value && ['NONE', 'REFUNDED', 'EXPIRED'].includes(status.value),
)
const canClaim = computed(() => !isCreator.value && status.value === 'ACTIVE')
const visible = computed(
  () => status.value !== 'NONE' || canStake.value || claims.value.length > 0,
)
const expiryDays = computed(() => daysUntil(props.item.bountyExpiresAt))

const claims = ref<BountyClaim[]>([])
const claimsLoading = ref(false)

async function loadClaims() {
  // No bounty ever staked → no claims to fetch (also keeps old backends quiet).
  if (status.value === 'NONE' && !claims.value.length) return
  claimsLoading.value = true
  try {
    claims.value = await bountyApi.claims(props.item.id)
  } catch {
    /* non-critical: the section still shows status + stake/claim actions */
  } finally {
    claimsLoading.value = false
  }
}

onMounted(loadClaims)
watch(
  () => [props.item.id, status.value],
  () => void loadClaims(),
)

async function afterAction(successKey: string) {
  toastSuccess(t(successKey))
  await loadClaims()
  emit('reload')
}

// ── Stake / re-stake ──────────────────────────────────────────────────────
const stakeOpen = ref(false)
const stakePoints = ref<number | undefined>(undefined)
const stakeError = ref('')
const myBalance = ref<number | null>(null)
const staking = ref(false)

async function openStake() {
  stakePoints.value = undefined
  stakeError.value = ''
  stakeOpen.value = true
  try {
    myBalance.value = (await gamificationApi.me()).balance
  } catch {
    myBalance.value = null
  }
}

function validateStake(): boolean {
  const points = stakePoints.value
  if (points == null || points < BOUNTY_MIN_POINTS || points > BOUNTY_MAX_POINTS) {
    stakeError.value = t('app.bounty.stakeRangeError', {
      min: BOUNTY_MIN_POINTS,
      max: BOUNTY_MAX_POINTS,
    })
    return false
  }
  if (myBalance.value != null && points > myBalance.value) {
    stakeError.value = t('app.bounty.stakeInsufficient', { balance: myBalance.value })
    return false
  }
  stakeError.value = ''
  return true
}

async function confirmStake() {
  if (!validateStake() || staking.value) return
  staking.value = true
  try {
    await bountyApi.stake(props.item.id, stakePoints.value!)
    stakeOpen.value = false
    await afterAction('app.bounty.stakedToast')
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    staking.value = false
  }
}

// ── Claim ─────────────────────────────────────────────────────────────────
const claimPickerOpen = ref(false)
const claiming = ref(false)

async function onClaimSkillSelected(skill: SkillListItem) {
  if (claiming.value) return
  claiming.value = true
  try {
    await bountyApi.createClaim(props.item.id, skill.id)
    await afterAction('app.bounty.claimedToast')
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    claiming.value = false
  }
}

// ── Accept / reject / dispute ─────────────────────────────────────────────
const acceptTarget = ref<BountyClaim | null>(null)
const reasonTarget = ref<{ claim: BountyClaim; kind: 'reject' | 'dispute' } | null>(null)
const reasonText = ref('')
const reasonError = ref('')
const acting = ref(false)

async function confirmAccept() {
  const claim = acceptTarget.value
  if (!claim || acting.value) return
  acting.value = true
  try {
    await bountyApi.acceptClaim(claim.id)
    acceptTarget.value = null
    await afterAction('app.bounty.acceptedToast')
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    acting.value = false
  }
}

function openReason(claim: BountyClaim, kind: 'reject' | 'dispute') {
  reasonTarget.value = { claim, kind }
  reasonText.value = ''
  reasonError.value = ''
}

async function confirmReason() {
  const target = reasonTarget.value
  if (!target || acting.value) return
  if (!reasonText.value.trim()) {
    reasonError.value = t('app.bounty.reasonRequired')
    return
  }
  acting.value = true
  try {
    if (target.kind === 'reject') {
      await bountyApi.rejectClaim(target.claim.id, reasonText.value.trim())
      reasonTarget.value = null
      await afterAction('app.bounty.rejectedToast')
    } else {
      await bountyApi.disputeClaim(target.claim.id, reasonText.value.trim())
      reasonTarget.value = null
      await afterAction('app.bounty.disputedToast')
    }
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    acting.value = false
  }
}

const statusTone = computed(() =>
  status.value === 'ACTIVE'
    ? 'warning'
    : status.value === 'FULFILLED'
      ? 'success'
      : status.value === 'EXPIRED' || status.value === 'REFUNDED'
        ? 'neutral'
        : 'neutral',
)

const claimTone = (claim: BountyClaim) =>
  claim.status === 'ACCEPTED' || claim.status === 'AUTO_AWARDED'
    ? 'success'
    : claim.status === 'PENDING'
      ? 'warning'
      : claim.status === 'DISPUTED'
        ? 'danger'
        : 'neutral'

const skillStatusLabel = (code: string | null) =>
  code === 'PENDING_APPROVAL'
    ? t('app.common.statusPending')
    : code === 'DRAFT'
      ? t('app.common.statusDraft')
      : code === 'APPROVED'
        ? t('app.common.statusApproved')
        : code === 'REJECTED'
          ? t('app.common.statusRejected')
          : (code ?? '')
const skillStatusTone = (code: string | null) =>
  code === 'APPROVED' ? 'success' : code === 'PENDING_APPROVAL' ? 'warning' : code === 'REJECTED' ? 'danger' : 'neutral'

const canDispute = (claim: BountyClaim) =>
  (isCreator.value || claim.claimantId === myId.value) &&
  (claim.status === 'PENDING' || claim.status === 'REJECTED')
</script>

<template>
  <section v-if="visible" class="bounty">
    <header class="bounty-head">
      <span class="bounty-title">
        <Trophy :size="15" aria-hidden="true" /> {{ t('app.bounty.title') }}
      </span>
      <PrismBadge v-if="item.bountyPoints != null" :tone="statusTone">
        <Coins :size="12" aria-hidden="true" />
        {{ t('app.bounty.pointsAmount', { points: item.bountyPoints }) }}
      </PrismBadge>
      <PrismBadge :tone="statusTone">{{ bountyStatusLabel(t, status) }}</PrismBadge>
      <span v-if="status === 'ACTIVE' && item.bountyExpiresAt" class="bounty-expiry">
        {{
          expiryDays != null && expiryDays >= 0
            ? t('app.bounty.expiresInDays', { days: expiryDays, date: formatDate(item.bountyExpiresAt) })
            : t('app.bounty.expiredOn', { date: formatDate(item.bountyExpiresAt) })
        }}
      </span>
      <span class="bounty-actions">
        <PrismButton v-if="canStake" variant="secondary" @click="openStake">
          {{ status === 'NONE' ? t('app.bounty.stake') : t('app.bounty.restake') }}
        </PrismButton>
        <PrismButton v-if="canClaim" variant="secondary" :loading="claiming" @click="claimPickerOpen = true">
          {{ t('app.bounty.claim') }}
        </PrismButton>
      </span>
    </header>

    <p v-if="status === 'NONE'" class="bounty-hint">{{ t('app.bounty.stakeHint') }}</p>
    <p v-else-if="canClaim" class="bounty-hint">{{ t('app.bounty.claimHint') }}</p>

    <div v-if="claimsLoading" class="bounty-hint">{{ t('app.gamification.loading') }}</div>
    <ul v-else-if="claims.length" class="claim-list">
      <li v-for="claim in claims" :key="claim.id" class="claim">
        <div class="claim-main">
          <span class="claim-skill">{{ claim.skillName ?? t('app.common.unknown') }}</span>
          <PrismBadge v-if="claim.skillStatus" :tone="skillStatusTone(claim.skillStatus)">
            {{ skillStatusLabel(claim.skillStatus) }}
          </PrismBadge>
          <PrismBadge tone="info">{{ claimTypeLabel(t, claim.claimType) }}</PrismBadge>
          <PrismBadge :tone="claimTone(claim)">{{ claimStatusLabel(t, claim.status) }}</PrismBadge>
        </div>
        <p class="claim-meta">
          {{ t('app.bounty.claimedBy', { name: claim.claimantName ?? t('app.common.unknown') }) }}
          ·
          {{
            claim.claimType === 'BUILD'
              ? t('app.bounty.splitBuild')
              : t('app.bounty.splitMatch')
          }}
          <template v-if="claim.status === 'PENDING' && claim.decideBy">
            ·
            {{
              (daysUntil(claim.decideBy) ?? 0) >= 0
                ? t('app.bounty.decideInDays', { days: daysUntil(claim.decideBy) ?? 0 })
                : t('app.bounty.decideOverdue')
            }}
          </template>
        </p>
        <p v-if="claim.rejectReason" class="claim-reject">
          {{ t('app.bounty.rejectReason', { reason: claim.rejectReason }) }}
        </p>
        <div
          v-if="(isCreator && claim.status === 'PENDING') || canDispute(claim)"
          class="claim-actions"
        >
          <template v-if="isCreator && claim.status === 'PENDING'">
            <PrismButton variant="secondary" :disabled="acting" @click="acceptTarget = claim">
              {{ t('app.bounty.accept') }}
            </PrismButton>
            <PrismButton variant="ghost" :disabled="acting" @click="openReason(claim, 'reject')">
              {{ t('app.bounty.reject') }}
            </PrismButton>
          </template>
          <PrismButton
            v-if="canDispute(claim)"
            variant="ghost"
            :disabled="acting"
            @click="openReason(claim, 'dispute')"
          >
            {{ t('app.bounty.dispute') }}
          </PrismButton>
        </div>
      </li>
    </ul>
    <p v-else-if="status === 'ACTIVE'" class="bounty-hint">{{ t('app.bounty.noClaims') }}</p>

    <!-- Stake dialog -->
    <PrismDialog
      :model-value="stakeOpen"
      :title="t('app.bounty.stakeTitle')"
      size="sm"
      @update:model-value="stakeOpen = $event"
    >
      <div class="dialog-body">
        <PrismNumberInput
          v-model="stakePoints"
          :label="t('app.bounty.stakePointsLabel')"
          :min="BOUNTY_MIN_POINTS"
          :max="BOUNTY_MAX_POINTS"
          :error="stakeError"
          :hint="
            myBalance != null
              ? t('app.bounty.currentBalance', { balance: myBalance })
              : undefined
          "
        />
        <p class="dialog-note">{{ t('app.bounty.escrowHint') }}</p>
      </div>
      <template #footer>
        <PrismButton variant="secondary" :disabled="staking" @click="stakeOpen = false">
          {{ t('app.common.cancel') }}
        </PrismButton>
        <PrismButton :loading="staking" @click="confirmStake">
          {{ t('app.bounty.stake') }}
        </PrismButton>
      </template>
    </PrismDialog>

    <!-- Claim: pick a skill (mine any status = BUILD, approved = MATCH) -->
    <SkillPickerDialog
      v-model:open="claimPickerOpen"
      mode="claim"
      :title="t('app.bounty.claimTitle')"
      :hint="t('app.bounty.claimPickerHint')"
      @selected="onClaimSkillSelected"
    />

    <!-- Accept confirmation -->
    <PrismDialog
      :model-value="acceptTarget !== null"
      :title="t('app.bounty.acceptTitle')"
      size="sm"
      @update:model-value="acceptTarget = $event ? acceptTarget : null"
    >
      <p v-if="acceptTarget" class="dialog-note">
        {{
          t('app.bounty.acceptConfirm', {
            skill: acceptTarget.skillName ?? t('app.common.unknown'),
            points: item.bountyPoints ?? 0,
          })
        }}
        {{
          acceptTarget.claimType === 'BUILD' ? t('app.bounty.splitBuild') : t('app.bounty.splitMatch')
        }}
      </p>
      <template #footer>
        <PrismButton variant="secondary" :disabled="acting" @click="acceptTarget = null">
          {{ t('app.common.cancel') }}
        </PrismButton>
        <PrismButton :loading="acting" @click="confirmAccept">
          {{ t('app.bounty.accept') }}
        </PrismButton>
      </template>
    </PrismDialog>

    <!-- Reject / dispute reason -->
    <PrismDialog
      :model-value="reasonTarget !== null"
      :title="reasonTarget?.kind === 'dispute' ? t('app.bounty.disputeTitle') : t('app.bounty.rejectTitle')"
      size="sm"
      @update:model-value="reasonTarget = $event ? reasonTarget : null"
    >
      <div class="dialog-body">
        <p class="dialog-note">
          {{
            reasonTarget?.kind === 'dispute'
              ? t('app.bounty.disputeHint')
              : t('app.bounty.rejectHint')
          }}
        </p>
        <PrismTextarea
          v-model="reasonText"
          :label="t('app.bounty.reasonLabel')"
          :error="reasonError"
          :rows="3"
          :maxlength="500"
        />
      </div>
      <template #footer>
        <PrismButton variant="secondary" :disabled="acting" @click="reasonTarget = null">
          {{ t('app.common.cancel') }}
        </PrismButton>
        <PrismButton :loading="acting" @click="confirmReason">
          {{ reasonTarget?.kind === 'dispute' ? t('app.bounty.dispute') : t('app.bounty.reject') }}
        </PrismButton>
      </template>
    </PrismDialog>
  </section>
</template>

<style scoped>
.bounty {
  margin-top: var(--ds-space-3);
  padding: var(--ds-space-3) var(--ds-space-4);
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-md);
  background: color-mix(in srgb, var(--ds-color-warning) 5%, transparent);
  display: grid;
  gap: var(--ds-space-2);
}
.bounty-head {
  display: flex;
  align-items: center;
  gap: var(--ds-space-2);
  flex-wrap: wrap;
}
.bounty-title {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-1);
  font-weight: var(--ds-text-weight-semibold);
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-primary);
}
.bounty-expiry {
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-muted);
}
.bounty-actions {
  margin-left: auto;
  display: inline-flex;
  gap: var(--ds-space-2);
}
.bounty-hint {
  margin: 0;
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-secondary);
}
.claim-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: var(--ds-space-2);
}
.claim {
  padding: var(--ds-space-2) var(--ds-space-3);
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-sm);
  display: grid;
  gap: var(--ds-space-1);
}
.claim-main {
  display: flex;
  align-items: center;
  gap: var(--ds-space-2);
  flex-wrap: wrap;
}
.claim-skill {
  font-weight: var(--ds-text-weight-semibold);
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-primary);
}
.claim-meta {
  margin: 0;
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-secondary);
}
.claim-reject {
  margin: 0;
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-danger);
}
.claim-actions {
  display: flex;
  gap: var(--ds-space-2);
  flex-wrap: wrap;
}
.dialog-body {
  display: grid;
  gap: var(--ds-space-3);
}
.dialog-note {
  margin: 0;
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-secondary);
  line-height: var(--ds-text-lh-dense);
}
</style>
