<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { categoryStyle, personInitials } from '@/design-system/categoryColor'
import { useRoute } from 'vue-router'
import { Download, Plus, Search, X, Bell, LayoutGrid, GitBranch, SlidersHorizontal, ChevronDown, Plug } from 'lucide-vue-next'
import PrismButton from '@/design-system/components/PrismButton.vue'
import PrismInput from '@/design-system/components/PrismInput.vue'
import PrismCombobox from '@/design-system/components/PrismCombobox.vue'
import PrismDatePicker from '@/design-system/components/PrismDatePicker.vue'
import PrismRadioGroup from '@/design-system/components/PrismRadioGroup.vue'
import PrismTable from '@/design-system/components/PrismTable.vue'
import PrismPagination from '@/design-system/components/PrismPagination.vue'
import PrismBadge from '@/design-system/components/PrismBadge.vue'
import PrismEmptyState from '@/design-system/components/PrismEmptyState.vue'
import PrismDialog from '@/design-system/components/PrismDialog.vue'
import AddMcpPopup from './AddMcpPopup.vue'
import McpDetailPopup from './McpDetailPopup.vue'
import SearchUserPopup from '@/features/skills/views/SearchUserPopup.vue'
import ManageMcpTaxonomyPopup from './ManageMcpTaxonomyPopup.vue'
import BadgeStack from '@/features/skills/views/BadgeStack.vue'
import { mcpApi } from '@/features/mcp/api'
import { toUserError } from '@/lib/api'
import { stripHtml } from '@/lib/sanitize'
import { toastError, toastSuccess } from '@/lib/toast'
import { useMcpListStore } from '@/features/mcp/store'
import { useAuthStore } from '@/stores/auth'
import { useI18nStore } from '@/stores/i18n'
import type { SearchUserItem, TaxonomyOption } from '@/features/skills/types'
import type { McpListItem } from '@/features/mcp/types'

const list = useMcpListStore()
const s = list.state
const auth = useAuthStore()
const route = useRoute()
const { t, formatDate } = useI18nStore()

const STATUS_OPTIONS = computed(() => [
  { label: t('app.common.statusDraft'), value: 'DRAFT' },
  { label: t('app.common.statusPending'), value: 'PENDING_APPROVAL' },
  { label: t('app.common.statusApproved'), value: 'APPROVED' },
  { label: t('app.common.statusRejected'), value: 'REJECTED' },
])
const PAGE_SIZES = [10, 20, 50, 100]

// Khung cố định (07/12/2026): bộ lọc nâng cao thu gọn mặc định để
// bảng có thêm chiều cao; chấm báo khi có lọc nâng cao đang áp.
const filtersOpen = ref(false)
const advancedActive = computed(() => s.categoryIds.length > 0 || s.stageId != null || s.statuses.length > 0 || Boolean(s.createdDateFrom || s.createdDateTo) || s.subscribed !== 'ALL')

const addOpen = ref(false)
const searchUserOpen = ref(false)
const manageOpen = ref(false)
const detailMcpId = ref<number | null>(null)
const deleteConfirm = ref(false)
const deleteDeniedOpen = ref(false)
const deleteDenied = ref<{ id: number; name: string; creatorName: string | null }[]>([])
const deleting = ref(false)
const tagInput = ref('')

// ── View tabs (Grid | Process Map) ─────────────────────────────────────────
// The active tab lives in the store so it survives navigation away and back
// (same cached-data behavior as the search state).
const activeView = computed({
  get: () => s.view,
  set: (v: 'grid' | 'map') => {
    s.view = v
  },
})

// ── Taxonomy (categories & stages) ─────────────────────────────────────────
const categories = ref<TaxonomyOption[]>([])
const stages = ref<TaxonomyOption[]>([])

const categoryOptions = computed(() =>
  categories.value.map((c) => ({ label: c.name, value: c.id }))
)
const stageOptions = computed(() =>
  stages.value.map((st) => ({ label: st.name, value: st.id }))
)

async function loadTaxonomy() {
  try {
    const taxonomy = await mcpApi.taxonomy()
    categories.value = taxonomy.categories
    stages.value = taxonomy.stages
  } catch {
    // non-fatal: filters/forms degrade gracefully
  }
}

function onStageClick(stage: TaxonomyOption) {
  if (s.stageId === stage.id) {
    s.stageId = null
  } else {
    s.stageId = stage.id
  }
  runSearch(true)
}

/** Total MCPs mapped to a stage under the current search criteria (server-side). */
function stageCount(stageId: number): number {
  return s.stageCounts[stageId] ?? 0
}

// Process Map (khung cố định 07/12/2026): cột theo giai đoạn, mỗi cột cuộn
// dọc riêng, toàn cảnh cuộn ngang trong card. Thẻ lấy từ trang hiện tại
// (như lưới thẻ trước đây); số đếm đầu cột là tổng theo tiêu chí tìm kiếm.
const mapColumns = computed(() => {
  const cols = stages.value.map((stage) => ({
    key: String(stage.id),
    name: stage.name,
    count: stageCount(stage.id),
    items: s.items.filter((it) => it.stages.includes(stage.name)),
  }))
  const known = new Set(stages.value.map((st) => st.name))
  const rest = s.items.filter((it) => !it.stages.some((n) => known.has(n)))
  if (rest.length) {
    cols.push({ key: 'none', name: t('app.common.noStage'), count: rest.length, items: rest })
  }
  return cols
})

