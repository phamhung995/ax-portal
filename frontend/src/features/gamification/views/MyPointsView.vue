<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  Coins,
  Flame,
  Medal,
  Rocket,
  Snowflake,
  Sparkles,
  Ticket,
  TrendingUp,
  Trophy,
  Zap,
} from 'lucide-vue-next'
import PrismBadge from '@/design-system/components/PrismBadge.vue'
import PrismButton from '@/design-system/components/PrismButton.vue'
import PrismCard from '@/design-system/components/PrismCard.vue'
import PrismDialog from '@/design-system/components/PrismDialog.vue'
import PrismEmptyState from '@/design-system/components/PrismEmptyState.vue'
import PrismPagination from '@/design-system/components/PrismPagination.vue'
import PrismSelect from '@/design-system/components/PrismSelect.vue'
import PrismSkeleton from '@/design-system/components/PrismSkeleton.vue'
import PrismTable from '@/design-system/components/PrismTable.vue'
import SkillPickerDialog from '@/features/gamification/components/SkillPickerDialog.vue'
import { gamificationApi } from '@/features/gamification/api'
import { actionLabel, achievementLabel, perkDescLabel, perkLabel } from '@/features/gamification/labels'
import {
  POINTS_ACTION_CODES,
  type EarnRule,
  type GamificationMe,
  type Perk,
  type PointsTransaction,
} from '@/features/gamification/types'
import type { SkillListItem } from '@/features/skills/types'
import { toUserError } from '@/lib/api'
import { toastError, toastSuccess } from '@/lib/toast'
import { useI18nStore } from '@/stores/i18n'

const i18n = useI18nStore()
const { t, formatDate, formatDateTime } = i18n

// ── Wallet summary / perks / earn rules ───────────────────────────────────
const me = ref<GamificationMe | null>(null)
const perks = ref<Perk[]>([])
const earnRules = ref<EarnRule[]>([])
const loading = ref(true)
const loadError = ref('')
const checkingIn = ref(false)

async function loadAll() {
  loading.value = true
  loadError.value = ''
  try {
    const [meData, perkData, ruleData] = await Promise.all([
      gamificationApi.me(),
      gamificationApi.perks(),
      gamificationApi.earnRules(),
    ])
    me.value = meData
    perks.value = perkData
    earnRules.value = ruleData
  } catch (err) {
    loadError.value = toUserError(err).message
  } finally {
    loading.value = false
  }
}

async function refreshWallet() {
  try {
    const [meData, perkData] = await Promise.all([gamificationApi.me(), gamificationApi.perks()])
    me.value = meData
    perks.value = perkData
  } catch {
    /* the action itself already succeeded; a stale summary is non-fatal */
  }
}

async function onCheckIn() {
  if (!me.value || me.value.checkedInToday || checkingIn.value) return
  checkingIn.value = true
  try {
    const result = await gamificationApi.checkIn()
    me.value = { ...me.value, balance: result.balance, streak: result.streak, checkedInToday: true }
    if (result.alreadyCheckedIn) {
      toastSuccess(t('app.gamification.alreadyCheckedIn'))
    } else {
      const earned = result.pointsEarned + result.bonusEarned
      toastSuccess(
        result.freezeUsed
          ? t('app.gamification.checkInFreezeUsed', { points: earned })
          : t('app.gamification.checkInSuccess', { points: earned }),
      )
    }
    void loadHistory()
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    checkingIn.value = false
  }
}

// ── Perk shop ─────────────────────────────────────────────────────────────
const PERK_ICONS: Record<string, unknown> = {
  STREAK_FREEZE: Snowflake,
  BOOST_SMALL: TrendingUp,
  BOOST_LARGE: Rocket,
  PRIORITY_REVIEW: Zap,
  EARLY_ACCESS: Sparkles,
}
const perkIcon = (code: string) => PERK_ICONS[code] ?? Ticket
const isBoost = (code: string) => code === 'BOOST_SMALL' || code === 'BOOST_LARGE'

const balance = computed(() => me.value?.balance ?? 0)
const missingPoints = (perk: Perk) => Math.max(0, perk.cost - balance.value)

const pickerOpen = ref(false)
const pendingPerk = ref<Perk | null>(null)
const pendingSkill = ref<SkillListItem | null>(null)
const confirmOpen = ref(false)
const redeeming = ref(false)

function onRedeemClick(perk: Perk) {
  pendingPerk.value = perk
  pendingSkill.value = null
  if (isBoost(perk.code)) {
    pickerOpen.value = true
  } else {
    confirmOpen.value = true
  }
}

function onBoostSkillSelected(skill: SkillListItem) {
  pendingSkill.value = skill
  confirmOpen.value = true
}

