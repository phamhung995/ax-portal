import { api, request } from '@/lib/api'
import type {
  BountyClaim,
  BountyDispute,
  CheckInResult,
  DisputeDecision,
  EarnRule,
  GamificationMe,
  Perk,
  PointsHistoryPage,
  RedeemResult,
} from './types'

export const gamificationApi = {
  me: () => request<GamificationMe>(api.get('/gamification/me')),
  checkIn: () => request<CheckInResult>(api.post('/gamification/check-in')),
  history: (page: number, pageSize: number, type?: string) =>
    request<PointsHistoryPage>(
      api.get('/gamification/history', {
        params: { page, pageSize, type: type || undefined },
      }),
    ),
  perks: () => request<Perk[]>(api.get('/gamification/perks')),
  redeem: (code: string, skillId?: number) =>
    request<RedeemResult>(
      api.post(`/gamification/perks/${code}/redeem`, skillId != null ? { skillId } : {}),
    ),
  earnRules: () => request<EarnRule[]>(api.get('/gamification/earn-rules')),
}

export const bountyApi = {
  /** Stake (or re-stake after REFUNDED/EXPIRED) a bounty — request creator only. */
  stake: (requestId: number, points: number) =>
    request<void>(api.post(`/skill-requests/${requestId}/bounty`, { points })),
  claims: (requestId: number) =>
    request<BountyClaim[]>(api.get(`/skill-requests/${requestId}/claims`)),
  createClaim: (requestId: number, skillId: number) =>
    request<void>(api.post(`/skill-requests/${requestId}/claims`, { skillId })),
  acceptClaim: (claimId: number) =>
    request<void>(api.post(`/skill-requests/claims/${claimId}/accept`)),
  rejectClaim: (claimId: number, reason: string) =>
    request<void>(api.post(`/skill-requests/claims/${claimId}/reject`, { reason })),
  disputeClaim: (claimId: number, reason: string) =>
    request<void>(api.post(`/skill-requests/claims/${claimId}/dispute`, { reason })),
  // ── Admin disputes ──────────────────────────────────────────────────────
  disputes: () => request<BountyDispute[]>(api.get('/admin/bounty/disputes')),
  resolveDispute: (claimId: number, decision: DisputeDecision, note?: string) =>
    request<void>(
      api.post(`/admin/bounty/disputes/${claimId}/resolve`, {
        decision,
        note: note?.trim() || undefined,
      }),
    ),
}