const statusLabel = (code: string) =>
  code === 'PENDING_APPROVAL' ? t('app.common.statusPending') : code === 'DRAFT' ? t('app.common.statusDraft') : code === 'APPROVED' ? t('app.common.statusApproved') : code === 'REJECTED' ? t('app.common.statusRejected') : code
const statusTone = (code: string) =>
  code === 'APPROVED' ? 'success' : code === 'PENDING_APPROVAL' ? 'warning' : code === 'REJECTED' ? 'danger' : 'neutral'
// An MCP with a pending version update still serves its approved version to
// other users — show it as Approved for them (creator/admin see the real status).
const displayStatus = (row: McpListItem): string =>
  row.hasPendingVersion
    && row.creatorId !== auth.user?.userId && !auth.isAdmin
    ? 'APPROVED' : row.status

const dateRangeError = computed(() => {
  if (s.createdDateFrom && s.createdDateTo && s.createdDateFrom > s.createdDateTo) {
    return t('app.common.dateRangeError')
  }
  return ''
})

// ── Tag search input (multi, Enter to add) ─────────────────────────────────
function addSearchTag() {
  const raw = tagInput.value.trim().replace(/^#/, '')
  tagInput.value = ''
  if (!raw) return
  if (!s.tags.includes(raw)) s.tags = [...s.tags, raw]
}
function onTagKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter') {
    event.preventDefault()
    addSearchTag()
  } else if (event.key === 'Backspace' && !tagInput.value && s.tags.length) {
    s.tags = s.tags.slice(0, -1)
  }
}
function removeSearchTag(index: number) {
  s.tags = s.tags.filter((_, i) => i !== index)
}

// ── Selection ───────────────────────────────────────────────────────────────
const selectedIds = ref<Set<number>>(new Set())
const allSelected = computed(
  () => s.items.length > 0 && s.items.every((u) => selectedIds.value.has(u.id))
)
function toggleAll() {
  selectedIds.value = allSelected.value ? new Set() : new Set(s.items.map((u) => u.id))
}
function toggleRow(id: number) {
  const next = new Set(selectedIds.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  selectedIds.value = next
}

// ── Search ──────────────────────────────────────────────────────────────────
function buildQuery() {
  return {
    mcpName: s.mcpName || undefined,
    description: s.description || undefined,
    tags: s.tags.length ? s.tags : undefined,
    creatorId: s.creatorId ?? undefined,
    createdDateFrom: s.createdDateFrom || undefined,
    createdDateTo: s.createdDateTo || undefined,
    statuses: s.statuses.length ? s.statuses : undefined,
    categoryIds: s.categoryIds.length ? s.categoryIds : undefined,
    stageId: s.stageId ?? undefined,
    subscribed: s.subscribed === 'ALL' ? undefined : s.subscribed,
    page: s.page,
    pageSize: s.pageSize,
    sortBy: s.sortBy,
    sortDirection: s.sortDirection,
  }
}

async function runSearch(resetPage = true) {
  if (dateRangeError.value) return
  if (resetPage) s.page = 1
  s.loading = true
  s.error = ''
  selectedIds.value = new Set()
  try {
    const result = await mcpApi.search(buildQuery())
    list.applyResult(result, auth.user?.userId ?? -1, result.stageCounts)
  } catch (err) {
    s.error = toUserError(err).message
    s.items = []
    s.totalCount = 0
  } finally {
    s.loading = false
  }
}

function onSearch() {
  runSearch(true)
}
function onSearchKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter') return
  const target = event.target as HTMLElement | null
  // Combobox with open dropdown: Enter picks the highlighted option — do not search.
  if (target?.closest?.('.p-combobox')?.classList.contains('is-open')) return
  // Date picker: Enter opens the calendar — do not search mid-selection.
  if (target?.closest?.('.p-date')) return
  onSearch()
}
function onReset() {
  list.clear()
  s.pageSize = 20
  tagInput.value = ''
}
function onPage(page: number) {
  s.page = page
  runSearch(false)
}
function onPageSize(size: number) {
  s.pageSize = size
  runSearch(true)
}

// ── Detail open (mở ngay khi bấm) ───────────────────────────────────────────
// Trước đây click đơn chờ 300ms để phân biệt double-click, nhưng double-click
// cũng mở đúng popup này nên delay không mua được gì — lần nào bấm cũng trễ
// vượt ngưỡng ~100ms mà người dùng cảm nhận là "tức thì".
function openDetail(id: number) {
  detailMcpId.value = id
}
function onNameClick(id: number) {
  openDetail(id)
}
function onGridDblClick(event: MouseEvent) {
  const target = event.target as HTMLElement
  const rowEl = target.closest('tr')
  if (!rowEl) return
  const tbody = rowEl.parentElement
  if (!tbody) return
  const index = Array.prototype.indexOf.call(tbody.children, rowEl)
  const item = s.items[index]
  if (item) {
    openDetail(item.id)
  }
}

// ── Search User (Creator field) ─────────────────────────────────────────────
function onUserSelected(user: SearchUserItem) {
  s.creatorId = user.id
  s.creatorName = user.name
}

// ── Subscribe (grid bell) ───────────────────────────────────────────────────
function canSubscribe(row: McpListItem): boolean {
  return (row.status === 'APPROVED' || row.hasPendingVersion) && row.creatorId !== auth.user?.userId
}

async function toggleSubscribe(row: McpListItem) {
  if (!canSubscribe(row)) return
  const wasSubscribed = row.subscribed
  try {
    if (wasSubscribed) {
      await mcpApi.unsubscribe(row.id)
      row.subscribed = false
      toastSuccess(t('app.mcp.unsubscribedToast'))
    } else {
      await mcpApi.subscribe(row.id)
      row.subscribed = true
      toastSuccess(t('app.mcp.subscribedToast'))
    }
  } catch (err) {
    toastError(toUserError(err).message)
  }
}

