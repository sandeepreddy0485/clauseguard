import React from 'react';

export default function RedactedText({ text }) {
  if (!text) return null;
  const parts = String(text).split(/(\[REDACTED\])/g);
  return (
    <>
      {parts.map((part, index) =>
        part === '[REDACTED]' ? (
          <span key={index} className="redacted-chip" title="PII redacted during ingestion">
            REDACTED
          </span>
        ) : (
          <React.Fragment key={index}>{part}</React.Fragment>
        )
      )}
    </>
  );
}
