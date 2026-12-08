<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Coins, Flame } from 'lucide-vue-next'
import PrismButton from '@/design-system/components/PrismButton.vue'
import { gamificationApi } from '@/features/gamification/api'
import type { GamificationMe } from '@/features/gamification/types'
import { toUserError } from '@/lib/api'
import { toastError, toastSuccess } from '@/lib/toast'
import { useI18nStore } from '@/stores/i18n'

/**
 * Home greeting-row wallet (BA FR-G7): balance + streak + daily check-in.
 * Loads independently and fails quietly — a gamification outage must never
 * break Home; the error state is just a small retry affordance.
 */
const router = useRouter()
const { t } = useI18nStore()

const me = ref<GamificationMe | null>(null)
const loading = ref(true)
const loadFailed = ref(false)
const checkingIn = ref(false)

async function load() {
  loading.value = true
  loadFailed.value = false
  try {
    me.value = await gamificationApi.me()
  } catch {
    me.value = null
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

async function onCheckIn() {
  if (!me.value || me.value.checkedInToday || checkingIn.value) return
  checkingIn.value = true
  try {
    const result = await gamificationApi.checkIn()
    me.value = {
      ...me.value,
      balance: result.balance,
      streak: result.streak,
      checkedInToday: true,
    }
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
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    checkingIn.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="wallet p-glass">
    <template v-if="loading">
      <span class="wallet-muted">{{ t('app.gamification.loading') }}</span>
    </template>
    <template v-else-if="loadFailed || !me">
      <span class="wallet-muted">{{ t('app.gamification.loadFailed') }}</span>
      <button type="button" class="wallet-retry" @click="load">
        {{ t('app.common.retry') }}
      </button>
    </template>
    <template v-else>
      <button
        type="button"
        class="wallet-balance"
        :title="t('app.gamification.openMyPoints')"
        @click="router.push({ name: 'gamification' })"
      >
        <Coins :size="16" aria-hidden="true" />
        <span class="wallet-amount">{{ me.balance }}</span>
        <span class="wallet-unit">{{ t('app.gamification.pointsUnit') }}</span>
      </button>
      <span class="wallet-streak" :title="t('app.gamification.streakTitle', { n: me.streak })">
        <Flame :size="16" aria-hidden="true" />
        {{ me.streak }}
      </span>
      <PrismButton
        variant="secondary"
        :loading="checkingIn"
        :disabled="me.checkedInToday"
        @click="onCheckIn"
      >
        {{ me.checkedInToday ? t('app.gamification.checkedInToday') : t('app.gamification.checkInReward') }}
      </PrismButton>
    </template>
  </div>
</template>

<style scoped>
.wallet {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-3);
  padding: var(--ds-space-2) var(--ds-space-3);
  border-radius: var(--ds-radius-md);
  flex-shrink: 0;
}
.wallet-muted {
  font-size: var(--ds-text-size-dense);
  color: var(--ds-on-banner-text-muted);
}
.wallet-retry {
  border: none;
  background: none;
  padding: 0;
  font: inherit;
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-accent);
  cursor: pointer;
}
.wallet-retry:hover {
  text-decoration: underline;
}
.wallet-balance {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-2);
  border: none;
  background: none;
  padding: 0;
  font: inherit;
  color: var(--ds-on-banner-text);
  cursor: pointer;
}
.wallet-balance:hover .wallet-amount {
  color: var(--ds-color-accent);
}
.wallet-amount {
  font-size: var(--ds-text-size-title-dialog);
  font-weight: var(--ds-text-weight-semibold);
  font-family: var(--ds-font-mono);
}
.wallet-unit {
  font-size: var(--ds-text-size-caption);
  color: var(--ds-on-banner-text-muted);
}
.wallet-streak {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-1);
  font-family: var(--ds-font-mono);
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-warning);
}
</style>
