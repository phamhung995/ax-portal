<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Link2 } from 'lucide-vue-next'
import PrismBadge from '@/design-system/components/PrismBadge.vue'
import PrismButton from '@/design-system/components/PrismButton.vue'
import PrismDialog from '@/design-system/components/PrismDialog.vue'
import PrismInput from '@/design-system/components/PrismInput.vue'
import PrismTable from '@/design-system/components/PrismTable.vue'
import { skillApi } from '@/features/skills/api'
import type { SkillListItem } from '@/features/skills/types'
import { useAuthStore } from '@/stores/auth'
import { useI18nStore } from '@/stores/i18n'
import { toUserError } from '@/lib/api'

/**
 * Skill picker shared by perk boost redemption and bounty claims.
 *
 * mode 'own-approved' (BOOST_*): only my own APPROVED skills.
 * mode 'claim' (bounty): my own skills in ANY status (a not-yet-approved
 * BUILD skill may claim; it must reach APPROVED before payout — BA §11.1)
 * merged with anyone's APPROVED skills (MATCH). Own rows come first.
 */
const props = defineProps<{
  open: boolean
  mode: 'own-approved' | 'claim'
  title: string
  hint?: string
}>()
const emit = defineEmits(['update:open', 'selected'])

const auth = useAuthStore()
const { t } = useI18nStore()

const search = ref('')
const loading = ref(false)
const error = ref('')
const skills = ref<SkillListItem[]>([])
let searchTimer: ReturnType<typeof setTimeout> | null = null
let loadSeq = 0

async function loadSkills() {
  const kw = search.value.trim() || undefined
  const seq = ++loadSeq
  loading.value = true
  error.value = ''
  try {
    const myId = auth.user?.userId
    if (props.mode === 'own-approved') {
      const result = await skillApi.search({
        skillName: kw,
        creatorId: myId,
        statuses: ['APPROVED'],
        pageSize: 50,
      })
      if (seq !== loadSeq) return
      skills.value = result.items
    } else {
      const [mine, approved] = await Promise.all([
        myId != null
          ? skillApi.search({ skillName: kw, creatorId: myId, pageSize: 50 })
          : Promise.resolve(null),
        skillApi.search({ skillName: kw, statuses: ['APPROVED'], pageSize: 50 }),
      ])
      if (seq !== loadSeq) return
      const seen = new Set<number>()
      const merged: SkillListItem[] = []
      for (const item of [...(mine?.items ?? []), ...approved.items]) {
        if (seen.has(item.id)) continue
        seen.add(item.id)
        merged.push(item)
      }
      skills.value = merged
    }
  } catch (err) {
    if (seq !== loadSeq) return
    error.value = toUserError(err).message
    skills.value = []
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(search, () => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(loadSkills, 400)
})

watch(
  () => props.open,
  (open) => {
    if (open) {
      search.value = ''
      skills.value = []
      error.value = ''
      void loadSkills()
    }
  },
)

function onRowClick(skill: SkillListItem) {
  emit('selected', skill)
  emit('update:open', false)
}

const columns = computed(() => [
  { key: 'name', label: t('app.common.colName') },
  { key: 'status', label: t('app.gamification.skillStatusCol') },
  { key: 'creatorName', label: t('app.common.creator') },
])

const statusLabel = (code: string) =>
  code === 'PENDING_APPROVAL'
    ? t('app.common.statusPending')
    : code === 'DRAFT'
      ? t('app.common.statusDraft')
      : code === 'APPROVED'
        ? t('app.common.statusApproved')
        : code === 'REJECTED'
          ? t('app.common.statusRejected')
          : code
const statusTone = (code: string) =>
  code === 'APPROVED' ? 'success' : code === 'PENDING_APPROVAL' ? 'warning' : code === 'REJECTED' ? 'danger' : 'neutral'

const emptyText = computed(() =>
  props.mode === 'own-approved'
    ? t('app.gamification.noOwnApprovedSkills')
    : t('app.bounty.noClaimableSkills'),
)
</script>

<template>
  <PrismDialog
    :model-value="open"
    :title="title"
    size="lg"
    @update:model-value="emit('update:open', $event)"
  >
    <div class="picker">
      <p v-if="hint" class="picker-hint">{{ hint }}</p>
      <PrismInput
        v-model="search"
        :placeholder="t('app.gamification.searchSkillPh')"
        @keydown.enter="loadSkills()"
      />
      <p v-if="error" class="p-field-error" role="alert">{{ error }}</p>
      <PrismTable
        v-else
        :columns="columns"
        :rows="skills"
        row-key="id"
        :loading="loading"
        :caption="title"
        :empty-text="emptyText"
      >
        <template #cell-name="{ row }">
          <button
            type="button"
            class="picker-name-link"
            :title="(row as SkillListItem).name"
            @click="onRowClick(row as SkillListItem)"
          >
            <Link2 :size="14" aria-hidden="true" />
            <span class="picker-skill-text">{{ (row as SkillListItem).name }}</span>
            <PrismBadge
              v-if="(row as SkillListItem).creatorId === auth.user?.userId"
              tone="info"
            >
              {{ t('app.gamification.mySkill') }}
            </PrismBadge>
          </button>
        </template>
        <template #cell-status="{ row }">
          <PrismBadge :tone="statusTone((row as SkillListItem).status)">
            {{ statusLabel((row as SkillListItem).status) }}
          </PrismBadge>
        </template>
        <template #cell-creatorName="{ row }">
          {{ (row as SkillListItem).creatorName ?? '—' }}
        </template>
      </PrismTable>
    </div>

    <template #footer>
      <PrismButton variant="ghost" @click="emit('update:open', false)">
        {{ t('app.common.cancel') }}
      </PrismButton>
    </template>
  </PrismDialog>
</template>

<style scoped>
.picker {
  display: grid;
  gap: var(--ds-space-4);
}
.picker-hint {
  margin: 0;
  font-size: var(--ds-text-size-dense);
  color: var(--ds-color-text-secondary);
}
.picker-name-link {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-2);
  border: none;
  background: none;
  padding: 0;
  color: var(--ds-color-accent);
  font: inherit;
  cursor: pointer;
  text-align: left;
  max-width: 100%;
}
.picker-skill-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.picker-name-link:hover {
  text-decoration: underline;
}
</style>
