"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Spinner } from "@/components/ui/Spinner";
import { toast } from "@/components/ui/toast";
import { useGoogleLoginMutation } from "@/features/auth/authApi";
import { getApiError } from "@/lib/apiError";
import { cn } from "@/lib/cn";
import { browserTimeZone } from "@/lib/dates";
import { useAppDispatch } from "@/store/hooks";
import { setCredentials } from "@/store/slices/authSlice";

// ---------------------------------------------------------------------------
// Google Identity Services (GIS): only the parts used here.
// ---------------------------------------------------------------------------

interface GoogleIdApi {
  initialize(config: {
    client_id: string;
    callback: (response: { credential: string }) => void;
  }): void;
  renderButton(
    parent: HTMLElement,
    options: {
      type: "standard";
      theme: "outline" | "filled_black";
      size: "large";
      text: "continue_with";
      shape: "rectangular";
      logo_alignment: "center";
      width: number;
    },
  ): void;
}

declare global {
  interface Window {
    google?: { accounts?: { id?: GoogleIdApi } };
  }
}

const CLIENT_ID = process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID;
const GIS_SRC = "https://accounts.google.com/gsi/client";
/** Pixel range GIS accepts for the button width. */
const MIN_WIDTH = 200;
const MAX_WIDTH = 400;

let gisPromise: Promise<GoogleIdApi> | null = null;
/** Handler of the mounted button; GIS itself is initialized only once. */
let onCredential: ((credential: string) => void) | null = null;

/**
 * Loads and initializes GIS once per page load. Not next/script: that one
 * never retries a failed load, and skips onReady for a component mounted
 * while the script is still loading (/login -> /register).
 */
function loadGis(clientId: string): Promise<GoogleIdApi> {
  gisPromise ??= new Promise<GoogleIdApi>((resolve, reject) => {
    const script = document.createElement("script");
    const fail = () => {
      script.remove();
      gisPromise = null; // the next mount tries again
      reject(new Error("Google Identity Services failed to load"));
    };
    script.src = GIS_SRC;
    script.async = true;
    script.onerror = fail;
    script.onload = () => {
      const api = window.google?.accounts?.id;
      if (!api) return fail();
      api.initialize({
        client_id: clientId,
        callback: ({ credential }) => onCredential?.(credential),
      });
      resolve(api);
    };
    document.head.appendChild(script);
  });
  return gisPromise;
}

// ---------------------------------------------------------------------------

function GoogleMark() {
  return (
    <svg
      viewBox="0 0 24 24"
      className="size-[18px] shrink-0"
      aria-hidden="true"
    >
      <path
        fill="#4285F4"
        d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"
      />
      <path
        fill="#34A853"
        d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"
      />
      <path
        fill="#FBBC05"
        d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"
      />
      <path
        fill="#EA4335"
        d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"
      />
    </svg>
  );
}

/** "or" divider + theme-matched Google button. Renders nothing without a client id. */
export function GoogleSignInButton() {
  return CLIENT_ID ? <GoogleSignIn clientId={CLIENT_ID} /> : null;
}

