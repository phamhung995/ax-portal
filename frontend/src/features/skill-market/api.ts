import { api, request } from '@/lib/api'
import type {
  SkillRequestFeedItem,
  SkillRequestFeedResult,
  SkillRequestCommentPage,
  SkillRequestSuggestions,
  SkillRequestStatsResult,
} from './types'

export const skillRequestApi = {
  /** Feed page ranked by (vote*2 + comment) * time decay, or sortBy=reputation for best-first. */
  feed: (cursor: string | null, limit = 10, mine = false, title?: string, sortBy?: string) =>
    request<SkillRequestFeedResult>(
      api.get('/skill-requests/feed', {
        params: {
          cursor: cursor || undefined,
          limit,
          mine: mine || undefined,
          title: title || undefined,
          sortBy: sortBy || undefined,
        },
      })
    ),
  detail: (id: number) =>
    request<SkillRequestFeedItem>(api.get(`/skill-requests/${id}`)),
  /** The N most recently created requests (newest first) — Home "New Request" card. */
  recent: (limit = 5) =>
    request<SkillRequestFeedItem[]>(api.get('/skill-requests/recent', { params: { limit } })),
  create: (payload: { title: string; description?: string; hashtags: string[]; files?: File[]; bountyPoints?: number }) => {
    const form = new FormData()
    form.append('title', payload.title)
    if (payload.description) form.append('description', payload.description)
    form.append('hashtags', JSON.stringify(payload.hashtags))
    // Bounty escrow (BA §11): points are locked as soon as the request posts.
    if (payload.bountyPoints != null && payload.bountyPoints > 0) {
      form.append('bountyPoints', String(payload.bountyPoints))
    }
    for (const file of payload.files ?? []) form.append('file', file)
    return request<number>(api.post('/skill-requests', form))
  },
  downloadFile: async (id: number, fileId: number): Promise<void> => {
    const response = await api.get(`/skill-requests/${id}/files/${fileId}/download`, {
      responseType: 'blob',
      transformResponse: (data) => data,
    })
    const disposition = response.headers['content-disposition'] as string | undefined
    const match = disposition?.match(/filename="?([^";]+)"?/)
    const filename = match?.[1] ?? 'skill-request-file'
    const url = URL.createObjectURL(response.data as Blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = filename
    anchor.click()
    URL.revokeObjectURL(url)
  },
  vote: (id: number) => request<void>(api.post(`/skill-requests/${id}/vote`)),
  unvote: (id: number) => request<void>(api.delete(`/skill-requests/${id}/vote`)),
  // ── Fulfillment (GĐ5, Q8) ──────────────────────────────────────────────
  /** Proposes an APPROVED skill as the answer; requester has 7 days to decide. */
  proposeFulfillment: (id: number, skillId: number) =>
    request<void>(api.post(`/skill-requests/${id}/propose-fulfillment`, { skillId })),
  /** Requester decision on a pending fulfillment. */
  fulfillmentDecision: (id: number, accept: boolean) =>
    request<void>(api.post(`/skill-requests/${id}/fulfillment-decision`, { accept })),
  update: (id: number, payload: { title: string; description?: string; hashtags: string[]; files?: File[]; removeFileIds?: number[] }) => {
    const form = new FormData()
    form.append('title', payload.title)
    if (payload.description) form.append('description', payload.description)
    form.append('hashtags', JSON.stringify(payload.hashtags))
    for (const file of payload.files ?? []) form.append('file', file)
    for (const fileId of payload.removeFileIds ?? []) form.append('removeFileIds', String(fileId))
    return request<number>(api.put(`/skill-requests/${id}`, form))
  },
  delete: (id: number) => request<void>(api.delete(`/skill-requests/${id}`)),
  // ── Comments ──────────────────────────────────────────────────────────────
  /** @mention autocomplete: up to 10 users matching the query (name/email). */
  mentionUsers: (q: string, signal?: AbortSignal) =>
    request<{ id: number; name: string }[]>(api.get('/skill-requests/mention-users', { params: { q }, signal })),
  comments: (id: number, page = 1, size = 10) =>
    request<SkillRequestCommentPage>(api.get(`/skill-requests/${id}/comments`, { params: { page, size } })),
  addComment: (id: number, content: string, linkedSkillId?: number, parentId?: number) =>
    request<void>(api.post(`/skill-requests/${id}/comments`, { content, linkedSkillId, parentId })),
  deleteComment: (id: number, commentId: number) =>
    request<void>(api.delete(`/skill-requests/${id}/comments/${commentId}`)),
  updateComment: (id: number, commentId: number, content: string) =>
    request<void>(api.put(`/skill-requests/${id}/comments/${commentId}`, { content })),
  resolveComment: (id: number, commentId: number) =>
    request<void>(api.put(`/skill-requests/${id}/comments/${commentId}/resolve`)),
  likeComment: (id: number, commentId: number) =>
    request<void>(api.post(`/skill-requests/${id}/comments/${commentId}/like`)),
  unlikeComment: (id: number, commentId: number) =>
    request<void>(api.delete(`/skill-requests/${id}/comments/${commentId}/like`)),
  // ── Duplicate suggestions (option A) ──────────────────────────────────────
  suggestions: (keyword: string) =>
    request<SkillRequestSuggestions>(api.get('/skill-requests/suggestions', { params: { keyword } })),
  // ── Sidebar stats (top-10 cards) ──────────────────────────────────────────
  stats: () => request<SkillRequestStatsResult>(api.get('/skill-requests/stats')),
}
