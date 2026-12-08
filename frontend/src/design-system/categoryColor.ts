/**
 * Category identity colour: a category name always maps to the same
 * palette slot (--ds-cat-1..6), so the same category looks identical
 * in every list, grid and detail popup. Colour is identity only —
 * badge text/background/border derive from the slot via color-mix.
 */
export function categoryStyle(name: string): Record<string, string> {
  let hash = 0
  for (let i = 0; i < name.length; i++) {
    hash = (hash * 31 + name.charCodeAt(i)) >>> 0
  }
  return { '--cat': `var(--ds-cat-${(hash % 6) + 1})` }
}

/** Initials for the creator avatar chip (first letters of first/last word). */
export function personInitials(name: string | null | undefined): string {
  const parts = (name ?? '').trim().split(/\s+/).filter(Boolean)
  if (!parts.length) return '?'
  const first = parts[0]?.[0] ?? ''
  const last = parts.length > 1 ? (parts[parts.length - 1]?.[0] ?? '') : ''
  return (first + last).toUpperCase()
}
