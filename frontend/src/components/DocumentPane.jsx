import React, { useEffect, useMemo, useRef, useState } from 'react';
import RedactedText from './RedactedText.jsx';

function formatMoney(value) {
  const num = Number(value);
  if (Number.isNaN(num)) return String(value ?? '');
  return num.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function formatDate(iso) {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
}

export default function DocumentPane({
  documents,
  selectedId,
  selectedDoc,
  loadingDocs,
  loadingDetail,
  onSelect,
  onUpload,
  highlightedPage,
  highlightedClauseIds = [],
}) {
  const [uploadOpen, setUploadOpen] = useState(false);
  const [uploadType, setUploadType] = useState('bank_statement');
  const [file, setFile] = useState(null);
  const [dragActive, setDragActive] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadMessage, setUploadMessage] = useState(null);
  const [filterText, setFilterText] = useState('');
  const fileInputRef = useRef(null);
  const pageRefs = useRef({});
  const clauseRefs = useRef({});

  useEffect(() => {
    setFilterText('');
  }, [selectedId]);

  const filteredTransactions = useMemo(() => {
    if (!selectedDoc || !selectedDoc.transactions) return [];
    const q = filterText.trim().toLowerCase();
    if (!q) return selectedDoc.transactions;
    return selectedDoc.transactions.filter(
      (tx) =>
        (tx.merchant || '').toLowerCase().includes(q) ||
        (tx.category || '').toLowerCase().includes(q) ||
        (tx.date || '').toLowerCase().includes(q) ||
        String(tx.amount ?? '').includes(q)
    );
  }, [selectedDoc, filterText]);

  const groupedClauses = useMemo(() => {
    if (!selectedDoc || !selectedDoc.clauses) return [];
    const q = filterText.trim().toLowerCase();
    const map = new Map();
    for (const c of selectedDoc.clauses) {
      if (q && !(c.text || '').toLowerCase().includes(q)) continue;
      if (!map.has(c.pageNumber)) map.set(c.pageNumber, []);
      map.get(c.pageNumber).push(c);
    }
    return Array.from(map.entries()).sort((a, b) => a[0] - b[0]);
  }, [selectedDoc, filterText]);

  const txTotal = useMemo(() => {
    return filteredTransactions.reduce((acc, tx) => acc + Number(tx.amount || 0), 0);
  }, [filteredTransactions]);

  useEffect(() => {
    const firstId = highlightedClauseIds[0];
    if (firstId && clauseRefs.current[firstId]) {
      clauseRefs.current[firstId].scrollIntoView({ behavior: 'smooth', block: 'center' });
    } else if (highlightedPage && pageRefs.current[highlightedPage]) {
      pageRefs.current[highlightedPage].scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }, [highlightedPage, highlightedClauseIds]);

  async function handleUploadSubmit(event) {
    event.preventDefault();
    if (!file) return;
    setUploading(true);
    setUploadMessage(null);
    try {
      const result = await onUpload(uploadType, file);
      setUploadMessage({
        kind: 'success',
        text: `Ingested ${result.filename} (${result.rowsStored} ${
          result.type === 'bank_statement' ? 'transactions' : 'clauses'
        }).`,
      });
      setFile(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
    } catch (error) {
      setUploadMessage({ kind: 'error', text: error.message });
    } finally {
      setUploading(false);
    }
  }

  function handleDrop(event) {
    event.preventDefault();
    event.stopPropagation();
    setDragActive(false);
    const dropped = event.dataTransfer?.files?.[0];
    if (dropped) {
      setFile(dropped);
      setUploadMessage(null);
    }
  }

  const acceptFormats =
    uploadType === 'bank_statement'
      ? '.csv,.pdf,.docx,text/csv,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document'
      : '.txt,.pdf,.docx,text/plain,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document';

  const formatBadges =
    uploadType === 'bank_statement' ? ['CSV', 'PDF', 'DOCX'] : ['TXT', 'PDF', 'DOCX'];

  return (
    <aside className="pane document-pane" aria-label="Document desk">
      <div className="pane-section-header">
        <span className="section-label">Document Ledger ({documents.length})</span>
        <button
          type="button"
          className={`upload-toggle-btn ${uploadOpen ? 'is-open' : ''}`}
          onClick={() => setUploadOpen((prev) => !prev)}
        >
          {uploadOpen ? 'Close Upload' : '+ Upload Document'}
        </button>
      </div>

      {uploadOpen && (
        <form className="upload-panel animate-pop" onSubmit={handleUploadSubmit}>
          <div className="upload-type-row">
            <div className="upload-type-group" role="tablist" aria-label="Document type">
              <button
                type="button"
                className={`upload-type-btn ${uploadType === 'bank_statement' ? 'active' : ''}`}
                onClick={() => {
                  setUploadType('bank_statement');
                  setUploadMessage(null);
                }}
              >
                Bank Statement
              </button>
              <button
                type="button"
                className={`upload-type-btn ${uploadType === 'rental_agreement' ? 'active' : ''}`}
                onClick={() => {
                  setUploadType('rental_agreement');
                  setUploadMessage(null);
                }}
              >
                Rental Agreement
              </button>
            </div>
            <div className="format-pills" aria-label="Accepted formats">
              {formatBadges.map((fmt) => (
                <span key={fmt} className="format-pill">
                  {fmt}
                </span>
              ))}
            </div>
          </div>

          <div
            className={`dropzone ${dragActive ? 'drag-active' : ''} ${file ? 'has-file' : ''}`}
            onDragOver={(e) => {
              e.preventDefault();
              setDragActive(true);
            }}
            onDragLeave={() => setDragActive(false)}
            onDrop={handleDrop}
            onClick={() => fileInputRef.current?.click()}
            role="button"
            tabIndex={0}
            onKeyDown={(e) => {
              if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                fileInputRef.current?.click();
              }
            }}
          >
            <input
              ref={fileInputRef}
              type="file"
              className="file-input-hidden"
              accept={acceptFormats}
              onChange={(e) => {
                setFile(e.target.files?.[0] || null);
                setUploadMessage(null);
              }}
            />
            {file ? (
              <div className="dropzone-selected">
                <span className="dropzone-filename">{file.name}</span>
                <span className="dropzone-size">
                  {(file.size / 1024).toFixed(1)} KB · Click to change
                </span>
              </div>
            ) : (
              <div className="dropzone-prompt">
                <strong>Drop file here</strong> or <span>browse</span>
                <small>
                  Supports {formatBadges.join(', ')} · Scrubbed by PiiRedactor before storage
                </small>
              </div>
            )}
          </div>

          <div className="upload-actions">
            <button type="submit" className="upload-submit-btn" disabled={!file || uploading}>
              {uploading ? 'Extracting & Redacting…' : 'Ingest Document'}
            </button>
          </div>

          {uploadMessage && (
            <div className={`upload-feedback ${uploadMessage.kind}`}>{uploadMessage.text}</div>
          )}
        </form>
      )}

      <div className="doc-list">
        {loadingDocs ? (
          <div className="pane-empty">Loading document ledger…</div>
        ) : documents.length === 0 ? (
          <div className="pane-empty">
            No documents uploaded yet. Click &ldquo;+ Upload Document&rdquo; to begin.
          </div>
        ) : (
          documents.map((doc) => {
            const active = doc.id === selectedId;
            return (
              <button
                key={doc.id}
                type="button"
                className={`doc-card type-${doc.type} ${active ? 'active' : ''}`}
                onClick={() => onSelect(doc.id)}
              >
                <div className="doc-card-main">
                  <div className="doc-card-name">{doc.filename}</div>
                  <div className="doc-card-meta">
                    {doc.itemCount} {doc.type === 'bank_statement' ? 'tx rows' : 'clauses'} ·{' '}
                    {formatDate(doc.uploadedAt)}
                  </div>
                </div>
                <span className={`type-badge ${doc.type}`}>
                  {doc.type === 'bank_statement' ? 'Statement' : 'Agreement'}
                </span>
              </button>
            );
          })
        )}
      </div>

      <div className="doc-viewer">
        {!selectedId ? (
          <div className="pane-empty">Select a document above to inspect its stored contents.</div>
        ) : loadingDetail ? (
          <div className="pane-empty">Loading document contents…</div>
        ) : !selectedDoc ? (
          <div className="pane-empty">Document details unavailable.</div>
        ) : selectedDoc.type === 'bank_statement' ? (
          <section className="paper-sheet animate-fade-in">
            <div className="paper-sheet-header">
              <div>
                <h2 className="paper-title">{selectedDoc.filename}</h2>
                <span className="paper-count">
                  {filteredTransactions.length} of {selectedDoc.transactions.length} transactions
                </span>
              </div>
              <input
                type="search"
                className="viewer-filter"
                placeholder="Filter merchant, category, date…"
                value={filterText}
                onChange={(e) => setFilterText(e.target.value)}
              />
            </div>
            <div className="ledger-table-wrap">
              <table className="ledger-table">
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Merchant</th>
                    <th>Category</th>
                    <th className="num">Amount</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredTransactions.map((tx) => (
                    <tr key={tx.id}>
                      <td className="date-cell">{tx.date}</td>
                      <td>
                        <RedactedText text={tx.merchant} />
                      </td>
                      <td>
                        <span className="category-chip">
                          <RedactedText text={tx.category || 'Uncategorized'} />
                        </span>
                      </td>
                      <td className="num">{formatMoney(tx.amount)}</td>
                    </tr>
                  ))}
                </tbody>
                <tfoot>
                  <tr>
                    <td colSpan={3}>Ledger Sum</td>
                    <td className="num">{formatMoney(txTotal)}</td>
                  </tr>
                </tfoot>
              </table>
            </div>
          </section>
        ) : (
          <section className="paper-sheet animate-fade-in">
            <div className="paper-sheet-header">
              <div>
                <h2 className="paper-title">{selectedDoc.filename}</h2>
                <span className="paper-count">
                  {selectedDoc.clauses.length} clauses · {groupedClauses.length} page
                  {groupedClauses.length === 1 ? '' : 's'}
                </span>
              </div>
              <input
                type="search"
                className="viewer-filter"
                placeholder="Search clauses…"
                value={filterText}
                onChange={(e) => setFilterText(e.target.value)}
              />
            </div>
            {groupedClauses.map(([pageNumber, clauses]) => (
              <div
                key={pageNumber}
                className="clause-page-group"
                ref={(el) => {
                  pageRefs.current[pageNumber] = el;
                }}
              >
                <div className="page-stamp">Page {pageNumber}</div>
                {clauses.map((clause) => {
                  const isHighlighted =
                    highlightedClauseIds.length > 0
                      ? highlightedClauseIds.includes(clause.id)
                      : highlightedPage === pageNumber;
                  return (
                    <div
                      key={clause.id}
                      ref={(el) => {
                        clauseRefs.current[clause.id] = el;
                      }}
                      className={`clause-block ${isHighlighted ? 'highlighted' : ''}`}
                    >
                      <RedactedText text={clause.text} />
                    </div>
                  );
                })}
              </div>
            ))}
          </section>
        )}
      </div>
    </aside>
  );
}