function GoogleSignIn({ clientId }: { clientId: string }) {
  const router = useRouter();
  const dispatch = useAppDispatch();
  const [googleLogin, { isLoading }] = useGoogleLoginMutation();
  const [gis, setGis] = useState<GoogleIdApi | null>(null);
  const [failed, setFailed] = useState(false);
  const [width, setWidth] = useState(0);
  const wrapperRef = useRef<HTMLDivElement>(null);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let active = true;
    loadGis(clientId).then(
      (api) => active && setGis(api),
      () => active && setFailed(true),
    );
    return () => {
      active = false;
    };
  }, [clientId]);

  useEffect(() => {
    async function handleCredential(credential: string) {
      if (isLoading) return;
      try {
        const res = await googleLogin({
          credential,
          timezone: browserTimeZone(),
        }).unwrap();
        dispatch(
          setCredentials({
            token: res.token,
            expiresInMs: res.expiresInMs,
            user: res.user,
          }),
        );
        if (res.passwordRemoved) {
          toast.info(
            "Google is now linked. Your old password was removed because this email had never been verified. Use “Forgot password” on the login page to set a new one.",
            15000,
          );
        } else {
          toast.success(`Welcome, ${res.user.displayName}`);
        }
        router.replace("/");
      } catch (err) {
        toast.error(getApiError(err).message);
      }
    }

    onCredential = handleCredential;
    return () => {
      if (onCredential === handleCredential) onCredential = null;
    };
  }, [dispatch, googleLogin, isLoading, router]);

  // GIS needs a pixel width, so follow the button wrapper (debounced after the
  // first measurement: every change rebuilds Google's iframe).
  useEffect(() => {
    const wrapper = wrapperRef.current;
    if (!wrapper) return;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let measured = false;
    const observer = new ResizeObserver(([entry]) => {
      const next = Math.min(
        MAX_WIDTH,
        Math.max(MIN_WIDTH, Math.floor(entry.contentRect.width)),
      );
      clearTimeout(timer);
      timer = setTimeout(() => setWidth(next), measured ? 150 : 0);
      measured = true;
    });
    observer.observe(wrapper);
    return () => {
      clearTimeout(timer);
      observer.disconnect();
    };
  }, []);

  useEffect(() => {
    const container = containerRef.current;
    if (!gis || !container || !width) return;
    container.replaceChildren();
    gis.renderButton(container, {
      type: "standard",
      theme: "outline",
      size: "large",
      text: "continue_with",
      shape: "rectangular",
      logo_alignment: "center",
      width,
    });
  }, [gis, width]);

  const ready = !!gis && !!width;

  return (
    <div className="mt-5 space-y-4">
      <div className="flex items-center gap-3 text-[11px] font-medium uppercase tracking-wider text-slate-500 dark:text-slate-400">
        <span className="h-px flex-1 bg-slate-200/80 dark:bg-slate-700/80" />
        <span className="select-none">or</span>
        <span className="h-px flex-1 bg-slate-200/80 dark:bg-slate-700/80" />
      </div>

      {failed ? (
        <p
          role="alert"
          className="text-center text-xs text-slate-500 dark:text-slate-400"
        >
          Google sign-in couldn&apos;t load. Check your connection or ad
          blocker, or use your email and password.
        </p>
      ) : (
        <div
          ref={wrapperRef}
          aria-busy={isLoading}
          className={cn(
            "group relative h-12 w-full rounded-xl",
            !ready && "cursor-wait",
            "has-[iframe:focus-visible]:outline-2 has-[iframe:focus-visible]:outline-offset-2 has-[iframe:focus-visible]:outline-brand",
          )}
        >
          {/* Visual button facade styled with the active theme tokens.
              pointer-events-none so Google's real iframe handles clicks and
              keyboard focus directly; hidden from screen readers when idle
              because the real iframe already exposes the button label. */}
          <div
            aria-hidden={!isLoading}
            className={cn(
              "pointer-events-none flex h-full w-full items-center justify-center gap-2.5 rounded-xl border px-4 text-sm font-medium select-none",
              "border-slate-200 bg-white/80 text-slate-800 shadow-[var(--shadow-sm)]",
              "dark:border-slate-700 dark:bg-slate-800/45 dark:text-slate-100",
              "transition-[background-color,border-color,color,box-shadow,transform,opacity] duration-150",
              ready &&
                !isLoading &&
                "group-hover:border-slate-300 group-hover:bg-slate-100/90 group-active:scale-[0.985] dark:group-hover:border-slate-600 dark:group-hover:bg-slate-800/90",
              !ready && "opacity-60",
            )}
          >
            {isLoading ? (
              <span
                role="status"
                className="inline-flex items-center justify-center gap-2"
              >
                <Spinner className="size-4 text-brand" />
                Signing in…
              </span>
            ) : (
              <>
                <GoogleMark />
                <span>Continue with Google</span>
              </>
            )}
          </div>

          {/* Real GIS iframe overlaid transparently and scaled vertically to
              cover the full 48px button height (GIS fixes size="large" at 40px). */}
          <div
            inert={isLoading || !ready}
            className={cn(
              "absolute inset-0 flex items-center justify-center overflow-hidden rounded-xl opacity-[0.0001] [color-scheme:light]",
              isLoading && "pointer-events-none",
            )}
          >
            <div ref={containerRef} className="origin-center scale-y-[1.35]" />
          </div>
        </div>
      )}
    </div>
  );
}
