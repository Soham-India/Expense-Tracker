"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { AuthShell } from "@/components/auth/AuthShell";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Field";
import { toast } from "@/components/ui/toast";
import { useForgotPasswordMutation } from "@/features/auth/authApi";
import { getApiError } from "@/lib/apiError";

/** The server silently ignores repeats for the same account inside this window. */
const RESEND_COOLDOWN_MS = 60_000;

const forgotSchema = z.object({
  email: z.email("Enter a valid email"),
});

type ForgotValues = z.infer<typeof forgotSchema>;

export default function ForgotPasswordPage() {
  const [forgotPassword, { isLoading }] = useForgotPasswordMutation();
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [changingEmail, setChangingEmail] = useState(false);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<ForgotValues>({
    resolver: zodResolver(forgotSchema),
    defaultValues: { email: "" },
  });

  async function onSubmit(values: ForgotValues) {
    try {
      await forgotPassword(values).unwrap();
      setSentTo(values.email);
    } catch (err) {
      const info = getApiError(err);
      if (info.fieldErrors?.email) {
        setError("email", { message: info.fieldErrors.email });
      }
      toast.error(info.message);
    }
  }

  return (
    <AuthShell
      title={sentTo ? "Check your inbox" : "Forgot password?"}
      subtitle={
        sentTo
          ? "The link in the email lets you choose a new password."
          : "Enter your email and we'll send you a reset link."
      }
      footer={
        <>
          Remembered it?{" "}
          <Link
            href="/login"
            className="font-medium text-brand hover:underline"
          >
            Back to log in
          </Link>
        </>
      }
    >
      {sentTo ? (
        <SentPanel
          email={sentTo}
          onChangeEmail={() => {
            setChangingEmail(true);
            setSentTo(null);
          }}
        />
      ) : (
        <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
          <Input
            label="Email"
            type="email"
            autoComplete="email"
            placeholder="you@example.com"
            required
            autoFocus={changingEmail}
            error={errors.email?.message}
            {...register("email")}
          />
          <Button type="submit" size="lg" loading={isLoading} className="w-full">
            Send reset link
          </Button>
        </form>
      )}
    </AuthShell>
  );
}

function SentPanel({
  email,
  onChangeEmail,
}: {
  email: string;
  onChangeEmail: () => void;
}) {
  const [forgotPassword, { isLoading }] = useForgotPasswordMutation();
  const messageRef = useRef<HTMLDivElement>(null);
  // Compared against the clock, so a throttled background tab cannot drift.
  const [now, setNow] = useState(() => Date.now());
  const [resendAt, setResendAt] = useState(() => Date.now() + RESEND_COOLDOWN_MS);
  const secondsLeft = Math.max(0, Math.ceil((resendAt - now) / 1000));
  const coolingDown = secondsLeft > 0;

  useEffect(() => {
    messageRef.current?.focus();
  }, []);

  useEffect(() => {
    if (!coolingDown) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [coolingDown]);

  async function resend() {
    try {
      await forgotPassword({ email }).unwrap();
      const sentAt = Date.now();
      setNow(sentAt);
      setResendAt(sentAt + RESEND_COOLDOWN_MS);
      toast.success("Request sent again. Check your inbox.");
      // The button is about to be disabled, which would drop keyboard focus.
      messageRef.current?.focus();
    } catch (err) {
      toast.error(getApiError(err).message);
    }
  }

  return (
    <div className="space-y-5">
      <div
        ref={messageRef}
        tabIndex={-1}
        role="status"
        className="space-y-2 text-sm text-slate-600 focus:outline-none dark:text-slate-400"
      >
        <p>
          If an account exists for{" "}
          <strong className="font-medium text-slate-900 [overflow-wrap:anywhere] dark:text-slate-100">
            {email}
          </strong>
          , a reset link is on its way.
        </p>
        <p>Can&apos;t find it? Check your spam folder.</p>
      </div>
      <div className="space-y-2">
        <Button
          type="button"
          variant="secondary"
          size="lg"
          loading={isLoading}
          disabled={isLoading || coolingDown}
          onClick={resend}
          className="w-full tabular-nums"
        >
          {coolingDown ? `Send again in ${secondsLeft}s` : "Send again"}
        </Button>
        <Button
          type="button"
          variant="ghost"
          disabled={isLoading}
          onClick={onChangeEmail}
          className="w-full"
        >
          Use a different email
        </Button>
      </div>
    </div>
  );
}