// ── Export ──────────────────────────────────────────────────────────────────
async function onExport() {
  if (!s.items.length) {
    toastError(t('app.common.noDataToExport'))
    return
  }
  try {
    // Export only the data currently shown on screen:
    // the selected rows if any, otherwise the rows of the current page.
    const ids = selectedIds.value.size
      ? [...selectedIds.value]
      : s.items.map((i) => i.id)
    await mcpApi.exportExcel(buildQuery(), ids)
    toastSuccess(t('app.mcp.exportedToast'))
  } catch (err) {
    toastError(toUserError(err).message)
  }
}

// ── Bulk delete ─────────────────────────────────────────────────────────────
async function onDelete() {
  const ids = [...selectedIds.value]
  if (!ids.length) return
  try {
    const check = await mcpApi.checkDelete(ids)
    if (!check.canDelete) {
      deleteDenied.value = check.deniedMcps
      deleteDeniedOpen.value = true
      return
    }
    deleteDenied.value = []
    deleteConfirm.value = true
  } catch (err) {
    toastError(toUserError(err).message)
  }
}

async function confirmDelete() {
  deleteConfirm.value = false
  const ids = [...selectedIds.value]
  deleting.value = true
  try {
    await mcpApi.deleteBatch(ids)
    toastSuccess(t('app.mcp.deletedToast', { n: ids.length }))
    selectedIds.value = new Set()
    runSearch(false)
  } catch (err) {
    toastError(toUserError(err).message)
  } finally {
    deleting.value = false
  }
}

// ── Add ─────────────────────────────────────────────────────────────────────
function onSaved() {
  loadTaxonomy()
  runSearch(false)
}

function onTaxonomyChanged() {
  loadTaxonomy()
  runSearch(false)
}

const columns = computed(() => [
  { key: 'select', label: '' },
  { key: 'name', label: t('app.mcp.colName') },
  { key: 'description', label: t('app.common.description') },
  { key: 'categories', label: t('app.common.category') },
  { key: 'stages', label: t('app.common.processStage') },
  { key: 'creatorName', label: t('app.mcp.colCreator') },
  { key: 'createdAt', label: t('app.common.createdDate') },
  { key: 'status', label: t('app.common.status') },
  { key: 'viewCount', label: t('app.mcp.colViews') },
  { key: 'downloadCount', label: t('app.mcp.colDownloads') },
  { key: 'rating', label: t('app.mcp.colRating') },
  { key: 'subscribe', label: t('app.mcp.colSubscribe') },
])

onMounted(() => {
  loadTaxonomy()
  // Deep-link filters from Home (KPI cards / View All buttons) arrive as
  // route query params — apply them to the search state before loading.
  const q = route.query
  // Opening an MCP from a notification deep-link carries ?detail={id} —
  // open the MCP Detail Popup (which records the view count on mount).
  if (typeof q.detail === 'string' && q.detail !== '') {
    const id = Number(q.detail)
    if (Number.isInteger(id) && id > 0) {
      detailMcpId.value = id
    }
  }
  if (Object.keys(q).length) {
    list.clear()
    if (q.creator === 'me' && auth.user) {
      s.creatorId = auth.user.userId
      s.creatorName = auth.user.userName
    }
    if (typeof q.status === 'string') s.statuses = [q.status]
    if (typeof q.createdFrom === 'string') s.createdDateFrom = q.createdFrom
    if (typeof q.createdTo === 'string') s.createdDateTo = q.createdTo
    if (q.subscribed === '1') s.subscribed = 'Y'
    if (q.sortBy === 'viewCount' || q.sortBy === 'avgRating') {
      s.sortBy = q.sortBy
      s.sortDirection = 'DESC'
    }
    runSearch(true)
    return
  }
  // Results cached from a different user (e.g. after logout + login as
  // another account) are not valid — clear and re-run the search.
  if (s.hasSearched && s.searchedBy !== auth.user?.userId) {
    list.clear()
    runSearch(true)
    return
  }
  if (s.hasSearched && s.needsRefresh) {
    runSearch(false)
  }
})

// ?detail deep-link (notification bell): also handled on query change, so a
// bell click while already on /mcps still opens the popup.
watch(
  () => route.query.detail,
  (raw) => {
    if (typeof raw !== 'string' || raw === '') return
    const id = Number(raw)
    if (Number.isInteger(id) && id > 0) {
      detailMcpId.value = id
    }
  },
)
</script>