async function confirmRedeem() {
  const perk = pendingPerk.value
  if (!perk || redeeming.value) return
  redeeming.value = true
  try {
    const result = await gamificationApi.redeem(perk.code, pendingSkill.value?.id)
    if (me.value) me.value = { ...me.value, balance: result.balance }
    confirmOpen.value = false
    toastSuccess(
      t('app.gamification.perkRedeemed', { name: perkLabel(t, perk.code, perk.name) }),
    )
    await refreshWallet()
    void loadHistory()
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    redeeming.value = false
  }
}

// ── Ledger history ────────────────────────────────────────────────────────
const HISTORY_PAGE_SIZE = 10
const history = ref<PointsTransaction[]>([])
const historyTotal = ref(0)
const historyPage = ref(1)
const historyType = ref('')
const historyLoading = ref(false)

const historyTypeOptions = computed(() => [
  { value: '', label: t('app.gamification.historyAllTypes') },
  ...POINTS_ACTION_CODES.map((code) => ({ value: code, label: actionLabel(t, code) })),
])

async function loadHistory() {
  historyLoading.value = true
  try {
    const page = await gamificationApi.history(
      historyPage.value,
      HISTORY_PAGE_SIZE,
      historyType.value || undefined,
    )
    history.value = page.items
    historyTotal.value = page.total
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    historyLoading.value = false
  }
}

function onHistoryTypeChange(value: string | number) {
  historyType.value = String(value)
  historyPage.value = 1
  void loadHistory()
}

function onHistoryPageChange(page: number) {
  historyPage.value = page
  void loadHistory()
}

const historyColumns = computed(() => [
  { key: 'createdAt', label: t('app.gamification.historyTime') },
  { key: 'type', label: t('app.gamification.historyType') },
  { key: 'note', label: t('app.gamification.historyNote') },
  { key: 'amount', label: t('app.gamification.historyAmount') },
  { key: 'balanceAfter', label: t('app.gamification.historyBalanceAfter') },
])

const earnColumns = computed(() => [
  { key: 'action', label: t('app.gamification.earnAction') },
  { key: 'points', label: t('app.gamification.earnPoints') },
  { key: 'dailyCap', label: t('app.gamification.earnDailyCap') },
])

onMounted(() => {
  void loadAll()
  void loadHistory()
})
</script>

