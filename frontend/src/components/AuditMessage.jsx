import React, { useState } from 'react';
import RedactedText from './RedactedText.jsx';

function isUnknownAnswer(response) {
  if (!response || response.type !== 'CLAUSE') return false;
  const text = (response.answer || '').trim();
  return /^i\s+don['’]t\s+know[.!]?$/i.test(text);
}

function renderAnswerWithCitations(text, onPageClick) {
  const parts = String(text || '').split(/(\[Page\s+\d+\])/gi);
  return parts.map((part, idx) => {
    const match = /^\[Page\s+(\d+)\]$/i.exec(part);
    if (match) {
      const page = Number(match[1]);
      return (
        <button
          key={idx}
          type="button"
          className="inline-cite-btn"
          onClick={() => onPageClick(page)}
          title={`Jump to cited clause on Page ${page}`}
        >
          Page {page}
        </button>
      );
    }
    return <React.Fragment key={idx}>{part}</React.Fragment>;
  });
}

function errorLabel(status, message) {
  if (status === 400) {
    if (/sql|select|keyword|semicolon|function|transactions|document_id/i.test(message)) {
      return 'SQL Validator Rejection';
    }
    return 'Request Rejected';
  }
  if (status === 422) return 'Route / Document Mismatch';
  if (status === 502 || status === 503) return 'LLM Provider Unavailable';
  return 'Request Failed';
}

export default function AuditMessage({ entry, onCiteClick }) {
  const [copied, setCopied] = useState(false);

  if (entry.role === 'user') {
    return (
      <div className="msg-row user">
        <div className="msg-bubble-user">{entry.text}</div>
      </div>
    );
  }

  if (entry.role === 'error') {
    const label = errorLabel(entry.status, entry.error);
    return (
      <div className="msg-row">
        <article className="audit-card state-error">
          <div className="audit-card-header">
            <div className="stamp-group">
              <span className="route-stamp error">{label}</span>
              {entry.status ? (
                <span className="latency-label">HTTP {entry.status}</span>
              ) : null}
            </div>
            {entry.elapsedMs != null && (
              <span className="latency-label">{entry.elapsedMs} ms</span>
            )}
          </div>
          <div className="audit-card-body">
            <p className="answer-text">{entry.error}</p>
            <p className="error-hint">
              {entry.status === 502 || entry.status === 503
                ? 'Verify GEMINI_API_KEY / LLM_PROVIDER and retry.'
                : entry.status === 422
                ? 'Select a matching document type for this question (bank statement for numeric queries, rental agreement for clause queries).'
                : 'ClauseGuard blocked the unsafe or invalid query before execution.'}
            </p>
          </div>
        </article>
      </div>
    );
  }

  const { response, elapsedMs } = entry;
  const unknown = isUnknownAnswer(response);
  const isNumeric = response.type === 'NUMERIC';
  const uniquePages = Array.from(
    new Set((response.sources || []).map((s) => s.pageNumber))
  ).sort((a, b) => a - b);

  function handlePageClick(page) {
    const citedIds = (response.sources || [])
      .filter((s) => s.pageNumber === page)
      .map((s) => s.clauseId);
    onCiteClick(page, citedIds);
  }

  const cardState = unknown ? 'unknown' : isNumeric ? 'numeric' : 'clause';

  async function handleCopySql() {
    if (!response.sql) return;
    try {
      await navigator.clipboard.writeText(response.sql);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      // ignore clipboard errors
    }
  }

  const columns =
    response.result && response.result.length > 0 ? Object.keys(response.result[0]) : [];
  const isSingleScalar =
    isNumeric && response.result && response.result.length === 1 && columns.length === 1;

  return (
    <div className="msg-row">
      <article className={`audit-card state-${cardState}`}>
        <div className="audit-card-header">
          <div className="stamp-group">
            {unknown ? (
              <span className="route-stamp unknown">CLAUSE · UNGROUNDED</span>
            ) : isNumeric ? (
              <span className="route-stamp numeric">NUMERIC → SQL</span>
            ) : (
              <span className="route-stamp clause">CLAUSE → FTS</span>
            )}
            {uniquePages.map((page) => (
              <button
                key={page}
                type="button"
                className="page-ref-pill"
                onClick={() => handlePageClick(page)}
              >
                Page {page}
              </button>
            ))}
          </div>
          {elapsedMs != null && <span className="latency-label">{elapsedMs} ms</span>}
        </div>

        <div className="audit-card-body">
          {unknown ? (
            <>
              <p className="answer-text">
                <strong>I don't know.</strong>
              </p>
              <p className="unknown-note">
                This document does not contain a clause that directly answers your question.
                ClauseGuard declines to guess when retrieved excerpts lack direct evidence.
              </p>
            </>
          ) : isNumeric ? (
            <>
              {isSingleScalar ? (
                <p className="answer-numeric-hero">{response.answer}</p>
              ) : (
                <p className="answer-text">{response.answer}</p>
              )}

              {response.sql && (
                <div className="evidence-block">
                  <div className="evidence-label-row">
                    <span className="evidence-label">Validated Read-Only SQL</span>
                    <button type="button" className="copy-btn" onClick={handleCopySql}>
                      {copied ? 'Copied' : 'Copy SQL'}
                    </button>
                  </div>
                  <pre className="sql-code">{response.sql}</pre>
                </div>
              )}

              {response.result && response.result.length > 0 && !isSingleScalar && (
                <div className="result-table-wrap">
                  <table className="ledger-table">
                    <thead>
                      <tr>
                        {columns.map((col) => (
                          <th key={col}>{col}</th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {response.result.map((row, idx) => (
                        <tr key={idx}>
                          {columns.map((col) => {
                            const val = row[col];
                            const isNum = typeof val === 'number';
                            return (
                              <td key={col} className={isNum ? 'num' : ''}>
                                <RedactedText text={val == null ? '—' : String(val)} />
                              </td>
                            );
                          })}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </>
          ) : (
            <>
              <p className="answer-text">
                {renderAnswerWithCitations(response.answer, handlePageClick)}
              </p>

              {response.sources && response.sources.length > 0 && (
                <div className="evidence-block">
                  <div className="evidence-label-row">
                    <span className="evidence-label">
                      Cited Source Excerpt{response.sources.length > 1 ? 's' : ''} (Click to
                      Highlight)
                    </span>
                  </div>
                  <div className="excerpt-list">
                    {response.sources.map((src) => (
                      <button
                        key={src.clauseId}
                        type="button"
                        className="excerpt-item"
                        onClick={() => onCiteClick(src.pageNumber, [src.clauseId])}
                      >
                        <div className="excerpt-head">Page {src.pageNumber}</div>
                        <div className="excerpt-text">
                          <RedactedText text={src.text} />
                        </div>
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </>
          )}
        </div>
      </article>
    </div>
  );
}