<template>
  <div class="sm">
    <!-- View tabs: Grid | Process Map -->
    <div class="sm-view-tabs" role="tablist" :aria-label="t('app.common.view')">
      <button
        type="button"
        role="tab"
        class="sm-view-tab"
        :class="{ 'is-active': activeView === 'grid' }"
        :aria-selected="activeView === 'grid'"
        @click="activeView = 'grid'"
      >
        <LayoutGrid :size="15" aria-hidden="true" /> {{ t('app.common.grid') }}
      </button>
      <button
        type="button"
        role="tab"
        class="sm-view-tab"
        :class="{ 'is-active': activeView === 'map' }"
        :aria-selected="activeView === 'map'"
        @click="activeView = 'map'"
      >
        <GitBranch :size="15" aria-hidden="true" /> {{ t('app.common.processMap') }}
      </button>
    </div>

    <!-- Search area -->
    <section class="search p-glass" :aria-label="t('app.common.searchAria')" @keydown="onSearchKeydown">
      <div class="search-grid">
        <PrismInput v-model="s.mcpName" :label="t('app.mcp.name')" :placeholder="t('app.common.containsPh')" />
        <PrismInput v-model="s.description" :label="t('app.common.description')" :placeholder="t('app.common.containsPh')" />
        <div class="sm-field">
          <label class="p-label">{{ t('app.common.tag') }}</label>
          <div class="sm-tags" role="group" :aria-label="t('app.common.tags')">
            <span v-for="(tag, i) in s.tags" :key="tag" class="sm-tag">
              #{{ tag }}
              <button type="button" class="sm-tag-remove" :aria-label="t('app.common.removeTag')" @click="removeSearchTag(i)">×</button>
            </span>
            <input
              v-model="tagInput"
              class="sm-tag-input"
              :placeholder="t('app.common.typeTagPh')"
              @keydown="onTagKeydown"
            />
          </div>
        </div>
        <div class="sm-field">
          <label class="p-label">{{ t('app.mcp.colCreator') }}</label>
          <div class="sm-creator">
            <button type="button" class="sm-creator-search" :aria-label="t('app.common.searchUserAria')" @click="searchUserOpen = true">
              <Search :size="16" aria-hidden="true" />
            </button>
            <span v-if="s.creatorName" class="sm-creator-name">{{ s.creatorName }}</span>
            <span v-else class="sm-creator-placeholder">{{ t('app.mcp.selectCreator') }}</span>
            <button
              v-if="s.creatorId"
              type="button"
              class="sm-creator-clear"
              :aria-label="t('app.mcp.clearCreator')"
              @click="s.creatorId = null; s.creatorName = ''"
            >
              <X :size="14" aria-hidden="true" />
            </button>
          </div>
        </div>
      </div>
      <div v-show="filtersOpen" class="search-advanced">
        <PrismCombobox v-model="s.categoryIds" :label="t('app.common.category')" :placeholder="t('app.common.allCategories')" multiple clearable :options="categoryOptions" />
        <PrismCombobox :model-value="s.stageId ?? ''" :label="t('app.common.processStage')" :placeholder="t('app.common.allStages')" clearable :options="stageOptions" @update:model-value="s.stageId = $event ?? null; runSearch(true)" />
        <PrismCombobox v-model="s.statuses" :label="t('app.common.status')" :placeholder="t('app.common.allStatuses')" multiple clearable :options="STATUS_OPTIONS" />
        <PrismDatePicker v-model="s.createdDateFrom" :label="t('app.common.createdFrom')" :placeholder="t('app.common.selectDatePh')" />
        <PrismDatePicker v-model="s.createdDateTo" :label="t('app.common.createdTo')" :placeholder="t('app.common.selectDatePh')" />
        <PrismRadioGroup
          v-model="s.subscribed"
          :label="t('app.mcp.colSubscribe')"
          inline
          :options="[
            { value: 'ALL', label: t('app.mcp.subscribeAll') },
            { value: 'Y', label: t('app.mcp.subscribeY') },
            { value: 'N', label: t('app.mcp.subscribeN') },
          ]"
        />
      </div>
      <p v-if="dateRangeError" class="p-field-error" role="alert">{{ dateRangeError }}</p>
      <div class="search-actions">
        <PrismButton type="button" @click="addOpen = true">
          <Plus :size="16" aria-hidden="true" /> {{ t('app.mcp.addBtn') }}
        </PrismButton>
        <PrismButton variant="secondary" type="button" @click="onExport">
          <Download :size="16" aria-hidden="true" /> {{ t('app.mcp.downloadExcel') }}
        </PrismButton>
        <PrismButton
          v-if="selectedIds.size"
          variant="danger"
          type="button"
          @click="onDelete"
        >
          {{ t('app.mcp.deleteBtn', { n: selectedIds.size }) }}
        </PrismButton>
        <PrismButton v-if="auth.isAdmin" variant="secondary" type="button" @click="manageOpen = true">
          <SlidersHorizontal :size="16" aria-hidden="true" /> {{ t('app.mcp.manageTaxonomy') }}
          <span class="sm-admin-tag">{{ t('app.mcp.adminBadge') }}</span>
        </PrismButton>
        <button
          type="button"
          class="search-advanced-toggle"
          :aria-expanded="filtersOpen"
          @click="filtersOpen = !filtersOpen"
        >
          {{ t('app.common.advancedFilters') }}
          <span v-if="advancedActive && !filtersOpen" class="search-advanced-dot" aria-hidden="true"></span>
          <ChevronDown :size="16" aria-hidden="true" />
        </button>
        <span class="search-actions-spacer" aria-hidden="true"></span>
        <PrismButton type="button" :loading="s.loading" @click="onSearch">{{ t('app.common.search') }}</PrismButton>
        <PrismButton variant="secondary" type="button" @click="onReset">{{ t('app.common.reset') }}</PrismButton>
      </div>
    </section>

    <!-- Process map pipeline (map view only) -->
    <section v-if="activeView === 'map'" class="map-panel p-glass" :aria-label="t('app.common.processMapAria')">
      <div class="map-pipeline">
        <button
          v-for="(stage, i) in stages"
          :key="stage.id"
          type="button"
          class="map-stage"
          :class="{ 'is-active': s.stageId === stage.id, 'is-gap': stageCount(stage.id) === 0 }"
          @click="onStageClick(stage)"
        >
          <span class="map-stage-head">
            <span class="map-stage-num">{{ i + 1 }}</span>
            <span class="map-stage-name">{{ stage.name }}</span>
          </span>
          <span v-if="stage.description" class="map-stage-desc">{{ stage.description }}</span>
          <span class="map-stage-count">
            <span class="map-stage-count-num">{{ stageCount(stage.id) }}</span>
            {{ t('app.mcp.mcpCount', { n: stageCount(stage.id) }) }}
          </span>
        </button>
      </div>
    </section>

    <!-- Grid (table view) -->
    <section v-if="activeView === 'grid'" class="grid p-glass" :aria-label="t('app.mcp.listAria')">
      <PrismEmptyState
        v-if="!s.hasSearched && !s.loading && !s.error"
        :title="t('app.common.noDataFound')"
        :description="t('app.mcp.emptyDesc')"
      />
      <PrismEmptyState v-else-if="s.error" :title="t('app.mcp.loadError')">
        <p class="grid-error-text">{{ s.error }}</p>
        <PrismButton variant="secondary" @click="onSearch">{{ t('app.common.retry') }}</PrismButton>
      </PrismEmptyState>
      <template v-else>
        <div @dblclick="onGridDblClick">
        <PrismTable
          :columns="columns"
          :rows="s.items"
          row-key="id"
          :loading="s.loading"
          :caption="t('app.common.total', { n: s.totalCount })"
          :empty-text="t('app.common.noDataFound')"
        >
          <template #header-select>
            <input
              type="checkbox"
              :checked="allSelected"
              :aria-label="t('app.common.selectAllRows')"
              @change="toggleAll()"
            />
          </template>
          <template #cell-select="{ row }">
            <input
              type="checkbox"
              :checked="selectedIds.has((row as McpListItem).id)"
              :aria-label="t('app.common.selectRow', { name: (row as McpListItem).name })"
              @change="toggleRow((row as McpListItem).id)"
            />
          </template>
          <template #cell-name="{ row }">
            <span class="p-item-cell">
              <span class="p-item-chip" style="--module: var(--ds-module-mcp)" aria-hidden="true"><Plug :size="15" /></span>
              <button
                type="button"
                class="sm-name-link sm-truncate"
                :title="(row as McpListItem).name"
                @click="onNameClick((row as McpListItem).id)"
              >
                {{ (row as McpListItem).name }}
              </button>
            </span>
          </template>
          <template #cell-description="{ row }">
            <span class="sm-truncate" :title="stripHtml((row as McpListItem).description ?? '')">
              {{ stripHtml((row as McpListItem).description ?? '') || '—' }}
            </span>
          </template>
          <template #cell-categories="{ row }">
            <BadgeStack :items="(row as McpListItem).categories" tone="category" />
          </template>
          <template #cell-stages="{ row }">
            <BadgeStack :items="(row as McpListItem).stages" tone="stage" />
          </template>
          <template #cell-creatorName="{ row }">
            <span class="p-creator-cell">
              <span class="p-avatar-initials" :style="categoryStyle((row as McpListItem).creatorName ?? '')" aria-hidden="true">{{ personInitials((row as McpListItem).creatorName) }}</span>
              <span class="sm-truncate" :title="(row as McpListItem).creatorName ?? ''">
                {{ (row as McpListItem).creatorName ?? '—' }}
              </span>
            </span>
          </template>
          <template #cell-createdAt="{ row }">
            {{ formatDate((row as McpListItem).createdAt) }}
          </template>
          <template #cell-status="{ row }">
            <PrismBadge :tone="statusTone(displayStatus(row as McpListItem))">
              {{ statusLabel(displayStatus(row as McpListItem)) }}
            </PrismBadge>
          </template>
          <template #cell-viewCount="{ row }">
            {{ (row as McpListItem).viewCount }}
          </template>
          <template #cell-downloadCount="{ row }">
            {{ (row as McpListItem).downloadCount }}
          </template>
          <template #cell-rating="{ row }">
            <span v-if="(row as McpListItem).avgRating != null" class="sm-rating">
              <span class="p-rating-star" aria-hidden="true">★</span> {{ (row as McpListItem).avgRating!.toFixed(1) }} ({{ (row as McpListItem).ratingCount }})
            </span>
            <span v-else class="sm-norating">{{ t('app.common.noRating') }}</span>
          </template>
          <template #cell-subscribe="{ row }">
            <button
              v-if="canSubscribe(row as McpListItem)"
              type="button"
              class="sm-bell"
              :class="{ 'is-subscribed': (row as McpListItem).subscribed }"
              :aria-label="t('app.mcp.colSubscribe')"
              @click="toggleSubscribe(row as McpListItem)"
            >
              <Bell :size="16" :fill="(row as McpListItem).subscribed ? 'currentColor' : 'none'" aria-hidden="true" />
            </button>
          </template>
        </PrismTable>
        </div>

        <div class="sm-pager">
          <div class="sm-pagesize">
            <span class="sm-pagesize-label">{{ t('app.common.rows') }}</span>
            <PrismCombobox
              :model-value="s.pageSize"
              readonly
              :aria-label="t('app.common.rowsPerPage')"
              :options="PAGE_SIZES.map((size) => ({ value: size, label: String(size) }))"
              @update:model-value="onPageSize(Number($event))"
            />
          </div>
          <PrismPagination
            :page="s.page"
            :page-size="s.pageSize"
            :total="s.totalCount"
            @update:page="onPage"
          />
        </div>
      </template>
    </section>

    <!-- Card grid (Process Map view) -->
    <section v-else class="grid p-glass" :aria-label="t('app.mcp.cardsAria')">
      <PrismEmptyState
        v-if="!s.hasSearched && !s.loading && !s.error"
        :title="t('app.common.noDataFound')"
        :description="t('app.mcp.emptyDesc')"
      />
      <PrismEmptyState v-else-if="s.error" :title="t('app.mcp.loadError')">
        <p class="grid-error-text">{{ s.error }}</p>
        <PrismButton variant="secondary" @click="onSearch">{{ t('app.common.retry') }}</PrismButton>
      </PrismEmptyState>
      <template v-else>
        <div v-if="s.items.length" class="map-columns" tabindex="0">
          <section
            v-for="col in mapColumns"
            :key="col.key"
            class="map-column"
            :aria-label="col.name"
          >
            <header class="map-column-head">
              <span>{{ col.name }}</span>
              <span class="map-column-count">{{ col.count }}</span>
            </header>
            <div class="map-column-list" tabindex="0" :aria-label="col.name">
          <div
            v-for="item in col.items"
            :key="item.id"
            class="skill-card"
            role="button"
            tabindex="0"
            @click="openDetail(item.id)"
            @keydown.enter="openDetail(item.id)"
          >
            <div class="sc-top">
              <span class="sc-name" :title="item.name">{{ item.name }}</span>
              <PrismBadge :tone="statusTone(item.status)">{{ statusLabel(item.status) }}</PrismBadge>
            </div>
            <p class="sc-desc" :title="stripHtml(item.description ?? '')">
              {{ stripHtml(item.description ?? '') || '—' }}
            </p>
            <div class="sc-badges">
              <BadgeStack :items="item.categories" tone="category" />
              <BadgeStack :items="item.stages" tone="stage" />
            </div>
            <div class="sc-foot">
              <span>{{ item.creatorName ?? '—' }}</span>
              <span aria-hidden="true">·</span>
              <span>{{ t('app.common.views', { n: item.viewCount }) }}</span>
              <span v-if="item.avgRating != null" class="sc-rating">★ {{ item.avgRating.toFixed(1) }}</span>
              <span v-else class="sc-norating">{{ t('app.common.noRating') }}</span>
            </div>
          </div>
              <p v-if="!col.items.length" class="map-column-empty">{{ t('app.common.noDataFound') }}</p>
            </div>
          </section>
        </div>
        <PrismEmptyState v-else :title="t('app.common.noDataFound')" :description="t('app.mcp.noMatchDesc')" />

        <div class="sm-pager">
          <div class="sm-pagesize">
            <span class="sm-pagesize-label">{{ t('app.common.rows') }}</span>
            <PrismCombobox
              :model-value="s.pageSize"
              readonly
              :aria-label="t('app.common.rowsPerPage')"
              :options="PAGE_SIZES.map((size) => ({ value: size, label: String(size) }))"
              @update:model-value="onPageSize(Number($event))"
            />
          </div>
          <PrismPagination
            :page="s.page"
            :page-size="s.pageSize"
            :total="s.totalCount"
            @update:page="onPage"
          />
        </div>
      </template>
    </section>

    <!-- Add MCP -->
    <AddMcpPopup v-model:open="addOpen" @saved="onSaved" />

    <!-- Manage Categories & Stages (admin) -->
    <ManageMcpTaxonomyPopup v-model:open="manageOpen" @changed="onTaxonomyChanged" />

    <!-- Search User (Creator field) -->
    <SearchUserPopup v-model:open="searchUserOpen" @selected="onUserSelected" />

    <!-- MCP Detail -->
    <McpDetailPopup
      :mcp-id="detailMcpId"
      @close="detailMcpId = null"
      @updated="runSearch(false)"
    />

    <!-- Delete confirm -->
    <PrismDialog
      v-model="deleteConfirm"
      :title="t('app.mcp.deleteTitle')"
      size="sm"
      :close-on-overlay="false"
    >
      <p class="sm-confirm-text">
        {{ t('app.mcp.deleteDesc', { n: selectedIds.size }) }}
      </p>
      <template #footer>
        <PrismButton variant="secondary" @click="deleteConfirm = false">{{ t('app.common.cancel') }}</PrismButton>
        <PrismButton variant="danger" :loading="deleting" @click="confirmDelete">{{ t('app.common.delete') }}</PrismButton>
      </template>
    </PrismDialog>

    <!-- Delete denied alert -->
    <PrismDialog
      v-model="deleteDeniedOpen"
      :title="t('app.mcp.deleteDeniedTitle')"
      size="md"
      :close-on-overlay="false"
    >
      <p class="sm-confirm-text">
        {{ t('app.mcp.deleteDeniedDesc') }}
      </p>
      <p class="sm-denied-title">{{ t('app.mcp.deleteDeniedList') }}</p>
      <ul class="sm-denied-list">
        <li v-for="d in deleteDenied" :key="d.id">
          {{ t('app.mcp.cannotDeleteItem', { name: d.name, creator: d.creatorName ?? t('app.common.unknown') }) }}
        </li>
      </ul>
      <p class="sm-confirm-text">
        {{ t('app.mcp.deleteDeniedTotal', { n: selectedIds.size, m: deleteDenied.length }) }}
      </p>
      <template #footer>
        <PrismButton @click="deleteDeniedOpen = false">{{ t('app.common.close') }}</PrismButton>
      </template>
    </PrismDialog>
  </div>
