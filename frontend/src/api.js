const BASE = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '');
const STORAGE_KEY = 'clauseguard_access_key';

export function getAccessKey() {
  try {
    return sessionStorage.getItem(STORAGE_KEY) || import.meta.env.VITE_ACCESS_KEY || '';
  } catch {
    return import.meta.env.VITE_ACCESS_KEY || '';
  }
}

export function setAccessKey(value) {
  try {
    if (value && value.trim()) {
      sessionStorage.setItem(STORAGE_KEY, value.trim());
    } else {
      sessionStorage.removeItem(STORAGE_KEY);
    }
  } catch {
    // ignore storage errors
  }
}

function authHeaders(extra = {}) {
  const key = getAccessKey();
  return key ? { ...extra, 'X-Access-Key': key } : extra;
}

async function parseError(response) {
  let message = `Request failed (HTTP ${response.status})`;
  try {
    const body = await response.json();
    if (body && typeof body.error === 'string' && body.error.trim()) {
      message = body.error;
    }
  } catch {
    // keep default HTTP status message
  }
  const error = new Error(message);
  error.status = response.status;
  return error;
}

export async function listDocuments() {
  const response = await fetch(`${BASE}/documents`, { headers: authHeaders() });
  if (!response.ok) throw await parseError(response);
  return response.json();
}

export async function getDocument(documentId) {
  const response = await fetch(`${BASE}/documents/${documentId}`, { headers: authHeaders() });
  if (!response.ok) throw await parseError(response);
  return response.json();
}

export async function uploadDocument(type, file) {
  const endpoint =
    type === 'bank_statement'
      ? `${BASE}/documents/bank-statement`
      : `${BASE}/documents/rental-agreement`;
  const formData = new FormData();
  formData.append('file', file);
  const response = await fetch(endpoint, {
    method: 'POST',
    headers: authHeaders(),
    body: formData,
  });
  if (!response.ok) throw await parseError(response);
  return response.json();
}

export async function askQuestion(documentId, question) {
  const response = await fetch(`${BASE}/documents/${documentId}/ask`, {
    method: 'POST',
    headers: authHeaders({ 'Content-Type': 'application/json' }),
    body: JSON.stringify({ question }),
  });
  if (!response.ok) throw await parseError(response);
  return response.json();
}
