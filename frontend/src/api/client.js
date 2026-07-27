import axios from 'axios'

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || ''
})

const TOKEN_KEY = 'agent_api_key'

export function setAgentToken(token) {
  if (!token) {
    localStorage.removeItem(TOKEN_KEY)
    return
  }
  localStorage.setItem(TOKEN_KEY, token)
}

export function getAgentToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

api.interceptors.request.use((config) => {
  const token = getAgentToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

export async function get(url, params = {}) {
  const { data } = await api.get(url, { params })
  return data
}

export async function post(url, body = {}) {
  const { data } = await api.post(url, body)
  return data
}

export async function patch(url, body = {}) {
  const { data } = await api.patch(url, body)
  return data
}

export async function del(url) {
  const { data } = await api.delete(url)
  return data
}