</template>

<style scoped>
.sm {
  display: grid;
  gap: var(--ds-space-4);
  width: 100%;
}

.search {
  padding: var(--ds-space-4);
  display: grid;
  gap: var(--ds-space-3);
}
.search-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: var(--ds-space-3);
}
@media (max-width: 1199px) {
  .search-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
@media (max-width: 899px) {
  .search-grid {
    grid-template-columns: 1fr;
  }
}
.sm-field {
  display: grid;
  gap: var(--ds-space-1);
  font-size: var(--ds-text-size-dense);
  min-width: 0;
  align-content: start;
}
.sm-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--ds-space-1);
  padding: 0 var(--ds-space-3);
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-sm);
  background: var(--ds-input-background);
  /* 36px = 34px input + 2px border, matches .p-input-wrap in compact mode */
  min-height: 36px;
  box-sizing: border-box;
  font-size: var(--ds-text-size-dense);
  transition: border-color var(--ds-duration-fast), background var(--ds-duration-fast), box-shadow var(--ds-duration-fast);
}
@media (hover: hover) {
  .sm-tags:hover:not(:focus-within),
  .sm-creator:hover {
    border-color: var(--ds-color-border-strong);
    background: var(--ds-input-hover-background);
  }
}
.sm-tags:focus-within,
.sm-creator:focus-within {
  border-color: var(--ds-color-accent);
  background: var(--ds-input-focus-background);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--ds-color-accent) 10%, transparent);
}
.sm-tag {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-1);
  padding: 1px var(--ds-space-2);
  border: 1px solid var(--ds-color-border);
  border-radius: 20px;
  background: color-mix(in srgb, var(--ds-color-accent) 6%, transparent);
  color: var(--ds-color-text-secondary);
  font-size: var(--ds-text-size-caption);
}
.sm-tag-remove {
  border: none;
  background: none;
  cursor: pointer;
  color: var(--ds-color-text-muted);
  font-size: var(--ds-text-size-body);
  line-height: 1;
  padding: 0;
}
@media (hover: hover) { .sm-tag-remove:hover { color: var(--ds-color-danger); } }
.sm-tag-input {
  flex: 1;
  min-width: 120px;
  min-height: 34px;
  border: none;
  background: none;
  color: var(--ds-color-text-primary);
  font-family: var(--ds-font-sans);
  font-size: var(--ds-text-size-control-dense);
  padding: 2px 0;
  outline: none;
}
.sm-tag-input::placeholder {
  color: var(--ds-color-text-muted);
}
.sm-creator {
  display: flex;
  align-items: center;
  gap: var(--ds-space-2);
  padding: 0 10px;
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-sm);
  background: var(--ds-input-background);
  color: var(--ds-color-text-primary);
  /* 36px = 34px input + 2px border, matches .p-input-wrap in compact mode */
  min-height: 36px;
  box-sizing: border-box;
  font-size: var(--ds-text-size-dense);
  cursor: pointer;
  transition: border-color var(--ds-duration-fast), background var(--ds-duration-fast), box-shadow var(--ds-duration-fast);
}
.sm-creator-placeholder {
  color: var(--ds-color-text-secondary);
}
.sm-creator-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sm-creator-search,
.sm-creator-clear {
  border: none;
  background: none;
  cursor: pointer;
  color: var(--ds-color-accent);
  display: inline-flex;
  align-items: center;
}
.sm-creator-clear {
  color: var(--ds-color-text-secondary);
}
.search-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--ds-space-3);
  flex-wrap: wrap;
}
.search-actions-spacer {
  flex: 1;
}

