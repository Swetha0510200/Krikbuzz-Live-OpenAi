import axios from 'axios';

const API_BASE = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');

export function getWsUrl(matchId, since = 0) {
  const configured = (import.meta.env.VITE_WS_BASE_URL || '').replace(/\/$/, '');
  if (configured) {
    return `${configured}/ws?matchId=${encodeURIComponent(matchId)}&since=${encodeURIComponent(since)}`;
  }
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
  return `${protocol}//${window.location.host}/ws?matchId=${encodeURIComponent(matchId)}&since=${encodeURIComponent(since)}`;
}

export const api = axios.create({
  baseURL: API_BASE,
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 15000,
});

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('krikbuzz_token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

export function extractErrorMessage(err, fallback = 'Something went wrong. Please try again.') {
  if (err?.response?.data?.message) return err.response.data.message;
  if (err?.message) return err.message;
  return fallback;
}

export const matchApi = {
  getHealth: () => api.get('/api/health').then((r) => r.data),
  listMatches: () => api.get('/api/matches').then((r) => r.data),
  getMatch: (id) => api.get(`/api/matches/${encodeURIComponent(id)}`).then((r) => r.data),
  getBallsSince: (id, since = 0, limit = 500) =>
    api.get(`/api/matches/${encodeURIComponent(id)}/balls`, { params: { since, limit } }).then((r) => r.data),
  getLatestBalls: (id, cycleOnly = true, limit = 300) =>
    api.get(`/api/matches/${encodeURIComponent(id)}/balls/latest`, { params: { cycleOnly, limit } }).then((r) => r.data),
  getAnalytics: (id) => api.get(`/api/matches/${encodeURIComponent(id)}/analytics`).then((r) => r.data),
  getSummaries: (id) => api.get(`/api/matches/${encodeURIComponent(id)}/summaries`).then((r) => r.data),
  getWsStats: (id) => api.get(`/api/matches/${encodeURIComponent(id)}/ws-stats`).then((r) => r.data),
  getLeaderboard: (id) => api.get(`/api/matches/${encodeURIComponent(id)}/leaderboard`).then((r) => r.data),
  getMyPredictions: (id) => api.get(`/api/matches/${encodeURIComponent(id)}/predictions/me`).then((r) => r.data),
  submitPrediction: (id, payload) =>
    api.post(`/api/matches/${encodeURIComponent(id)}/predictions`, payload).then((r) => r.data),
  getChat: (id) => api.get(`/api/matches/${encodeURIComponent(id)}/chat`).then((r) => r.data),
  postChat: (id, text) =>
    api.post(`/api/matches/${encodeURIComponent(id)}/chat`, { text }).then((r) => r.data),
  askMatch: (id, question) =>
    api.post(`/api/matches/${encodeURIComponent(id)}/ask`, { question }).then((r) => r.data),
  simulate: (id, balls = 1) =>
    api.post(`/api/matches/${encodeURIComponent(id)}/simulate`, { balls }).then((r) => r.data),
};

export const authApi = {
  signup: (payload) => api.post('/api/auth/signup', payload).then((r) => r.data),
  login: (payload) => api.post('/api/auth/login', payload).then((r) => r.data),
  me: () => api.get('/api/auth/me').then((r) => r.data),
};

export const adminApi = {
  getOverview: () => api.get('/api/admin/overview').then((r) => r.data),
  listMatches: () => api.get('/api/admin/matches').then((r) => r.data),
  createMatch: (payload) => api.post('/api/admin/matches', payload).then((r) => r.data),
  updateMatch: (id, payload) => api.patch(`/api/admin/matches/${encodeURIComponent(id)}`, payload).then((r) => r.data),
  updateMatchStatus: (id, payload) =>
    api.post(`/api/admin/matches/${encodeURIComponent(id)}/status`, payload).then((r) => r.data),
  advanceInnings: (id) =>
    api.post(`/api/admin/matches/${encodeURIComponent(id)}/innings/advance`).then((r) => r.data),
  pauseSimulator: () => api.post('/api/admin/simulator/pause').then((r) => r.data),
  resumeSimulator: () => api.post('/api/admin/simulator/resume').then((r) => r.data),
  listUsers: () => api.get('/api/admin/users').then((r) => r.data),
  updateUserRole: (id, role) =>
    api.patch(`/api/admin/users/${encodeURIComponent(id)}/role`, { role }).then((r) => r.data),
  getMatchPredictions: (id) =>
    api.get(`/api/admin/matches/${encodeURIComponent(id)}/predictions`).then((r) => r.data),
  listChat: (matchId) =>
    api.get('/api/admin/chat', { params: matchId ? { matchId } : {} }).then((r) => r.data),
  deleteChatMessage: (messageId) =>
    api.delete(`/api/admin/chat/${encodeURIComponent(messageId)}`).then((r) => r.data),
  getAiStatus: () => api.get('/api/admin/ai/status').then((r) => r.data),
};
