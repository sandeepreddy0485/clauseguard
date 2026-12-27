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
  const [uploading, setUploading] = useState(false);
  const [uploadMessage, setUploadMessage] = useState(null);
  const fileInputRef = useRef(null);
  const pageRefs = useRef({});
  const clauseRefs = useRef({});

  const groupedClauses = useMemo(() => {
    if (!selectedDoc || !selectedDoc.clauses) return [];
    const map = new Map();
    for (const c of selectedDoc.clauses) {
      if (!map.has(c.pageNumber)) map.set(c.pageNumber, []);
      map.get(c.pageNumber).push(c);
    }
    return Array.from(map.entries()).sort((a, b) => a[0] - b[0]);
  }, [selectedDoc]);

  const txTotal = useMemo(() => {
    if (!selectedDoc || !selectedDoc.transactions) return 0;
    return selectedDoc.transactions.reduce((acc, tx) => acc + Number(tx.amount || 0), 0);
  }, [selectedDoc]);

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

  return (
    <aside className="pane document-pane" aria-label="Document desk">
      <div className="pane-section-header">
        <span className="section-label">Document Ledger ({documents.length})</span>
        <button
          type="button"
          className="upload-toggle-btn"
          onClick={() => setUploadOpen((prev) => !prev)}
        >
          {uploadOpen ? 'Close Upload' : '+ Upload Document'}
        </button>
      </div>

      {uploadOpen && (
        <form className="upload-panel" onSubmit={handleUploadSubmit}>
          <div className="upload-row">
            <div className="upload-type-group" role="tablist" aria-label="Document type">
              <button
                type="button"
                className={`upload-type-btn ${uploadType === 'bank_statement' ? 'active' : ''}`}
                onClick={() => setUploadType('bank_statement')}
              >
                Bank CSV
              </button>
              <button
                type="button"
                className={`upload-type-btn ${uploadType === 'rental_agreement' ? 'active' : ''}`}
                onClick={() => setUploadType('rental_agreement')}
              >
                Agreement TXT/PDF
              </button>
            </div>
            <input
              ref={fileInputRef}
              type="file"
              className="file-input"
              accept={uploadType === 'bank_statement' ? '.csv,text/csv' : '.txt,.pdf,text/plain,application/pdf'}
              onChange={(e) => setFile(e.target.files?.[0] || null)}
            />
            <button type="submit" className="upload-submit-btn" disabled={!file || uploading}>
              {uploading ? 'Ingesting…' : 'Ingest'}
            </button>
          </div>
          <p className="upload-hint">
            Free-text fields are scrubbed by <code>PiiRedactor</code> before persistence.
          </p>
          {uploadMessage && (
            <div className={`upload-feedback ${uploadMessage.kind}`}>{uploadMessage.text}</div>
          )}
        </form>
      )}

      <div className="doc-list">
        {loadingDocs ? (
          <div className="pane-empty">Loading document ledger…</div>
        ) : documents.length === 0 ? (
          <div className="pane-empty">No documents uploaded yet. Click &ldquo;+ Upload Document&rdquo; to begin.</div>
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
          <section className="paper-sheet">
            <div className="paper-sheet-header">
              <h2 className="paper-title">{selectedDoc.filename}</h2>
              <span className="paper-count">{selectedDoc.transactions.length} transactions</span>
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
                  {selectedDoc.transactions.map((tx) => (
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
          <section className="paper-sheet">
            <div className="paper-sheet-header">
              <h2 className="paper-title">{selectedDoc.filename}</h2>
              <span className="paper-count">
                {selectedDoc.clauses.length} clauses · {groupedClauses.length} page
                {groupedClauses.length === 1 ? '' : 's'}
              </span>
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