.grid {
  padding: var(--ds-space-4);
}
.sm-name-link {
  border: none;
  background: none;
  padding: 0;
  color: var(--ds-color-text-primary);
  font: inherit;
  font-weight: var(--ds-text-weight-medium);
  cursor: pointer;
  text-align: left;
  display: inline-block;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}
.sm-name-link:hover {
  color: var(--ds-color-accent);
  text-decoration: underline;
}
.sm-truncate {
  display: inline-block;
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}
.sm-rating {
  color: var(--ds-color-text-secondary);
}
.sm-norating {
  color: var(--ds-color-text-secondary);
  font-size: var(--ds-text-size-dense);
}
.grid-error-text {
  color: var(--ds-color-danger);
  font-size: var(--ds-text-size-dense);
}

.sm-pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--ds-space-3);
  margin-top: var(--ds-space-4);
  flex-wrap: wrap;
}
/* Rows (page size) — compact: label + 30px combobox, narrow width. */
.sm-pagesize {
  display: flex;
  align-items: center;
  gap: var(--ds-space-2);
  flex-shrink: 0;
}
.sm-pagesize-label {
  font-size: var(--ds-text-size-dense);
  font-weight: var(--ds-text-weight-medium);
  color: var(--ds-color-text-secondary);
}
/* The combobox has no label of its own — PrismFormField still renders an
   empty <label> row; hide it so the control sits on the same line as "Rows". */
