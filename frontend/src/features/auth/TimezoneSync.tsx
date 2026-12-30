"use client";

import { useEffect, useRef } from "react";
import { useMeQuery, useUpdateTimezoneMutation } from "@/features/auth/authApi";
import { browserTimeZone } from "@/lib/dates";

/**
 * Accounts created before time zones existed have none saved. Report the
 * browser's zone once so the server's "today" is right (M9). A saved zone,
 * including UTC, is the user's choice and is never overwritten.
 */
export function TimezoneSync() {
  const { data: user } = useMeQuery();
  const [updateTimezone] = useUpdateTimezoneMutation();
  const sent = useRef(false);

  useEffect(() => {
    if (!user || user.timezone || sent.current) return;
    sent.current = true;
    // Best effort: a failure is retried on the next visit.
    void updateTimezone({ timezone: browserTimeZone() });
  }, [user, updateTimezone]);

  return null;
}
