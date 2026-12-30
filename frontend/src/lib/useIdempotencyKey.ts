"use client";

import { useCallback, useRef } from "react";

function generateKey(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

/**
 * Generates a stable Idempotency-Key for a logical POST submission payload so
 * retries after network timeouts replay cleanly without creating duplicates,
 * while changing inputs or resetting after success issues a fresh key (E5).
 */
export function useIdempotencyKey() {
  const ref = useRef<{ signature: string; key: string } | null>(null);

  const keyFor = useCallback((payload: unknown): string => {
    const signature = JSON.stringify(payload);
    if (!ref.current || ref.current.signature !== signature) {
      ref.current = { signature, key: generateKey() };
    }
    return ref.current.key;
  }, []);

  const resetKey = useCallback(() => {
    ref.current = null;
  }, []);

  return { keyFor, resetKey };
}