.sm-pagesize :deep(.p-field) {
  gap: 0;
}
.sm-pagesize :deep(.p-field > label:empty) {
  display: none;
}
.sm-pagesize :deep(.p-combobox) {
  width: 84px;
  font-size: var(--ds-text-size-caption);
}
.sm-pagesize :deep(.p-input-wrap),
.sm-pagesize :deep(.p-input-wrap) input {
  min-height: 30px;
  font-size: var(--ds-text-size-caption);
  padding: 0 var(--ds-space-2);
}
.sm-confirm-text {
  color: var(--ds-color-text-primary);
}
.sm-denied-title {
  font-weight: var(--ds-text-weight-semibold);
  color: var(--ds-color-text-primary);
}
.sm-denied-list {
  margin: 0;
  padding-left: var(--ds-space-5);
  color: var(--ds-color-text-primary);
  display: grid;
  gap: var(--ds-space-1);
}
.sm-bell {
  border: none;
  background: none;
  cursor: pointer;
  color: var(--ds-color-text-secondary);
  display: inline-flex;
  align-items: center;
  padding: 0;
}
.sm-bell.is-subscribed {
  color: var(--ds-color-accent);
}

/* ── View tabs (Grid | Process Map) ─────────────────────────────────────── */
/* Segmented control pill kiểu OneDrive (Ảnh/Tệp): rãnh tối, đoạn đang
   chọn là pill sáng nổi lên. */
