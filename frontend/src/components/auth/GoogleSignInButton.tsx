"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { useTheme } from "@/components/theme/ThemeProvider";
import { Spinner } from "@/components/ui/Spinner";
import { toast } from "@/components/ui/toast";
import { useGoogleLoginMutation } from "@/features/auth/authApi";
import { getApiError } from "@/lib/apiError";
import { cn } from "@/lib/cn";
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

/** "or" divider + Google's button. Renders nothing without a client id. */
export function GoogleSignInButton() {
  return CLIENT_ID ? <GoogleSignIn clientId={CLIENT_ID} /> : null;
}

function GoogleSignIn({ clientId }: { clientId: string }) {
  const router = useRouter();
  const dispatch = useAppDispatch();
  const { resolvedTheme } = useTheme();
  const [googleLogin, { isLoading }] = useGoogleLoginMutation();
  const [gis, setGis] = useState<GoogleIdApi | null>(null);
  const [failed, setFailed] = useState(false);
  const [width, setWidth] = useState(0);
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
        const res = await googleLogin({ credential }).unwrap();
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

  // GIS needs a pixel width, so follow the container (debounced after the
  // first measurement: every change rebuilds Google's iframe).
  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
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
    observer.observe(container);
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
      theme: resolvedTheme === "dark" ? "filled_black" : "outline",
      size: "large",
      text: "continue_with",
      shape: "rectangular",
      logo_alignment: "center",
      width,
    });
  }, [gis, width, resolvedTheme]);

  return (
    <div className="mt-5 space-y-5">
      <div className="flex items-center gap-3 text-xs text-slate-500 dark:text-slate-400">
        <span className="h-px flex-1 bg-slate-200 dark:bg-slate-700" />
        or
        <span className="h-px flex-1 bg-slate-200 dark:bg-slate-700" />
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
        <div className="relative" aria-busy={isLoading}>
          {/* color-scheme: light, or browsers paint an opaque white box behind
              Google's (light-scheme) iframe on dark pages. */}
          <div
            ref={containerRef}
            inert={isLoading}
            className={cn(
              "flex min-h-11 justify-center transition-opacity [color-scheme:light]",
              isLoading && "opacity-30",
            )}
          />
          {isLoading && (
            <div
              role="status"
              className="absolute inset-0 flex items-center justify-center gap-2 text-sm font-medium text-slate-900 dark:text-slate-100"
            >
              <Spinner className="size-4" />
              Signing in…
            </div>
          )}
        </div>
      )}
    </div>
  );
}
