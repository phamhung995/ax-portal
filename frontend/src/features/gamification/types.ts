/**
 * Gamification + bounty DTOs (BA §10–§11). Shapes mirror the backend
 * contract exactly — see api.ts for the endpoints.
 */

export interface ActivePerk {
  code: string
  name: string
  expiresAt: string | null
  refSkillId: number | null
}

export interface Achievement {
  /** FIRST_STEP | STREAK_7 | STREAK_30 */
  code: string
  awardedAt: string
}

export interface GamificationMe {
  balance: number
  checkedInToday: boolean
  streak: number
  freezeCount: number
  earlyAccess: boolean
  activePerks: ActivePerk[]
  achievements: Achievement[]
}

export interface CheckInResult {
  balance: number
  streak: number
  pointsEarned: number
  bonusEarned: number
  alreadyCheckedIn: boolean
  freezeUsed: boolean
}

export interface PointsTransaction {
  id: number
  type: string
  amount: number
  balanceAfter: number
  refType: string | null
  refId: number | null
  note: string | null
  createdAt: string
}

export interface PointsHistoryPage {
  items: PointsTransaction[]
  total: number
  page: number
  pageSize: number
}

export interface Perk {
  /** STREAK_FREEZE | BOOST_SMALL | BOOST_LARGE | PRIORITY_REVIEW | EARLY_ACCESS */
  code: string
  name: string
  description: string | null
  cost: number
  durationDays: number | null
  ownedActiveCount: number
}

export interface RedeemResult {
  code: string
  balance: number
  expiresAt: string | null
  refSkillId: number | null
}

export interface EarnRule {
  action: string
  points: number
  dailyCap: number | null
}

/** Ledger / earn-rule action codes the UI knows how to label + filter by.
 *  Unknown codes from the backend still render (prettified) — see labels.ts. */
export const POINTS_ACTION_CODES = [
  'CHECK_IN',
  'CHECK_IN_BONUS',
  'STREAK_BONUS',
  'SKILL_APPROVED',
  'PUBLISH_SKILL',
  'RATING',
  'COMMENT',
  'COMMENT_BONUS',
  'VOTE',
  'READ_NEWS',
  'INSTALL',
  'INSTALL_AUTHOR',
  'FULFILL_REQUEST',
  'BOUNTY_STAKE',
  'BOUNTY_AWARD',
  'BOUNTY_REFUND',
  'PERK_REDEEM',
  'ACHIEVEMENT',
  'FIRST_STEP_BONUS',
  'PENALTY',
] as const

// ── Bounty (Skill Market, BA §11) ─────────────────────────────────────────

export type BountyStatus = 'NONE' | 'ACTIVE' | 'FULFILLED' | 'EXPIRED' | 'REFUNDED'

export type ClaimStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'DISPUTED' | 'AUTO_AWARDED'

export interface BountyClaim {
  id: number
  skillId: number
  skillName: string | null
  skillStatus: string | null
  claimantId: number
  claimantName: string | null
  claimType: 'BUILD' | 'MATCH'
  status: ClaimStatus
  decideBy: string | null
  createdAt: string
  rejectReason: string | null
}

export interface BountyDispute {
  claimId: number
  requestId: number
  requestTitle: string | null
  bountyPoints: number
  skillId: number
  skillName: string | null
  claimantId: number
  claimantName: string | null
  /** Backend names the requester "creator"; both spellings accepted. */
  creatorId?: number
  creatorName?: string | null
  requesterId?: number
  requesterName?: string | null
  claimType?: string
  disputeReason: string | null
  disputedBy: number | null
  createdAt: string
}

export type DisputeDecision = 'AWARD' | 'REFUND' | 'REJECT_CLAIM'

export const BOUNTY_MIN_POINTS = 50
export const BOUNTY_MAX_POINTS = 5000
