/**
 * Label resolution for backend-driven codes (earn actions, ledger types,
 * perk / achievement / bounty statuses). The i18n store returns the raw key
 * when a translation is missing, so a label helper can detect the miss and
 * fall back to a prettified code (or the backend-provided name) instead of
 * leaking `app.gamification.action.X` into the UI.
 */
type Translate = (key: string, vars?: Record<string, string | number>) => string

function prettify(code: string): string {
  return code
    .toLowerCase()
    .split('_')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ')
}

export function codeLabel(t: Translate, keyPrefix: string, code: string, fallback?: string | null): string {
  const key = `${keyPrefix}.${code}`
  const label = t(key)
  if (label !== key) return label
  return fallback?.trim() || prettify(code)
}

/** Earn-rule action / ledger transaction type. */
export const actionLabel = (t: Translate, code: string) =>
  codeLabel(t, 'app.gamification.action', code)

/** Perk name — i18n first, backend seed name as fallback. */
export const perkLabel = (t: Translate, code: string, backendName?: string | null) =>
  codeLabel(t, 'app.gamification.perk', code, backendName)

/** Perk description — i18n first, backend seed description as fallback. */
export const perkDescLabel = (t: Translate, code: string, backendDesc?: string | null) => {
  const key = `app.gamification.perkDesc.${code}`
  const label = t(key)
  return label !== key ? label : (backendDesc ?? '')
}

export const achievementLabel = (t: Translate, code: string) =>
  codeLabel(t, 'app.gamification.achievement', code)

export const bountyStatusLabel = (t: Translate, status: string) =>
  codeLabel(t, 'app.bounty.status', status)

export const claimStatusLabel = (t: Translate, status: string) =>
  codeLabel(t, 'app.bounty.claimStatus', status)

export const claimTypeLabel = (t: Translate, claimType: string) =>
  codeLabel(t, 'app.bounty.claimType', claimType)

/** Whole days from now until an ISO timestamp (ceil; negative when past). */
export function daysUntil(iso: string | null | undefined): number | null {
  if (!iso) return null
  const ms = new Date(iso).getTime() - Date.now()
  if (Number.isNaN(ms)) return null
  return Math.ceil(ms / 86_400_000)
}
