import React, { useEffect, useRef, useState } from 'react';
import AuditMessage from './AuditMessage.jsx';

const BANK_SAMPLES = [
  { label: 'What is the total amount of all transactions?', tag: 'Numeric' },
  { label: 'Show the total amount spent grouped by category.', tag: 'Grouped' },
  { label: 'How many transactions are in this statement?', tag: 'Count' },
];

const CLAUSE_SAMPLES = [
  { label: 'How much notice must the tenant give to terminate the lease?', tag: 'Clause' },
  { label: 'How much is the security deposit and when is it returned?', tag: 'Deposit' },
  { label: 'What is the late payment penalty fee if rent is paid after the due date?', tag: 'Ungrounded' },
];

export default function ChatPane({ selectedDoc, messages, loading, onAsk, onCiteClick }) {
  const [question, setQuestion] = useState('');
  const endRef = useRef(null);

  useEffect(() => {
    if (endRef.current) {
      endRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages, loading]);

  async function handleSubmit(event) {
    event.preventDefault();
    const trimmed = question.trim();
    if (!trimmed || !selectedDoc || loading) return;
    setQuestion('');
    await onAsk(trimmed);
  }

  function handleKeyDown(event) {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      handleSubmit(event);
    }
  }

  const samples =
    selectedDoc?.type === 'bank_statement' ? BANK_SAMPLES : CLAUSE_SAMPLES;

  return (
    <main className="pane chat-pane" aria-label="Document interrogation">
      <div className="chat-scope-bar">
        <div>
          <h1 className="chat-scope-title">
            {selectedDoc ? `Audit: ${selectedDoc.filename}` : 'Select a Document'}
          </h1>
          <p className="chat-scope-sub">
            {selectedDoc
              ? selectedDoc.type === 'bank_statement'
                ? 'Scoped to this bank statement. Numeric questions execute validated read-only SQL.'
                : 'Scoped to this agreement. Clause questions require retrieved full-text citations.'
              : 'Pick or upload a document in the ledger on the left to ask grounded questions.'}
          </p>
        </div>
        {selectedDoc && (
          <span className={`type-badge ${selectedDoc.type}`}>
            {selectedDoc.type === 'bank_statement' ? 'SQL verification' : 'Clause search'}
          </span>
        )}
      </div>

      <div className="chat-transcript">
        {!selectedDoc ? (
          <div className="empty-state">
            <h3>Ready to Audit</h3>
            <p>
              Every response visibly displays whether it was routed to validated SQL or
              full-text clause retrieval, alongside the exact query or page citation.
            </p>
          </div>
        ) : messages.length === 0 && !loading ? (
          <div className="empty-state">
            <h3>Ask {selectedDoc.filename}</h3>
            <p>
              Answers are strictly grounded in this document. Try one of these prompts:
            </p>
            <div className="sample-prompts">
              {samples.map((s) => (
                <button
                  key={s.label}
                  type="button"
                  className="sample-btn"
                  onClick={() => onAsk(s.label)}
                >
                  <span>{s.label}</span>
                  <span className="sample-tag">{s.tag}</span>
                </button>
              ))}
            </div>
          </div>
        ) : (
          messages.map((entry) => (
            <AuditMessage key={entry.id} entry={entry} onCiteClick={onCiteClick} />
          ))
        )}

        {loading && (
          <div className="loading-card" role="status" aria-live="polite">
            <span className="spinner" aria-hidden="true" />
            <span>Routing query and verifying answer against the document…</span>
          </div>
        )}
        <div ref={endRef} />
      </div>

      <form className="composer" onSubmit={handleSubmit}>
        <div className="composer-box">
          <textarea
            className="composer-input"
            rows={1}
            placeholder={
              selectedDoc
                ? `Ask a question scoped to ${selectedDoc.filename}…`
                : 'Select a document first…'
            }
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            onKeyDown={handleKeyDown}
            disabled={!selectedDoc || loading}
          />
          <button
            type="submit"
            className="composer-send"
            disabled={!selectedDoc || loading || !question.trim()}
          >
            Ask
          </button>
        </div>
        <div className="composer-foot">
          <span>Enter to submit, Shift+Enter for new line</span>
          <span>Verification seal and citations appear on every answer</span>
        </div>
      </form>
    </main>
  );
}
