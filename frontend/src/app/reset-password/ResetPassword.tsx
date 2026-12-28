"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { AuthShell } from "@/components/auth/AuthShell";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Field";
import { toast } from "@/components/ui/toast";
import { useResetPasswordMutation } from "@/features/auth/authApi";
import { getApiError } from "@/lib/apiError";
import { useAppDispatch } from "@/store/hooks";
import { logout } from "@/store/slices/authSlice";

const resetSchema = z
  .object({
    newPassword: z
      .string()
      .min(8, "At least 8 characters")
      .max(72, "At most 72 characters")
      // BCrypt's limit is in bytes; accents and emoji take more than one.
      .refine(
        (v) => new TextEncoder().encode(v).length <= 72,
        "Too long: accented letters and emoji count as more than one character",
      ),
    confirmPassword: z.string().min(1, "Repeat the new password"),
  })
  .refine((v) => v.newPassword === v.confirmPassword, {
    path: ["confirmPassword"],
    message: "Passwords do not match",
  });

type ResetValues = z.infer<typeof resetSchema>;

/**
 * Moves the token from the URL fragment into memory.
 * null = not read yet, "" = the link carries no token.
 */
function useFragmentToken(): string | null {
  const [token, setToken] = useState<string | null>(null);

  useEffect(() => {
    function capture() {
      const params = new URLSearchParams(window.location.hash.slice(1));
      const found = params.get("token");
      setToken((current) => found ?? current ?? "");
      if (found !== null) {
        window.history.replaceState(
          null,
          "",
          window.location.pathname + window.location.search,
        );
      }
    }
    // Deferred because Next patches replaceState in a parent effect, which runs
    // after this one. Unpatched, the router would keep the token in its own URL
    // and could write it back. Strict mode cancels the first timer unread.
    const timer = setTimeout(capture, 0);
    // A second email link opened in this tab only changes the fragment.
    window.addEventListener("hashchange", capture);
    return () => {
      clearTimeout(timer);
      window.removeEventListener("hashchange", capture);
    };
  }, []);

  return token;
}

export function ResetPassword() {
  const token = useFragmentToken();

  return (
    <AuthShell
      title="Choose a new password"
      subtitle="You'll be logged out everywhere and can log in with the new one."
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
      {token === null ? (
        <p role="status" className="text-sm text-slate-500 dark:text-slate-400">
          Checking your link…
        </p>
      ) : token === "" ? (
        <LinkProblem message="This reset link is incomplete. Open the full link from your email, or request a new one." />
      ) : (
        // Keyed so a second link starts with a clean form.
        <ResetForm key={token} token={token} />
      )}
    </AuthShell>
  );
}

function ResetForm({ token }: { token: string }) {
  const router = useRouter();
  const dispatch = useAppDispatch();
  const [resetPassword, { isLoading, isSuccess }] = useResetPasswordMutation();
  const [linkError, setLinkError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<ResetValues>({
    resolver: zodResolver(resetSchema),
    defaultValues: { newPassword: "", confirmPassword: "" },
  });

  async function onSubmit({ newPassword }: ResetValues) {
    try {
      await resetPassword({ token, newPassword }).unwrap();
      // The server revoked every existing session, including this browser's.
      dispatch(logout());
      toast.success("Password updated. Log in with your new password.");
      router.replace("/login");
    } catch (err) {
      const info = getApiError(err);
      if (info.fieldErrors?.newPassword) {
        setError(
          "newPassword",
          { message: info.fieldErrors.newPassword },
          { shouldFocus: true },
        );
      } else if (info.fieldErrors?.token) {
        setLinkError("This reset link is invalid or has expired.");
      } else if (info.status === 400 && !info.fieldErrors) {
        setLinkError(info.message);
      } else {
        toast.error(info.message);
      }
    }
  }

  if (linkError) return <LinkProblem message={linkError} />;

  return (
    <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
      <Input
        label="New password"
        type="password"
        autoComplete="new-password"
        placeholder="8-72 characters"
        hint="Between 8 and 72 characters."
        required
        error={errors.newPassword?.message}
        {...register("newPassword", { deps: ["confirmPassword"] })}
      />
      <Input
        label="Confirm new password"
        type="password"
        autoComplete="new-password"
        placeholder="Repeat the password"
        required
        error={errors.confirmPassword?.message}
        {...register("confirmPassword")}
      />
      <Button
        type="submit"
        size="lg"
        loading={isLoading || isSuccess}
        className="w-full"
      >
        Update password
      </Button>
    </form>
  );
}

function LinkProblem({ message }: { message: string }) {
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    ref.current?.focus();
  }, []);

  return (
    <div className="space-y-5">
      <div
        ref={ref}
        tabIndex={-1}
        role="alert"
        className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700 focus:outline-none dark:border-red-500/30 dark:bg-red-500/10 dark:text-red-300"
      >
        {message}
      </div>
      <Link
        href="/forgot-password"
        className="flex w-full items-center justify-center rounded-xl bg-brand px-5 py-3 text-base font-medium text-brand-ink transition-colors hover:bg-brand-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand"
      >
        Request a new link
      </Link>
    </div>
  );
}