<template>
  <div class="points">
    <div v-if="loading" class="points-skeletons">
      <PrismSkeleton height="120px" />
      <PrismSkeleton height="160px" />
      <PrismSkeleton height="160px" />
    </div>

    <PrismEmptyState
      v-else-if="loadError"
      :title="t('app.gamification.loadErrorTitle')"
      :description="loadError"
    >
      <PrismButton variant="secondary" @click="loadAll">{{ t('app.common.retry') }}</PrismButton>
    </PrismEmptyState>

    <template v-else-if="me">
      <!-- Wallet summary -->
      <PrismCard :title="t('app.gamification.title')">
        <div class="wallet-row">
          <div class="wallet-balance">
            <span class="wallet-label">
              <Coins :size="14" aria-hidden="true" /> {{ t('app.gamification.balance') }}
            </span>
            <span class="wallet-amount">
              {{ me.balance }} <small>{{ t('app.gamification.pointsUnit') }}</small>
            </span>
          </div>
          <div class="wallet-meta">
            <span class="wallet-chip">
              <Flame :size="14" aria-hidden="true" />
              {{ t('app.gamification.streakDays', { n: me.streak }) }}
            </span>
            <span class="wallet-chip">
              <Snowflake :size="14" aria-hidden="true" />
              {{ t('app.gamification.freezeTickets', { n: me.freezeCount }) }}
            </span>
            <PrismBadge v-if="me.earlyAccess" tone="info">
              <Sparkles :size="12" aria-hidden="true" /> {{ t('app.gamification.earlyAccess') }}
            </PrismBadge>
          </div>
          <PrismButton
            :loading="checkingIn"
            :disabled="me.checkedInToday"
            @click="onCheckIn"
          >
            {{ me.checkedInToday ? t('app.gamification.checkedInToday') : t('app.gamification.checkInReward') }}
          </PrismButton>
        </div>

        <div v-if="me.activePerks.length" class="active-perks">
          <span class="active-perks-label">{{ t('app.gamification.activePerks') }}</span>
          <PrismBadge v-for="(perk, i) in me.activePerks" :key="`${perk.code}-${i}`" tone="neutral">
            {{ perkLabel(t, perk.code, perk.name) }}
            <template v-if="perk.expiresAt">
              · {{ t('app.gamification.perkExpires', { date: formatDate(perk.expiresAt) }) }}
            </template>
          </PrismBadge>
        </div>
      </PrismCard>

      <!-- Achievements -->
      <PrismCard :title="t('app.gamification.achievements')">
        <p v-if="!me.achievements.length" class="points-empty">
          {{ t('app.gamification.achievementsEmpty') }}
        </p>
        <div v-else class="achievements">
          <div v-for="achievement in me.achievements" :key="achievement.code" class="achievement">
            <Medal :size="20" aria-hidden="true" />
            <span class="achievement-name">{{ achievementLabel(t, achievement.code) }}</span>
            <span class="achievement-date">{{ formatDate(achievement.awardedAt) }}</span>
          </div>
        </div>
      </PrismCard>

      <!-- Perk shop -->
      <PrismCard :title="t('app.gamification.perkShop')">
        <div class="perk-grid">
          <article v-for="perk in perks" :key="perk.code" class="perk">
            <header class="perk-head">
              <component :is="perkIcon(perk.code)" :size="18" aria-hidden="true" />
              <h4 class="perk-name">{{ perkLabel(t, perk.code, perk.name) }}</h4>
              <PrismBadge v-if="perk.ownedActiveCount > 0" tone="success">
                {{ t('app.gamification.perkOwned', { n: perk.ownedActiveCount }) }}
              </PrismBadge>
            </header>
            <p class="perk-desc">{{ perkDescLabel(t, perk.code, perk.description) }}</p>
            <p class="perk-meta">
              <span class="perk-cost">
                <Coins :size="13" aria-hidden="true" />
                {{ t('app.gamification.perkCost', { cost: perk.cost }) }}
              </span>
              <span v-if="perk.durationDays != null">
                {{ t('app.gamification.perkDuration', { days: perk.durationDays }) }}
              </span>
              <span v-else>{{ t('app.gamification.perkOneTime') }}</span>
            </p>
            <PrismButton
              variant="secondary"
              :disabled="missingPoints(perk) > 0"
              @click="onRedeemClick(perk)"
            >
              {{ t('app.gamification.redeem') }}
            </PrismButton>
            <p v-if="missingPoints(perk) > 0" class="perk-missing">
              {{ t('app.gamification.missingPoints', { n: missingPoints(perk) }) }}
            </p>
          </article>
        </div>
      </PrismCard>

      <!-- How to earn -->
      <PrismCard :title="t('app.gamification.earnRules')">
        <PrismTable
          :columns="earnColumns"
          :rows="earnRules"
          row-key="action"
          :caption="t('app.gamification.earnRules')"
          :empty-text="t('app.gamification.earnRulesEmpty')"
        >
          <template #cell-action="{ row }">
            {{ actionLabel(t, (row as EarnRule).action) }}
          </template>
          <template #cell-points="{ row }">
            <span class="points-earn">+{{ (row as EarnRule).points }}</span>
          </template>
          <template #cell-dailyCap="{ row }">
            {{ (row as EarnRule).dailyCap != null ? (row as EarnRule).dailyCap : t('app.gamification.earnNoCap') }}
          </template>
        </PrismTable>
      </PrismCard>

      <!-- Ledger -->
      <PrismCard :title="t('app.gamification.history')">
        <div class="history-filter">
          <PrismSelect
            :model-value="historyType"
            :label="t('app.gamification.historyTypeFilter')"
            :options="historyTypeOptions"
            @update:model-value="onHistoryTypeChange"
          />
        </div>
        <PrismTable
          :columns="historyColumns"
          :rows="history"
          row-key="id"
          :loading="historyLoading"
          :caption="t('app.gamification.history')"
          :empty-text="t('app.gamification.historyEmpty')"
        >
          <template #cell-createdAt="{ row }">
            {{ formatDateTime((row as PointsTransaction).createdAt) }}
          </template>
          <template #cell-type="{ row }">
            {{ actionLabel(t, (row as PointsTransaction).type) }}
          </template>
          <template #cell-note="{ row }">
            {{ (row as PointsTransaction).note || '—' }}
          </template>
          <template #cell-amount="{ row }">
            <span
              class="tx-amount"
              :class="(row as PointsTransaction).amount >= 0 ? 'is-plus' : 'is-minus'"
            >
              {{ (row as PointsTransaction).amount >= 0 ? '+' : '' }}{{ (row as PointsTransaction).amount }}
            </span>
          </template>
        </PrismTable>
        <PrismPagination
          :page="historyPage"
          :page-size="HISTORY_PAGE_SIZE"
          :total="historyTotal"
          @update:page="onHistoryPageChange"
        />
      </PrismCard>
    </template>

    <!-- Boost: pick one of my APPROVED skills first -->
    <SkillPickerDialog
      v-model:open="pickerOpen"
      mode="own-approved"
      :title="t('app.gamification.pickBoostSkill')"
      :hint="t('app.gamification.pickBoostSkillHint')"
      @selected="onBoostSkillSelected"
    />

    <!-- Redeem confirmation (points are not refundable) -->
    <PrismDialog
      :model-value="confirmOpen"
      :title="t('app.gamification.redeemConfirmTitle')"
      size="sm"
      @update:model-value="confirmOpen = $event"
    >
      <p v-if="pendingPerk" class="confirm-text">
        {{
          t('app.gamification.redeemConfirm', {
            name: perkLabel(t, pendingPerk.code, pendingPerk.name),
            cost: pendingPerk.cost,
          })
        }}
        <template v-if="pendingSkill">
          {{ t('app.gamification.redeemConfirmSkill', { skill: pendingSkill.name }) }}
        </template>
      </p>
      <p class="confirm-note">
        <Trophy :size="13" aria-hidden="true" /> {{ t('app.gamification.redeemNoRefund') }}
      </p>
      <template #footer>
        <PrismButton variant="secondary" :disabled="redeeming" @click="confirmOpen = false">
          {{ t('app.common.cancel') }}
        </PrismButton>
        <PrismButton :loading="redeeming" @click="confirmRedeem">
          {{ t('app.gamification.redeem') }}
        </PrismButton>
      </template>
    </PrismDialog>
  </div>
