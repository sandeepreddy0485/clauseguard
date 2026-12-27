import React, { useCallback, useEffect, useState } from 'react';
import {
  askQuestion,
  getDocument,
  listDocuments,
  setAccessKey,
  uploadDocument,
} from './api.js';
import DocumentPane from './components/DocumentPane.jsx';
import ChatPane from './components/ChatPane.jsx';

export default function App() {
  const [documents, setDocuments] = useState([]);
  const [loadingDocs, setLoadingDocs] = useState(true);
  const [selectedId, setSelectedId] = useState(null);
  const [selectedDoc, setSelectedDoc] = useState(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [chatsByDoc, setChatsByDoc] = useState({});
  const [asking, setAsking] = useState(false);
  const [highlightedPage, setHighlightedPage] = useState(null);
  const [highlightedClauseIds, setHighlightedClauseIds] = useState([]);
  const [accessRequired, setAccessRequired] = useState(false);
  const [passcodeInput, setPasscodeInput] = useState('');
  const [accessError, setAccessError] = useState('');

  const loadList = useCallback(async (preferredId = null) => {
    setLoadingDocs(true);
    try {
      const list = await listDocuments();
      setAccessRequired(false);
      setAccessError('');
      setDocuments(list);
      setSelectedId((prev) => {
        if (preferredId && list.some((d) => d.id === preferredId)) return preferredId;
        if (prev && list.some((d) => d.id === prev)) return prev;
        return list.length > 0 ? list[0].id : null;
      });
    } catch (error) {
      if (error.status === 401) {
        setAccessRequired(true);
        setAccessError(error.message || 'Access key required.');
      }
      setDocuments([]);
    } finally {
      setLoadingDocs(false);
    }
  }, []);

  useEffect(() => {
    loadList();
  }, [loadList]);

  useEffect(() => {
    if (!selectedId) {
      setSelectedDoc(null);
      return;
    }
    let cancelled = false;
    setLoadingDetail(true);
    setHighlightedPage(null);
    setHighlightedClauseIds([]);
    getDocument(selectedId)
      .then((detail) => {
        if (!cancelled) setSelectedDoc(detail);
      })
      .catch(() => {
        if (!cancelled) setSelectedDoc(null);
      })
      .finally(() => {
        if (!cancelled) setLoadingDetail(false);
      });
    return () => {
      cancelled = true;
    };
  }, [selectedId]);

  async function handleUpload(type, file) {
    const result = await uploadDocument(type, file);
    await loadList(result.documentId);
    return result;
  }

  async function handleAsk(question) {
    if (!selectedId || asking) return;
    const docId = selectedId;
    const userEntry = { id: `u-${Date.now()}`, role: 'user', text: question };
    setChatsByDoc((prev) => ({
      ...prev,
      [docId]: [...(prev[docId] || []), userEntry],
    }));
    setAsking(true);
    const start = performance.now();
    try {
      const response = await askQuestion(docId, question);
      const elapsedMs = Math.round(performance.now() - start);
      const assistantEntry = {
        id: `a-${Date.now()}`,
        role: 'assistant',
        response,
        elapsedMs,
      };
      setChatsByDoc((prev) => ({
        ...prev,
        [docId]: [...(prev[docId] || []), assistantEntry],
      }));
    } catch (error) {
      if (error.status === 401) {
        setAccessRequired(true);
        setAccessError(error.message || 'Access key required.');
      }
      const elapsedMs = Math.round(performance.now() - start);
      const errorEntry = {
        id: `e-${Date.now()}`,
        role: 'error',
        status: error.status || null,
        error: error.message || 'An unexpected error occurred.',
        elapsedMs,
      };
      setChatsByDoc((prev) => ({
        ...prev,
        [docId]: [...(prev[docId] || []), errorEntry],
      }));
    } finally {
      setAsking(false);
    }
  }

  function handleCiteClick(pageNumber, clauseIds) {
    setHighlightedPage(pageNumber);
    setHighlightedClauseIds(Array.isArray(clauseIds) ? clauseIds : clauseIds ? [clauseIds] : []);
  }

  function handleAccessSubmit(event) {
    event.preventDefault();
    setAccessKey(passcodeInput);
    loadList();
  }

  const messages = selectedId ? chatsByDoc[selectedId] || [] : [];

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <span className="brand-mark">ClauseGuard</span>
          <span className="brand-sub">Verified Statement Review</span>
        </div>
        <div className="topbar-meta">
          <span className="scope-pill">
            {selectedDoc ? `Active document: ${selectedDoc.filename}` : 'No document selected'}
          </span>
        </div>
      </header>

      {accessRequired && (
        <form className="access-bar" onSubmit={handleAccessSubmit}>
          <span className="access-label">Passcode required:</span>
          <input
            type="password"
            className="access-input"
            placeholder="Enter X-Access-Key..."
            value={passcodeInput}
            onChange={(e) => setPasscodeInput(e.target.value)}
            autoFocus
          />
          <button type="submit" className="access-submit">
            Unlock
          </button>
          {accessError && <span className="access-error">{accessError}</span>}
        </form>
      )}

      <div className="workspace">
        <DocumentPane
          documents={documents}
          selectedId={selectedId}
          selectedDoc={selectedDoc}
          loadingDocs={loadingDocs}
          loadingDetail={loadingDetail}
          onSelect={setSelectedId}
          onUpload={handleUpload}
          highlightedPage={highlightedPage}
          highlightedClauseIds={highlightedClauseIds}
        />
        <ChatPane
          selectedDoc={selectedDoc}
          messages={messages}
          loading={asking}
          onAsk={handleAsk}
          onCiteClick={handleCiteClick}
        />
      </div>
    </div>
  );
}
