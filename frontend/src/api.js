const BASE = '';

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
  const response = await fetch(`${BASE}/documents`);
  if (!response.ok) throw await parseError(response);
  return response.json();
}

export async function getDocument(documentId) {
  const response = await fetch(`${BASE}/documents/${documentId}`);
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
  const response = await fetch(endpoint, { method: 'POST', body: formData });
  if (!response.ok) throw await parseError(response);
  return response.json();
}

export async function askQuestion(documentId, question) {
  const response = await fetch(`${BASE}/documents/${documentId}/ask`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ question }),
  });
  if (!response.ok) throw await parseError(response);
  return response.json();
}