</template>

<style scoped>
.points {
  display: grid;
  gap: var(--ds-space-4);
}
.points-skeletons {
  display: grid;
  gap: var(--ds-space-4);
}
.points-empty {
  margin: 0;
  color: var(--ds-color-text-muted);
  font-size: var(--ds-text-size-dense);
}
.wallet-row {
  display: flex;
  align-items: center;
  gap: var(--ds-space-6);
  flex-wrap: wrap;
}
.wallet-balance {
  display: grid;
  gap: var(--ds-space-1);
}
.wallet-label {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-1);
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}
.wallet-amount {
  font-size: var(--ds-text-size-kpi);
  font-weight: var(--ds-text-weight-semibold);
  font-family: var(--ds-font-mono);
  color: var(--ds-color-text-primary);
}
.wallet-amount small {
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-muted);
}
.wallet-meta {
  display: flex;
  align-items: center;
  gap: var(--ds-space-3);
  flex-wrap: wrap;
  flex: 1;
}
.wallet-chip {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-1);
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-secondary);
}
.active-perks {
  display: flex;
  align-items: center;
  gap: var(--ds-space-2);
  flex-wrap: wrap;
  margin-top: var(--ds-space-4);
}
.active-perks-label {
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-muted);
}
.achievements {
  display: flex;
  gap: var(--ds-space-3);
  flex-wrap: wrap;
}
.achievement {
  display: grid;
  justify-items: center;
  gap: var(--ds-space-1);
  padding: var(--ds-space-3) var(--ds-space-4);
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-md);
  color: var(--ds-color-warning);
}
.achievement-name {
  font-size: var(--ds-text-size-dense);
  font-weight: var(--ds-text-weight-semibold);
  color: var(--ds-color-text-primary);
}
.achievement-date {
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-muted);
  font-family: var(--ds-font-mono);
}
.perk-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: var(--ds-space-3);
}
.perk {
  display: grid;
  gap: var(--ds-space-2);
  align-content: start;
  padding: var(--ds-space-4);
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-md);
}
.perk-head {
  display: flex;
  align-items: center;
  gap: var(--ds-space-2);
  color: var(--ds-color-text-secondary);
}
.perk-name {
  margin: 0;
  flex: 1;
  font-size: var(--ds-text-size-body);
  font-weight: var(--ds-text-weight-semibold);
  color: var(--ds-color-text-primary);
}
.perk-desc {
  margin: 0;
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-secondary);
  line-height: var(--ds-text-lh-dense);
}
.perk-meta {
  margin: 0;
  display: flex;
  gap: var(--ds-space-3);
  flex-wrap: wrap;
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-muted);
}
.perk-cost {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-1);
  font-family: var(--ds-font-mono);
  color: var(--ds-color-text-primary);
}
.perk-missing {
  margin: 0;
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-danger);
}
.points-earn {
  font-family: var(--ds-font-mono);
  color: var(--ds-color-success);
}
.history-filter {
  max-width: 280px;
  margin-bottom: var(--ds-space-3);
}
.tx-amount {
  font-family: var(--ds-font-mono);
  font-weight: var(--ds-text-weight-semibold);
}
.tx-amount.is-plus {
  color: var(--ds-color-success);
}
.tx-amount.is-minus {
  color: var(--ds-color-danger);
}
.confirm-text {
  margin: 0;
  color: var(--ds-color-text-primary);
}
.confirm-note {
  display: flex;
  align-items: center;
  gap: var(--ds-space-1);
  margin: var(--ds-space-3) 0 0;
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-muted);
}
</style>