.sm-view-tabs {
  display: inline-flex;
  align-self: flex-start;
  gap: 2px;
  padding: 3px;
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-pill);
  background: var(--ds-color-surface-1);
}
.sm-view-tab {
  display: inline-flex;
  align-items: center;
  gap: var(--ds-space-2);
  padding: 6px 18px;
  border: none;
  border-radius: var(--ds-radius-pill);
  background: none;
  cursor: pointer;
  color: var(--ds-color-text-secondary);
  font: inherit;
  font-size: var(--ds-text-size-body);
  transition: background var(--ds-duration-fast) var(--ds-ease), color var(--ds-duration-fast) var(--ds-ease);
}
.sm-view-tab:hover {
  color: var(--ds-color-text-primary);
}
.sm-view-tab.is-active {
  color: var(--ds-color-text-primary);
  font-weight: var(--ds-text-weight-semibold);
  background: var(--ds-color-surface-3);
  box-shadow: 0 1px 4px var(--ds-scrim-35);
}
.sm-admin-tag {
  font-size: var(--ds-text-size-eyebrow);
  color: var(--ds-color-text-muted);
  border: 1px solid var(--ds-color-border);
  border-radius: 4px;
  padding: 1px 5px;
}

/* ── Process map pipeline ───────────────────────────────────────────────── */
.map-panel {
  padding: var(--ds-space-5);
}
.map-pipeline {
  display: grid;
  /* auto-fit: as many 150px+ columns as fit, items stretch to fill the row —
     7 stages share one full-width row; an 8th wraps when no column fits. */
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 12px;
}
.map-stage {
  display: grid;
  gap: 4px;
  justify-items: start;
  text-align: left;
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-md);
  background: var(--ds-input-background);
  padding: 14px 12px;
  cursor: pointer;
  color: var(--ds-color-text-primary);
  font: inherit;
  transition: border-color var(--ds-duration-fast) var(--ds-ease),
    background var(--ds-duration-fast) var(--ds-ease);
}
.map-stage:hover {
  border-color: var(--ds-color-border-strong);
}
.map-stage.is-active {
  border-color: var(--ds-color-accent);
  background: color-mix(in srgb, var(--ds-color-accent) 10%, transparent);
  box-shadow: var(--ds-shadow-card);
}
.map-stage.is-gap {
  border-style: dashed;
}
.map-stage-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.map-stage-num {
  flex-shrink: 0;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: var(--ds-text-size-title-dialog);
  font-weight: var(--ds-text-weight-semibold);
  color: var(--ds-color-rank);
  border: 1px solid var(--ds-color-border-strong);
}
.map-stage.is-active .map-stage-num {
  background: var(--ds-color-accent);
  color: var(--ds-color-space-950);
}
.map-stage-name {
  font-weight: var(--ds-text-weight-semibold);
  font-size: var(--ds-text-size-body);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.map-stage-desc {
  font-size: var(--ds-text-size-body);
  line-height: 1.4;
  color: var(--ds-color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 40px;
}
.map-stage-count {
  font-size: var(--ds-text-size-body);
  color: var(--ds-color-text-muted);
}
.map-stage-count-num {
  font-size: var(--ds-text-size-kpi);
  font-weight: var(--ds-text-weight-semibold);
  line-height: 1;
  color: var(--ds-color-text-primary);
}
.map-stage.is-active .map-stage-count-num {
  color: var(--ds-color-accent);
}
.map-stage.is-gap .map-stage-count {
  color: var(--ds-color-warning);
}
.map-stage.is-gap .map-stage-count-num {
  color: var(--ds-color-warning);
}

/* ── Card grid (Process Map view) ───────────────────────────────────────── */
.card-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--ds-space-4);
}
@media (max-width: 1199px) { .card-grid { grid-template-columns: repeat(2, 1fr); } }
@media (max-width: 799px) { .card-grid { grid-template-columns: 1fr; } }
.skill-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  border: 1px solid var(--ds-color-border);
  border-radius: var(--ds-radius-md);
  background: var(--ds-input-background);
  padding: var(--ds-space-4);
  cursor: pointer;
  transition: border-color var(--ds-duration-fast) var(--ds-ease),
    transform var(--ds-duration-fast) var(--ds-ease);
}
.skill-card:hover {
  border-color: var(--ds-color-border-strong);
  transform: translateY(-2px);
}
.sc-top {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}
.sc-name {
  flex: 1;
  font-weight: var(--ds-text-weight-medium);
  font-size: var(--ds-text-size-body);
  color: var(--ds-color-item-name);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sc-desc {
  margin: 0;
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-secondary);
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.sc-badges {
  display: grid;
  gap: 6px;
}
.sc-badges .bs {
  max-width: none;
}
.sc-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--ds-text-size-caption);
  color: var(--ds-color-text-muted);
  margin-top: auto;
  padding-top: 8px;
  border-top: 1px solid var(--ds-overlay-08);
}
.sc-rating {
  margin-left: auto;
  color: var(--ds-color-text-secondary);
}
.sc-norating {
  margin-left: auto;
  color: var(--ds-color-text-muted);
}
</style>
