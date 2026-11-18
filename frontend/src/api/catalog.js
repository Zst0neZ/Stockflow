import { request } from '@/api/request'

function queryString(params = {}) {
  const query = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== '' && value !== null && value !== undefined) query.set(key, value)
  })
  const text = query.toString()
  return text ? `?${text}` : ''
}

export const productApi = {
  list: (filters) => request(`/products${queryString(filters)}`),
  create: (product) => request('/products', { method: 'POST', body: product }),
  update: (id, product) => request(`/products/${id}`, { method: 'PUT', body: product }),
  setEnabled: (id, enabled) =>
    request(`/products/${id}/status`, { method: 'PATCH', body: { enabled } }),
}

export const warehouseApi = {
  list: (filters) => request(`/warehouses${queryString(filters)}`),
  create: (warehouse) => request('/warehouses', { method: 'POST', body: warehouse }),
  update: (id, warehouse) => request(`/warehouses/${id}`, { method: 'PUT', body: warehouse }),
  setEnabled: (id, enabled) =>
    request(`/warehouses/${id}/status`, { method: 'PATCH', body: { enabled } }),
}

export const inventoryApi = {
  list: (filters) => request(`/inventory${queryString(filters)}`),
  transact: (payload) => request('/inventory/transactions', { method: 'POST', body: payload }),
  transactions: (filters) => request(`/inventory/transactions${queryString(filters)}`),
  previewBatch: (operations) =>
    request('/inventory/operations/preview', { method: 'POST', body: { operations } }),
  operateBatch: (operations) =>
    request('/inventory/operations/batch', { method: 'POST', body: { operations } }),
}
