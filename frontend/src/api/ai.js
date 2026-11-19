import { request } from '@/api/request'

export function sendAiMessage(message, conversationId = null) {
  return request('/ai/chat', { method: 'POST', body: { message, conversationId } })
}

export function deleteAiConversation(conversationId) {
  return request(`/ai/conversations/${encodeURIComponent(conversationId)}`, { method: 'DELETE' })
}
